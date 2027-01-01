package com.elegantgeek.egmail.core

import android.content.Context
import com.elegantgeek.egm.EgmToken

/** 设置存储（SharedPreferences）。口令不在此（Keystore 加密后存数据库）。 */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("egmail", Context.MODE_PRIVATE)

    var colorMode: String
        get() = sp.getString("color_mode", "system") ?: "system"
        set(v) = sp.edit().putString("color_mode", v).apply()

    var themeColorIndex: Int
        get() = sp.getInt("theme_color", 0)
        set(v) = sp.edit().putInt("theme_color", v).apply()

    var language: String
        get() = sp.getString("language", "zh") ?: "zh"
        set(v) = sp.edit().putString("language", v).apply()

    // ── MCP ──
    var mcpEnabled: Boolean
        get() = sp.getBoolean("mcp_enabled", false)
        set(v) = sp.edit().putBoolean("mcp_enabled", v).apply()

    var mcpPort: Int
        get() = sp.getInt("mcp_port", DEFAULT_MCP_PORT)
        set(v) = sp.edit().putInt("mcp_port", v.coerceIn(1024, 65535)).apply()

    var mcpBindAddresses: List<String>
        get() = sp.getString("mcp_bind", DEFAULT_BIND)?.split(",")?.filter { it.isNotBlank() } ?: listOf(DEFAULT_BIND)
        set(v) = sp.edit().putString("mcp_bind", v.distinct().joinToString(",")).apply()

    /** 持久化 Bearer token；首次调用生成 egm_ + Base64Url(32B)。 */
    fun ensureMcpToken(): String {
        val cur = sp.getString("mcp_token", "") ?: ""
        if (cur.isNotBlank()) return cur
        val tok = EgmToken.generate()
        sp.edit().putString("mcp_token", tok).apply()
        return tok
    }

    fun regenerateMcpToken(): String {
        val tok = EgmToken.generate()
        sp.edit().putString("mcp_token", tok).apply()
        return tok
    }

    fun isToolEnabled(name: String): Boolean = sp.getBoolean("tool_$name", true)
    fun setToolEnabled(name: String, enabled: Boolean) = sp.edit().putBoolean("tool_$name", enabled).apply()

    // ── 验证码识别规则 ──
    var verifyEnabled: Boolean
        get() = sp.getBoolean("verify_enabled", true)
        set(v) = sp.edit().putBoolean("verify_enabled", v).apply()

    var extraCodeKeywords: String
        get() = sp.getString("extra_code_keywords", "") ?: ""
        set(v) = sp.edit().putString("extra_code_keywords", v).apply()

    // ── 实时提醒（流体云 / Live Updates）──
    /** 后台常驻监测新邮件并推送验证码 / 验证链接实时通知（默认开启）。 */
    var liveMonitorEnabled: Boolean
        get() = sp.getBoolean("live_monitor_enabled", true)
        set(v) = sp.edit().putBoolean("live_monitor_enabled", v).apply()

    var notifPrompted: Boolean
        get() = sp.getBoolean("notif_prompted", false)
        set(v) = sp.edit().putBoolean("notif_prompted", v).apply()

    fun monitorUid(accountId: Long): Long = sp.getLong("mon_uid_$accountId", -1L)
    fun monitorUidValidity(accountId: Long): Long = sp.getLong("mon_uid_validity_$accountId", -1L)
    fun setMonitorCursor(accountId: Long, uid: Long, validity: Long) {
        sp.edit().putLong("mon_uid_$accountId", uid).putLong("mon_uid_validity_$accountId", validity).apply()
    }
    fun clearMonitorCursor(accountId: Long) {
        sp.edit().remove("mon_uid_$accountId").remove("mon_uid_validity_$accountId").apply()
    }

    // ── 同步 ──
    var syncIntervalMinutes: Int
        get() = sp.getInt("sync_interval_min", 15)
        set(v) = sp.edit().putInt("sync_interval_min", v.coerceIn(15, 240)).apply()

    var lastSyncAt: Long
        get() = sp.getLong("last_sync_at", 0L)
        set(v) = sp.edit().putLong("last_sync_at", v).apply()

    var fetchLimit: Int
        get() = sp.getInt("fetch_limit", 30)
        set(v) = sp.edit().putInt("fetch_limit", v.coerceIn(10, 100)).apply()

    companion object {
        const val DEFAULT_MCP_PORT = 18990
        const val DEFAULT_BIND = "127.0.0.1"
    }
}
