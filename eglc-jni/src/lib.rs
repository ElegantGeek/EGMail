//! EGLC 0.17.1 JNI bridge for EGMail.
//!
//! Kotlin side declares these natives in
//! `com.elegantgeek.egdemo.eglc.EglcNative`; the host smoke test re-declares
//! the same signatures in `...EglcJniSmoke`. JNI resolves symbols by
//! declaring class name, so both symbol sets are exported and delegate to the
//! same shared implementation. Every entry catches panics so nothing unwinds
//! across the FFI boundary; failures are reported via
//! `env.throw_new("java/io/IOException", ...)` or returned as an error string,
//! per the entry's contract.

use eglc::{Config, Core, Level, Order, Query};
use jni::objects::{JClass, JString};
use jni::sys::{jint, jlong, jstring};
use jni::JNIEnv;
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::Mutex;

/// Handle registry: `0` is reserved as invalid. Core is `Clone` and internally
/// shared, so we hand out cheap clones while the owned instance lives here.
static REGISTRY: Mutex<Option<HashMap<i64, Core>>> = Mutex::new(None);
static NEXT_ID: Mutex<i64> = Mutex::new(1);

fn registry() -> std::sync::MutexGuard<'static, Option<HashMap<i64, Core>>> {
    let mut guard = REGISTRY.lock().unwrap();
    if guard.is_none() {
        *guard = Some(HashMap::new());
    }
    guard
}

fn lookup(handle: jlong) -> Option<Core> {
    if handle <= 0 {
        return None;
    }
    let reg = registry();
    reg.as_ref().and_then(|m| m.get(&handle).cloned())
}

fn register(core: Core) -> jlong {
    let id = {
        let mut next = NEXT_ID.lock().unwrap();
        let id = *next;
        *next = next.wrapping_add(1);
        id
    };
    registry().as_mut().unwrap().insert(id, core);
    id
}

fn remove(handle: jlong) -> Option<Core> {
    if handle <= 0 {
        return None;
    }
    registry().as_mut().unwrap().remove(&handle)
}

fn read_jstring(env: &mut JNIEnv, s: Option<&JString>) -> String {
    match s {
        Some(j) => match env.get_string(j) {
            Ok(java_str) => String::from(java_str),
            Err(_) => String::new(),
        },
        None => String::new(),
    }
}

