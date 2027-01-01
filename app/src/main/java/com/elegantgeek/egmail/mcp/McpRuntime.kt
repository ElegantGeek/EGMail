package com.elegantgeek.egmail.mcp

import com.elegantgeek.egmail.core.AppGraph
import com.elegantgeek.egmail.eglc.EglcLevel
import com.elegantgeek.egm.EgmClientPrompt
import com.elegantgeek.egm.EgmNetworks
import com.elegantgeek.egm.EgmServer
import com.elegantgeek.egm.EgmToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * EGM 0.12.0 服务端生命周期：真实 EgmServer 启停、多选具体 IPv4 绑定（空列表 = 0 项并自动停止，不自动回填 127.0.0.1）、
 * 强制 Bearer（token 持久化于私有 SharedPreferences，只脱敏展示）、工具独立开关（改动后重建服务生效）。
 * start / stop / destroy 阻塞，全部在后台单线程执行器；UI 只读 [state]。
 */
class McpRuntime(private val app: AppGraph) {

    data class State(
        val running: Boolean = false,
        val addrs: List<String> = emptyList(),
        val port: Int? = null,
        val path: String = "/mcp",
        val boundAddresses: List<String> = emptyList(),
        val maskedToken: String = "",
        val enabledTools: Set<String> = McpCatalog.tools.map { it.name }.toSet(),
        val busy: Boolean = false,
        val error: String? = null,
        val statusMessage: String? = null,
        val lastRefreshed: String? = null,
    ) {
        val host: String get() = addrs.firstOrNull()?.substringBeforeLast(':') ?: ""
    }

    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "egmail-egm").apply { isDaemon = true } }
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile
    private var server: EgmServer? = null

    init {
        val token = app.prefs.ensureMcpToken()
        _state.value = State(
            boundAddresses = app.prefs.mcpBindAddresses,
            maskedToken = EgmToken.mask(token),
            enabledTools = McpCatalog.tools.map { it.name }.filter { app.prefs.isToolEnabled(it) }.toSet(),
        )
    }

    private fun nowText(): String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

    /** App 启动时按持久化开关自动启动。 */
    fun autoStart() {
        if (!app.prefs.mcpEnabled) return
        start()
    }

    fun start() {
        val cur = _state.value
        if (cur.busy || cur.running) return
        app.prefs.mcpEnabled = true
        _state.value = cur.copy(busy = true, error = null, statusMessage = "正在启动…")
        executor.execute { startInternal() }
    }

    fun stop() {
        val cur = _state.value
        if (cur.busy) return
        _state.value = cur.copy(busy = true, error = null, statusMessage = "正在停止…")
        executor.execute { stopInternal(disable = true, message = "MCP 服务已停止") }
    }

    /** 运行中改地址 / 端口 / 工具 / token 后重建服务。 */
    private fun restartInternal(disable: Boolean, message: String) {
        executor.execute {
            stopInternal(disable = false, message = null, force = true)
            if (!disable && app.prefs.mcpEnabled) startInternal() else {
                _state.value = _state.value.copy(busy = false, statusMessage = message, lastRefreshed = nowText())
            }
        }
    }

    private fun startInternal() {
        val token = app.prefs.ensureMcpToken()
        val bind = app.prefs.mcpBindAddresses
        val port = app.prefs.mcpPort
        try {
            val builder = EgmServer.Builder().apply {
                name = "egmail"
                version = "0.1.0"
                instructions = "EGMail MCP：读取本地多账号邮箱（IMAP 已同步的邮件）、提取验证码与验证链接、管理已读状态并查询 EGLC 日志。不包含发信工具；口令/token/验证码不会写入日志。"
                this.token = token
                this.bindAddresses = bind.toMutableList()
                this.port = port
                this.path = "/mcp"
                this.maxConcurrent = 8
                this.pageSize = 50
                this.elicitationEnabled = false
                this.loggingEnabled = true
                addTools(buildToolObjects())
            }
            val srv = builder.build()
            srv.start()
            server = srv
            val st = srv.status()
            _state.value = _state.value.copy(
                running = srv.isRunning,
                addrs = st?.addrs ?: emptyList(),
                port = st?.port,
                path = st?.path ?: "/mcp",
                boundAddresses = bind,
                maskedToken = EgmToken.mask(token),
                busy = false,
                error = null,
                statusMessage = if (srv.isRunning) "MCP 服务已启动" else "绑定地址为空：服务保持停止（不监听）",
                lastRefreshed = nowText(),
            )
            app.log(
                EglcLevel.Info, "egm", "EgmServer started",
                JSONObject()
                    .put("running", srv.isRunning)
                    .put("port", st?.port ?: -1)
                    .put("addrs", (st?.addrs ?: emptyList()).joinToString(","))
                    .put("tools", buildToolObjects().size)
                    .toString(),
            )
        } catch (t: Throwable) {
            runCatching { server?.destroy() }
            server = null
            _state.value = _state.value.copy(
                running = false, addrs = emptyList(), port = null, busy = false,
                error = t.message ?: t.javaClass.simpleName,
                statusMessage = null, lastRefreshed = nowText(),
            )
            app.log(
                EglcLevel.Error, "egm", "EgmServer start failed",
                JSONObject().put("error", t.message ?: t.javaClass.simpleName).toString(),
            )
        }
    }

    private fun stopInternal(disable: Boolean, message: String?, force: Boolean = false) {
        val srv = server
        server = null
        runCatching { srv?.stop() }
        runCatching { srv?.destroy() }
        if (disable) app.prefs.mcpEnabled = false
        _state.value = _state.value.copy(
            running = false, addrs = emptyList(), port = null, busy = false,
            statusMessage = message, lastRefreshed = nowText(),
        )
        if (srv != null) app.log(EglcLevel.Info, "egm", "EgmServer stopped", "{}")
    }

    private fun buildToolObjects(): List<Any> {
        val enabled = _state.value.enabledTools
        val a = app
        val factories: Map<String, () -> Any> = linkedMapOf(
            "get_status" to { GetStatusTool(a) },
            "list_accounts" to { ListAccountsTool(a) },
            "list_folders" to { ListFoldersTool(a) },
            "list_messages" to { ListMessagesTool(a) },
            "search_messages" to { SearchMessagesTool(a) },
            "read_message" to { ReadMessageTool(a) },
            "latest_verification_code" to { LatestVerificationCodeTool(a) },
            "list_verification_links" to { ListVerificationLinksTool(a) },
            "mark_read" to { MarkReadTool(a) },
            "logs_triage" to { LogsTriageTool(a) },
            "logs_query" to { LogsQueryTool(a) },
            "logs_stats" to { LogsStatsTool(a) },
            "logs_export" to { LogsExportTool(a) },
        )
        return McpCatalog.tools.mapNotNull { spec -> if (spec.name in enabled) factories[spec.name]?.invoke() else null }
    }

    // ───────────── 宿主配置操作（保存才生效） ─────────────

    /** 保存绑定地址列表（多选具体 IPv4）。保存为空 = 真正 0 项：自动停止 EGM，不弹窗不阻止保存。 */
    fun saveAddresses(addresses: List<String>) {
        val normalized = runCatching { EgmNetworks.validateBindAddresses(addresses) }.getOrElse {
            _state.value = _state.value.copy(error = it.message ?: "非法 IPv4 地址")
            return
        }
        app.prefs.mcpBindAddresses = normalized
        _state.value = _state.value.copy(boundAddresses = normalized, error = null)
        app.log(EglcLevel.Info, "egm.net", "bind addresses saved", JSONObject().put("count", normalized.size).toString())
        if (normalized.isEmpty()) {
            _state.value = _state.value.copy(busy = true, statusMessage = "保存中…")
            executor.execute { stopInternal(disable = true, message = "地址为空，MCP 服务已停止") }
        } else {
            app.prefs.mcpEnabled = true
            _state.value = _state.value.copy(busy = true, statusMessage = "正在应用新地址…")
            restartInternal(disable = false, message = "")
        }
    }

    fun savePort(port: Int) {
        if (port !in 1024..65535) {
            _state.value = _state.value.copy(error = "端口范围 1024–65535")
            return
        }
        app.prefs.mcpPort = port
        _state.value = _state.value.copy(error = null)
        if (_state.value.running) {
            _state.value = _state.value.copy(busy = true, statusMessage = "正在应用新端口…")
            restartInternal(disable = false, message = "")
        }
    }

    fun regenerateToken() {
        val token = app.prefs.regenerateMcpToken()
        _state.value = _state.value.copy(maskedToken = EgmToken.mask(token), error = null)
        if (_state.value.running) {
            _state.value = _state.value.copy(busy = true, statusMessage = "正在应用新 token…")
            restartInternal(disable = false, message = "")
        }
    }

    /** 工具独立开关：持久化；运行中立即重建服务使注册表生效。 */
    fun setToolEnabled(name: String, enabled: Boolean) {
        if (McpCatalog.byName(name) == null) return
        app.prefs.setToolEnabled(name, enabled)
        val next = if (enabled) _state.value.enabledTools + name else _state.value.enabledTools - name
        _state.value = _state.value.copy(enabledTools = next)
        app.log(EglcLevel.Info, "egm", "tool toggled", JSONObject().put("tool", name).put("enabled", enabled).toString())
        if (_state.value.running) {
            _state.value = _state.value.copy(busy = true, statusMessage = "正在应用工具开关…")
            restartInternal(disable = false, message = "")
        }
    }

    /** 刷新状态（重新读取本地状态与服务状态，不重启）。 */
    fun refresh() {
        executor.execute {
            val srv = server
            if (srv != null) {
                val st = runCatching { srv.status() }.getOrNull()
                _state.value = _state.value.copy(
                    running = srv.isRunning,
                    addrs = st?.addrs ?: emptyList(),
                    port = st?.port,
                    lastRefreshed = nowText(),
                )
            } else {
                _state.value = _state.value.copy(lastRefreshed = nowText())
            }
        }
    }

    /** 生成 AI 接入提示词（含明文 token，仅交付剪贴板；不写日志）。 */
    fun clientPrompt(): String? {
        val cur = _state.value
        val srv = server
        if (srv != null && srv.isRunning) {
            runCatching { EgmClientPrompt.build(srv) }.getOrNull()?.let { return it }
        }
        val addrs = cur.addrs.ifEmpty { cur.boundAddresses }
        val port = cur.port ?: app.prefs.mcpPort
        if (addrs.isEmpty()) return null
        return runCatching {
            EgmClientPrompt.build(addrs, port, cur.path, app.prefs.ensureMcpToken(), "http")
        }.getOrNull()
    }
}
