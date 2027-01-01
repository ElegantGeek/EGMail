package com.elegantgeek.egmail.eglc

/**
 * EGLC 0.17.1 的 JNI 桥面（Rust cdylib: libeglc_jni.so，源码见 EGMail/eglc-jni）。
 *
 * 跨边界只交换 UTF-8 JSON 字符串与不透明 jlong 句柄；EGLC 本体是纯 Rust SDK，
 * 没有任何平台层，这里的 JNI 由 EGMail 自带 crate 提供。
 */
object EglcNative {
    init {
        System.loadLibrary("egmail_eglc")
    }

    /** 打开 Core，返回句柄（>0）；失败抛 IOException。 */
    external fun nativeOpen(
        dir: String,
        appId: String,
        minLevel: Int,
        maxFiles: Int,
        maxTotalBytes: Long,
        maxAgeDays: Int,
        queueCapacity: Int,
    ): Long

    /** 写入一条记录。成功返回 null；失败返回错误文本（队列满以 "would_block:" 开头）。 */
    external fun nativeLog(handle: Long, level: Int, target: String, message: String, fields: String): String?

    /** 游标查询，返回 Page JSON：{items, has_more, next_cursor, count}。 */
    external fun nativeQuery(handle: Long, queryJson: String): String

    /** 流式导出 JSONL，返回导出条数。 */
    external fun nativeExport(handle: Long, queryJson: String, outPath: String): Long

    /** 统计 + 健康度 JSON。 */
    external fun nativeStats(handle: Long): String

    /** 清理早于 beforeNs 的整段（0 = 清空全部），返回删除数。 */
    external fun nativeClear(handle: Long, beforeNs: Long): Long

    /** 排空异步队列并落盘。 */
    external fun nativeFlush(handle: Long)

    /** 运行期最低记录级别（0..5）。 */
    external fun nativeSetMinLevel(handle: Long, level: Int)

    /** 安装进程级 panic hook（panic → 独立 crash sink 记 Fatal），幂等。 */
    external fun nativeInstallPanicHook(handle: Long)

    /** 释放句柄，幂等。 */
    external fun nativeClose(handle: Long)

    /** 返回 EGLC SDK 版本号（"0.17.0"）。 */
    external fun nativeVersion(): String
}