fn new_jstring(env: &mut JNIEnv, s: &str) -> jstring {
    match env.new_string(s) {
        Ok(j) => j.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

fn throw_io(env: &mut JNIEnv, msg: &str) {
    let _ = env.throw_new("java/io/IOException", msg);
}

fn level_from_i(v: jint) -> Level {
    Level::from_u8(v as u8)
}

fn parse_query(value: &serde_json::Value) -> Query {
    let obj = value.as_object();
    let get = |k: &str| obj.and_then(|o| o.get(k));

    let order = match get("order").and_then(|x| x.as_str()).unwrap_or("oldest") {
        "newest" | "NewestFirst" => Order::NewestFirst,
        _ => Order::OldestFirst,
    };

    let int_level = |k: &str| -> Option<Level> {
        get(k).and_then(|x| x.as_i64()).map(|l| level_from_i(l as jint))
    };

    Query {
        min_level: int_level("minLevel"),
        max_level: int_level("maxLevel"),
        from_ns: get("fromNs")
            .and_then(|x| x.as_i64())
            .map(|v| v.max(0) as u64)
            .unwrap_or(0),
        to_ns: get("toNs")
            .and_then(|x| x.as_i64())
            .map(|v| v.max(0) as u64)
            .unwrap_or(0),
        target_prefix: get("targetPrefix")
            .and_then(|x| x.as_str())
            .unwrap_or("")
            .to_string(),
        keyword: get("keyword")
            .and_then(|x| x.as_str())
            .unwrap_or("")
            .to_string(),
        cursor: get("cursor")
            .and_then(|x| x.as_str())
            .map(|s| s.to_string()),
        limit: get("limit")
            .and_then(|x| x.as_i64())
            .map(|v| v.max(1) as usize)
            .unwrap_or(200),
        order,
        ..Query::default()
    }
}

/// Open a Core and return its handle (>0). Failure throws IOException.
fn impl_open(
    env: &mut JNIEnv,
    dir: JString,
    app_id: JString,
    min_level: jint,
    max_files: jint,
    max_total_bytes: jlong,
    max_age_days: jint,
    queue_capacity: jint,
) -> jlong {
    let dir = read_jstring(env, Some(&dir));
    let app_id = read_jstring(env, Some(&app_id));
    let config = Config {
        dir: PathBuf::from(dir),
        app_id,
        min_level: level_from_i(min_level),
        max_files: max_files.max(0) as usize,
        max_total_bytes: max_total_bytes.max(0) as u64,
        max_age_days: max_age_days.max(0) as u32,
        queue_capacity: queue_capacity.max(0) as usize,
        ..Config::default()
    };
    match Core::open(config) {
        Ok(core) => register(core),
        Err(e) => {
            throw_io(env, &format!("nativeOpen failed: {e}"));
            0
        }
    }
}

/// Write a record. Ok -> null; failure -> error text (WouldBlock prefixed).
fn impl_log(
    env: &mut JNIEnv,
    handle: jlong,
    level: jint,
    target: JString,
    message: JString,
    fields: JString,
) -> jstring {
    let Some(core) = lookup(handle) else {
        return new_jstring(env, "invalid handle");
    };
    let target = read_jstring(env, Some(&target));
    let message = read_jstring(env, Some(&message));
    let fields = read_jstring(env, Some(&fields));
    match core.log(level_from_i(level), &target, &message, &fields) {
        Ok(()) => std::ptr::null_mut(),
        Err(e) => {
            let msg = if e.kind() == std::io::ErrorKind::WouldBlock {
                format!("would_block: {e}")
            } else {
                format!("{e}")
            };
            new_jstring(env, &msg)
        }
    }
}

/// Run a query and return `Page::to_json()`.
fn impl_query(env: &mut JNIEnv, handle: jlong, query_json: JString) -> jstring {
    let Some(core) = lookup(handle) else {
        throw_io(env, "invalid handle");
        return std::ptr::null_mut();
    };
    let query_json = read_jstring(env, Some(&query_json));
    let parsed: serde_json::Value = match serde_json::from_str(&query_json) {
        Ok(v) => v,
        Err(e) => {
            throw_io(env, &format!("invalid queryJson: {e}"));
            return std::ptr::null_mut();
        }
    };
    let query = parse_query(&parsed);
    match core.query(&query) {
        Ok(page) => new_jstring(env, &page.to_json()),
        Err(e) => {
            throw_io(env, &format!("nativeQuery failed: {e}"));
            std::ptr::null_mut()
        }
    }
}

/// Export matching records to `outPath`. Returns record count.
fn impl_export(env: &mut JNIEnv, handle: jlong, query_json: JString, out_path: JString) -> jlong {
    let Some(core) = lookup(handle) else {
        throw_io(env, "invalid handle");
        return -1;
    };
    let query_json = read_jstring(env, Some(&query_json));
    let out_path = read_jstring(env, Some(&out_path));
    let parsed: serde_json::Value = match serde_json::from_str(&query_json) {
        Ok(v) => v,
        Err(e) => {
            throw_io(env, &format!("invalid queryJson: {e}"));
            return -1;
        }
    };
    let query = parse_query(&parsed);
    match core.export(&query, PathBuf::from(out_path).as_path()) {
        Ok(count) => count as jlong,
        Err(e) => {
            throw_io(env, &format!("nativeExport failed: {e}"));
            -1
        }
    }
}

/// Merge `stats()` + `health()` into one JSON object.
fn impl_stats(env: &mut JNIEnv, handle: jlong) -> jstring {
    let Some(core) = lookup(handle) else {
        throw_io(env, "invalid handle");
        return std::ptr::null_mut();
    };
    match core.stats() {
        Ok(stats) => {
            let health = core.health();
            let json = serde_json::json!({
                "records": stats.records,
                "bytes": stats.bytes,
                "segments": stats.segments,
                "dropped": stats.dropped,
                "oldestNs": stats.oldest_ns,
                "newestNs": stats.newest_ns,
                "queued": health.queued,
                "failedWrites": health.failed_writes,
                "lastFailure": health.last_failure,
            });
            new_jstring(env, &json.to_string())
        }
        Err(e) => {
            throw_io(env, &format!("nativeStats failed: {e}"));
            std::ptr::null_mut()
        }
    }
}

/// Delete records older than `before_ns`; 0 clears everything. Returns count.
fn impl_clear(env: &mut JNIEnv, handle: jlong, before_ns: jlong) -> jlong {
    let Some(core) = lookup(handle) else {
        throw_io(env, "invalid handle");
        return -1;
    };
    match core.clear(before_ns.max(0) as u64) {
        Ok(n) => n as jlong,
        Err(e) => {
            throw_io(env, &format!("nativeClear failed: {e}"));
            -1
        }
    }
}

/// Flush the writer queue to disk.
fn impl_flush(env: &mut JNIEnv, handle: jlong) {
    let Some(core) = lookup(handle) else {
        throw_io(env, "invalid handle");
        return;
    };
    if let Err(e) = core.flush() {
        throw_io(env, &format!("nativeFlush failed: {e}"));
    }
}

/// Set the runtime minimum record level.
fn impl_set_min_level(env: &mut JNIEnv, handle: jlong, level: jint) {
    let Some(core) = lookup(handle) else {
        throw_io(env, "invalid handle");
        return;
    };
    core.set_min_level(level_from_i(level));
}

/// Install the process-level panic hook (idempotent, once).
fn impl_install_panic_hook(env: &mut JNIEnv, handle: jlong) {
    let Some(core) = lookup(handle) else {
        throw_io(env, "invalid handle");
        return;
    };
    core.install_panic_hook();
}

/// Release the handle. Idempotent: 0, repeated calls and stale handles are
/// no-ops; no double free / UB.
fn impl_close(_env: &mut JNIEnv, handle: jlong) {
    remove(handle);
}

/// SDK version string.
fn impl_version(env: &mut JNIEnv) -> jstring {
    new_jstring(env, "0.17.0")
}

fn catch<T, F: FnOnce(&mut JNIEnv) -> T>(env: &mut JNIEnv, f: F, default: T, panic_msg: &str) -> T {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| f(env)))
        .unwrap_or_else(|_| {
            throw_io(env, panic_msg);
            default
        })
}

