package com.elegantgeek.egmail.eglc

import org.json.JSONObject

/** EGLC 日志级别，code 与 eglc::Level::from_u8 对齐（0..5）。 */
enum class EglcLevel(val wire: String, val code: Int) {
    Trace("trace", 0),
    Debug("debug", 1),
    Info("info", 2),
    Warn("warn", 3),
    Error("error", 4),
    Fatal("fatal", 5);

    companion object {
        fun fromWire(raw: String?): EglcLevel? =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) }

        fun fromCode(code: Int): EglcLevel = entries.getOrElse(code) { Fatal }
    }
}

/** 一条 EGLC 记录（字段对齐 SDK schema/eglc-log.schema.json）。 */
data class EglcRecord(
    val seq: Long,
    val tsNs: Long,
    val ts: String,
    val level: EglcLevel,
    val target: String,
    val message: String,
    val fields: String,
    val file: String,
    val line: Int,
    val thread: Long,
)

data class EglcPage(
    val items: List<EglcRecord>,
    val nextCursor: String?,
    val hasMore: Boolean,
    val count: Int,
)

data class EglcStats(
    val records: Long = 0,
    val bytes: Long = 0,
    val segments: Long = 0,
    val dropped: Long = 0,
    val oldestNs: Long = 0,
    val newestNs: Long = 0,
    val queued: Long = 0,
    val failedWrites: Long = 0,
    val lastFailure: String = "none",
)

/** 查询条件。 */
data class EglcQuery(
    val minLevel: EglcLevel? = null,
    val maxLevel: EglcLevel? = null,
    val fromNs: Long = 0L,
    val toNs: Long = 0L,
    val targetPrefix: String = "",
    val keyword: String = "",
    val cursor: String? = null,
    val limit: Int = 200,
    val newestFirst: Boolean = true,
) {
    fun toJson(): String = JSONObject().apply {
        minLevel?.let { put("minLevel", it.code) }
        maxLevel?.let { put("maxLevel", it.code) }
        put("fromNs", fromNs)
        put("toNs", toNs)
        put("targetPrefix", targetPrefix)
        put("keyword", keyword)
        cursor?.let { put("cursor", it) }
        put("limit", limit)
        put("order", if (newestFirst) "newest" else "oldest")
    }.toString()
}

class EglcException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * EGLC 真实日志存储门面：一个进程一个实例（Application 创建）。
 * 默认自动清理：maxFiles = 8 / maxTotalBytes = 64 MiB / maxAgeDays = 7，覆盖时不得关闭上限。
 * 红线：口令 / token / 验证码 / 邮件正文不进日志。
 */
class EgLogStore private constructor(
    val dir: String,
    val appId: String,
    private val handle: Long,
) : AutoCloseable {

    private val lock = Any()
    private var closed = false

    private fun requireOpen(): Long = synchronized(lock) {
        if (closed) throw EglcException("EgLogStore already closed")
        handle
    }

    fun log(level: EglcLevel, target: String, message: String, fields: String = "{}"): String? {
        val h = synchronized(lock) { if (closed) return "closed" else handle }
        return runCatching { EglcNative.nativeLog(h, level.code, target, message, fields) }.getOrElse { it.message ?: "log failed" }
    }

    fun flush() = EglcNative.nativeFlush(requireOpen())

    fun query(query: EglcQuery = EglcQuery()): EglcPage =
        parsePage(EglcNative.nativeQuery(requireOpen(), query.toJson()))

    fun export(query: EglcQuery, outPath: String): Long =
        EglcNative.nativeExport(requireOpen(), query.toJson(), outPath)

    fun stats(): EglcStats = parseStats(EglcNative.nativeStats(requireOpen()))

    fun clear(beforeNs: Long = 0L): Long = EglcNative.nativeClear(requireOpen(), beforeNs)

    fun installPanicHook() = EglcNative.nativeInstallPanicHook(requireOpen())

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            runCatching { EglcNative.nativeClose(handle) }
        }
    }

    companion object {
        const val APP_ID = "EGMail"
        const val DEFAULT_MAX_FILES = 8
        const val DEFAULT_MAX_TOTAL_BYTES = 64L * 1024 * 1024
        const val DEFAULT_MAX_AGE_DAYS = 7
        const val DEFAULT_QUEUE_CAPACITY = 256

        val version: String get() = runCatching { EglcNative.nativeVersion() }.getOrDefault("?")

        fun open(
            dir: String,
            appId: String = APP_ID,
            minLevel: EglcLevel = EglcLevel.Trace,
            maxFiles: Int = DEFAULT_MAX_FILES,
            maxTotalBytes: Long = DEFAULT_MAX_TOTAL_BYTES,
            maxAgeDays: Int = DEFAULT_MAX_AGE_DAYS,
            queueCapacity: Int = DEFAULT_QUEUE_CAPACITY,
        ): EgLogStore {
            val handle = try {
                EglcNative.nativeOpen(dir, appId, minLevel.code, maxFiles, maxTotalBytes, maxAgeDays, queueCapacity)
            } catch (t: Throwable) {
                throw EglcException(t.message ?: "EGLC open failed", t)
            }
            if (handle <= 0L) throw EglcException("EGLC open failed: invalid handle")
            return EgLogStore(dir, appId, handle)
        }

        internal fun parsePage(raw: String): EglcPage {
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("items")
            val items = ArrayList<EglcRecord>(arr?.length() ?: 0)
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    items += EglcRecord(
                        seq = o.optLong("seq"),
                        tsNs = o.optLong("ts_ns"),
                        ts = o.optString("ts"),
                        level = EglcLevel.fromWire(o.optString("level")) ?: EglcLevel.Info,
                        target = o.optString("target"),
                        message = o.optString("message"),
                        fields = o.optJSONObject("fields")?.toString() ?: o.optString("fields"),
                        file = o.optString("file"),
                        line = o.optInt("line"),
                        thread = o.optLong("thread"),
                    )
                }
            }
            val nextCursor = if (obj.isNull("next_cursor")) null else obj.optString("next_cursor").ifBlank { null }
            return EglcPage(
                items = items,
                nextCursor = nextCursor,
                hasMore = obj.optBoolean("has_more", false),
                count = obj.optInt("count", items.size),
            )
        }

        internal fun parseStats(raw: String): EglcStats {
            val o = JSONObject(raw)
            return EglcStats(
                records = o.optLong("records"),
                bytes = o.optLong("bytes"),
                segments = o.optLong("segments"),
                dropped = o.optLong("dropped"),
                oldestNs = o.optLong("oldestNs"),
                newestNs = o.optLong("newestNs"),
                queued = o.optLong("queued"),
                failedWrites = o.optLong("failedWrites"),
                lastFailure = o.optString("lastFailure", "none").ifBlank { "none" },
            )
        }
    }
}