fn catch_void<F: FnOnce(&mut JNIEnv)>(env: &mut JNIEnv, f: F, panic_msg: &str) {
    if std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| f(env))).is_err() {
        throw_io(env, panic_msg);
    }
}

// ---- Production declarations: com.elegantgeek.egdemo.eglc.EglcNative ----

#[no_mangle]
pub extern "system" fn Java_com_elegantgeek_egmail_eglc_EglcNative_nativeOpen(
    mut env: JNIEnv,
    _: JClass,
    dir: JString,
    app_id: JString,
    min_level: jint,
    max_files: jint,
    max_total_bytes: jlong,
    max_age_days: jint,
    queue_capacity: jint,
) -> jlong {
    catch(&mut env, |e| impl_open(e, dir, app_id, min_level, max_files, max_total_bytes, max_age_days, queue_capacity), 0, "nativeOpen panicked")
}

#[no_mangle]
pub extern "system" fn Java_com_elegantgeek_egmail_eglc_EglcNative_nativeLog(
    mut env: JNIEnv,
    _: JClass,
    handle: jlong,
    level: jint,
    target: JString,
    message: JString,
    fields: JString,
) -> jstring {
    catch(&mut env, |e| impl_log(e, handle, level, target, message, fields), std::ptr::null_mut(), "nativeLog panicked")
}

#[no_mangle]
pub extern "system" fn Java_com_elegantgeek_egmail_eglc_EglcNative_nativeQuery(
    mut env: JNIEnv,
    _: JClass,
    handle: jlong,
    query_json: JString,
) -> jstring {
    catch(&mut env, |e| impl_query(e, handle, query_json), std::ptr::null_mut(), "nativeQuery panicked")
}

#[no_mangle]
pub extern "system" fn Java_com_elegantgeek_egmail_eglc_EglcNative_nativeExport(
    mut env: JNIEnv,
    _: JClass,
    handle: jlong,
    query_json: JString,
    out_path: JString,
) -> jlong {
    catch(&mut env, |e| impl_export(e, handle, query_json, out_path), -1, "nativeExport panicked")
}

#[no_mangle]
pub extern "system" fn Java_com_elegantgeek_egmail_eglc_EglcNative_nativeStats(
    mut env: JNIEnv,
    _: JClass,
    handle: jlong,
) -> jstring {
    catch(&mut env, |e| impl_stats(e, handle), std::ptr::null_mut(), "nativeStats panicked")
}

#[no_mangle]
pub extern "system" fn Java_com_elegantgeek_egmail_eglc_EglcNative_nativeClear(
    mut env: JNIEnv,
    _: JClass,
    handle: jlong,
    before_ns: jlong,
) -> jlong {
    catch(&mut env, |e| impl_clear(e, handle, before_ns), -1, "nativeClear panicked")
}

#[no_mangle]
pub extern "system" fn Java_com_elegantgeek_egmail_eglc_EglcNative_nativeFlush(
    mut env: JNIEnv,
    _: JClass,
    handle: jlong,
) {
    catch_void(&mut env, |e| impl_flush(e, handle), "nativeFlush panicked")
}

#[no_mangle]
pub extern "system" fn Java_com_elegantgeek_egmail_eglc_EglcNative_nativeSetMinLevel(
    mut env: JNIEnv,
    _: JClass,
    handle: jlong,
    level: jint,
) {
    catch_void(&mut env, |e| impl_set_min_level(e, handle, level), "nativeSetMinLevel panicked")
}

#[no_mangle]
pub extern "system" fn Java_com_elegantgeek_egmail_eglc_EglcNative_nativeInstallPanicHook(
    mut env: JNIEnv,
    _: JClass,
    handle: jlong,
) {
    catch_void(&mut env, |e| impl_install_panic_hook(e, handle), "nativeInstallPanicHook panicked")
}

#[no_mangle]
pub extern "system" fn Java_com_elegantgeek_egmail_eglc_EglcNative_nativeClose(
    mut env: JNIEnv,
    _: JClass,
    handle: jlong,
) {
    catch_void(&mut env, |e| impl_close(e, handle), "nativeClose panicked")
}

#[no_mangle]
pub extern "system" fn Java_com_elegantgeek_egmail_eglc_EglcNative_nativeVersion(
    mut env: JNIEnv,
    _: JClass,
) -> jstring {
    catch(&mut env, |e| impl_version(e), std::ptr::null_mut(), "nativeVersion panicked")
}

// ---- Host smoke test declarations: ...EglcJniSmoke ----
