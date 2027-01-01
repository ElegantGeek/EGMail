package com.elegantgeek.egmail.mcp

import com.elegantgeek.egmail.core.AppGraph
import com.elegantgeek.egmail.data.Folder
import com.elegantgeek.egmail.data.FolderRole
import com.elegantgeek.egmail.data.Message
import com.elegantgeek.egmail.eglc.EglcLevel
import com.elegantgeek.egmail.eglc.EglcQuery
import com.elegantgeek.egm.EgmTool
import com.elegantgeek.egm.EgmToolParam
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun fmtDate(ms: Long): String =
    if (ms <= 0) "" else SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(ms))

private fun parseAccountId(raw: String?): Long? {
    val s = raw?.trim().orEmpty()
    if (s.isEmpty()) return null
    return s.toLongOrNull() ?: throw IllegalArgumentException("accountId 必须是数字：$raw")
}

private fun summary(m: Message): Map<String, Any?> = linkedMapOf(
    "id" to m.id,
    "accountId" to m.accountId,
    "folderId" to m.folderId,
    "subject" to m.subject,
    "from" to m.fromAddr,
    "fromName" to m.fromName,
    "date" to fmtDate(m.dateMillis),
    "dateMs" to m.dateMillis,
    "preview" to m.preview,
    "unread" to m.unread,
    "hasAttachments" to m.hasAttachments,
    "hasCode" to m.verificationCode.isNotBlank(),
    "hasLinks" to m.links.isNotEmpty(),
)

/** 每个工具独立成类：宿主按开关只注册启用的工具对象（EGM 按对象扫描 @EgmTool 方法）。 */
class GetStatusTool(private val app: AppGraph) {
    @EgmTool(
        name = "get_status",
        title = "服务状态",
        description = "返回 EGMail MCP 服务运行状态、账号数、未读数、邮件数、验证码邮件数与最近同步时间。",
        readOnly = true, destructive = false, idempotent = true, openWorld = false, outputSchema = "", meta = "",
    )
    fun getStatus(): Map<String, Any?> {
        val mcp = app.mcp.state.value
        return linkedMapOf(
            "ok" to true,
            "app" to "EGMail",
            "version" to "0.1.0",
            "accounts" to app.db.accounts().size,
            "unread" to app.db.unreadCount(),
            "messages" to app.db.messageCount(),
            "verificationMessages" to app.db.verificationCount(),
            "lastSyncAt" to app.prefs.lastSyncAt,
            "lastSyncAtText" to fmtDate(app.prefs.lastSyncAt),
            "mcp" to linkedMapOf(
                "running" to mcp.running,
                "addrs" to mcp.addrs,
                "port" to mcp.port,
                "path" to mcp.path,
                "tools" to mcp.enabledTools.size,
            ),
        )
    }
}

class ListAccountsTool(private val app: AppGraph) {
    @EgmTool(
        name = "list_accounts",
        title = "账号列表",
        description = "列出已配置邮箱账号（id、名称、邮箱地址、IMAP/SMTP 主机；绝不含口令）。",
        readOnly = true, destructive = false, idempotent = true, openWorld = false, outputSchema = "", meta = "",
    )
    fun listAccounts(): Map<String, Any?> {
        val list = app.db.accounts().map { a ->
            linkedMapOf(
                "id" to a.id,
                "name" to a.name,
                "email" to a.email,
                "imapHost" to a.imapHost,
                "imapPort" to a.imapPort,
                "smtpHost" to a.smtpHost,
                "smtpPort" to a.smtpPort,
                "unread" to app.db.unreadCount(a.id),
            )
        }
        return linkedMapOf("ok" to true, "count" to list.size, "accounts" to list)
    }
}

class ListFoldersTool(private val app: AppGraph) {
    @EgmTool(
        name = "list_folders",
        title = "文件夹列表",
        description = "列出账号的文件夹（id、账号 id、服务器名、显示名、角色 inbox/sent/drafts/trash/archive/other）；accountId 为空时列出全部账号。",
        readOnly = true, destructive = false, idempotent = true, openWorld = false, outputSchema = "", meta = "",
    )
    fun listFolders(
        @EgmToolParam(description = "账号 id（数字字符串，可空 = 全部账号）", required = false) accountId: String? = null,
    ): Map<String, Any?> {
        val aid = parseAccountId(accountId)
        val folders: List<Folder> = if (aid == null) app.db.allFolders() else app.db.folders(aid)
        val list = folders.map {
            linkedMapOf(
                "id" to it.id,
                "accountId" to it.accountId,
                "serverName" to it.serverName,
                "displayName" to it.displayName,
                "role" to it.role,
            )
        }
        return linkedMapOf("ok" to true, "count" to list.size, "folders" to list)
    }
}

class ListMessagesTool(private val app: AppGraph) {
    @EgmTool(
        name = "list_messages",
        title = "邮件列表",
        description = "按账号 / 文件夹 / 统一收件箱列出邮件（倒序分页），返回摘要不含正文。folder 可为文件夹 id、服务器名、显示名或角色（inbox/sent/...）；为空=统一收件箱。",
        readOnly = true, destructive = false, idempotent = true, openWorld = false, outputSchema = "", meta = "",
    )
    fun listMessages(
        @EgmToolParam(description = "账号 id（数字字符串，可空 = 全部账号）", required = false) accountId: String? = null,
        @EgmToolParam(description = "文件夹 id / 服务器名 / 角色，可空 = 统一收件箱", required = false) folder: String? = null,
        @EgmToolParam(description = "返回条数，默认 20，最大 100", required = false) limit: Int? = null,
        @EgmToolParam(description = "偏移量，默认 0", required = false) offset: Int? = null,
    ): Map<String, Any?> {
        val aid = parseAccountId(accountId)
        val lim = (limit ?: 20).coerceIn(1, 100)
        val off = (offset ?: 0).coerceAtLeast(0)
        val f = folder?.trim().orEmpty()
        val messages: List<Message> = if (f.isEmpty()) {
            app.db.inboxMessages(aid, lim, off)
        } else {
            val folderId = f.toLongOrNull()
            if (folderId != null) {
                app.db.folderMessages(folderId, lim, off)
            } else if (f.equals(FolderRole.INBOX, ignoreCase = true) || f == "收件箱") {
                if (aid == null) app.db.inboxMessages(null, lim, off)
                else {
                    val inbox = app.db.folders(aid).firstOrNull { it.role == FolderRole.INBOX }
                    if (inbox == null) emptyList() else app.db.folderMessages(inbox.id, lim, off)
                }
            } else {
                val candidates = (if (aid == null) app.db.allFolders() else app.db.folders(aid)).filter {
                    it.role.equals(f, ignoreCase = true) || it.serverName.equals(f, ignoreCase = true) || it.displayName.equals(f, ignoreCase = true)
                }.filter { aid == null || it.accountId == aid }
                val target = candidates.firstOrNull() ?: throw IllegalArgumentException("folder not found: $f")
                app.db.folderMessages(target.id, lim, off)
            }
        }
        return linkedMapOf(
            "ok" to true,
            "count" to messages.size,
            "limit" to lim,
            "offset" to off,
            "messages" to messages.map { summary(it) },
        )
    }
}

class SearchMessagesTool(private val app: AppGraph) {
    @EgmTool(
        name = "search_messages",
        title = "搜索邮件",
        description = "按关键字搜索主题、发件人、摘要与正文，返回匹配邮件摘要（倒序）。",
        readOnly = true, destructive = false, idempotent = true, openWorld = false, outputSchema = "", meta = "",
    )
    fun searchMessages(
        @EgmToolParam(description = "搜索关键字", required = true) query: String,
        @EgmToolParam(description = "账号 id（数字字符串，可空 = 全部账号）", required = false) accountId: String? = null,
        @EgmToolParam(description = "返回条数，默认 20，最大 100", required = false) limit: Int? = null,
    ): Map<String, Any?> {
        if (query.isBlank()) throw IllegalArgumentException("query 不能为空")
        val aid = parseAccountId(accountId)
        val lim = (limit ?: 20).coerceIn(1, 100)
        val list = app.db.searchMessages(query.trim(), aid, lim)
        return linkedMapOf("ok" to true, "count" to list.size, "messages" to list.map { summary(it) })
    }
}

class ReadMessageTool(private val app: AppGraph) {
    @EgmTool(
        name = "read_message",
        title = "读取邮件",
        description = "按本地邮件 id 读取邮件详情（正文纯文本截断 20000 字符、识别出的验证码与验证链接）。",
        readOnly = true, destructive = false, idempotent = true, openWorld = false, outputSchema = "", meta = "",
    )
    fun readMessage(
        @EgmToolParam(description = "本地邮件 id（数字）", required = true) id: Long,
    ): Map<String, Any?> {
        val m = app.db.message(id) ?: throw IllegalArgumentException("message not found: $id")
        return linkedMapOf(
            "ok" to true,
            "id" to m.id,
            "accountId" to m.accountId,
            "folderId" to m.folderId,
            "subject" to m.subject,
            "from" to m.fromAddr,
            "fromName" to m.fromName,
            "to" to m.toAddr,
            "cc" to m.ccAddr,
            "date" to fmtDate(m.dateMillis),
            "dateMs" to m.dateMillis,
            "unread" to m.unread,
            "hasAttachments" to m.hasAttachments,
            "bodyText" to m.bodyText.take(20000),
            "bodyTruncated" to (m.bodyText.length > 20000),
            "verificationCode" to m.verificationCode,
            "verificationLinks" to m.links,
            "messageId" to m.messageId,
        )
    }
}

class LatestVerificationCodeTool(private val app: AppGraph) {
    @EgmTool(
        name = "latest_verification_code",
        title = "最新验证码",
        description = "返回最近一封带验证码的邮件中的验证码（可按账号、最近 N 分钟过滤）。",
        readOnly = true, destructive = false, idempotent = true, openWorld = false, outputSchema = "", meta = "",
    )
    fun latestVerificationCode(
        @EgmToolParam(description = "账号 id（数字字符串，可空 = 全部账号）", required = false) accountId: String? = null,
        @EgmToolParam(description = "只查最近 N 分钟内的邮件（可空/0 = 不限）", required = false) maxAgeMinutes: Int? = null,
    ): Map<String, Any?> {
        val aid = parseAccountId(accountId)
        val since = (maxAgeMinutes ?: 0).let { if (it > 0) System.currentTimeMillis() - it * 60_000L else 0L }
        val list = app.db.verificationMessages(aid, since, 50).filter { it.verificationCode.isNotBlank() }
        val m = list.firstOrNull()
            ?: return linkedMapOf("ok" to true, "found" to false, "code" to "", "message" to "没有找到符合条件的验证码")
        return linkedMapOf(
            "ok" to true,
            "found" to true,
            "code" to m.verificationCode,
            "messageId" to m.id,
            "accountId" to m.accountId,
            "from" to m.fromAddr,
            "fromName" to m.fromName,
            "subject" to m.subject,
            "date" to fmtDate(m.dateMillis),
            "dateMs" to m.dateMillis,
        )
    }
}

class ListVerificationLinksTool(private val app: AppGraph) {
    @EgmTool(
        name = "list_verification_links",
        title = "验证链接列表",
        description = "返回最近邮件中识别出的验证链接（去重、主候选优先，最多 limit 条；可按账号、时间窗过滤）。",
        readOnly = true, destructive = false, idempotent = true, openWorld = false, outputSchema = "", meta = "",
    )
    fun listVerificationLinks(
        @EgmToolParam(description = "账号 id（数字字符串，可空 = 全部账号）", required = false) accountId: String? = null,
        @EgmToolParam(description = "返回最多条数，默认 10，最大 30", required = false) limit: Int? = null,
        @EgmToolParam(description = "只查最近 N 分钟内的邮件（可空/0 = 不限）", required = false) maxAgeMinutes: Int? = null,
    ): Map<String, Any?> {
        val aid = parseAccountId(accountId)
        val lim = (limit ?: 10).coerceIn(1, 30)
        val since = (maxAgeMinutes ?: 0).let { if (it > 0) System.currentTimeMillis() - it * 60_000L else 0L }
        val out = ArrayList<Map<String, Any?>>()
        outer@ for (m in app.db.verificationMessages(aid, since, 100)) {
            for (url in m.links) {
                out += linkedMapOf(
                    "url" to url,
                    "messageId" to m.id,
                    "accountId" to m.accountId,
                    "from" to m.fromAddr,
                    "fromName" to m.fromName,
                    "subject" to m.subject,
                    "date" to fmtDate(m.dateMillis),
                    "dateMs" to m.dateMillis,
                )
                if (out.size >= lim) break@outer
            }
        }
        return linkedMapOf("ok" to true, "count" to out.size, "links" to out)
    }
}

class MarkReadTool(private val app: AppGraph) {
    @EgmTool(
        name = "mark_read",
        title = "标记已读",
        description = "把指定本地邮件 id 标记为已读（unread=false，默认）或未读（unread=true）。",
        readOnly = false, destructive = false, idempotent = true, openWorld = false, outputSchema = "", meta = "",
    )
    fun markRead(
        @EgmToolParam(description = "本地邮件 id（数字）", required = true) id: Long,
        @EgmToolParam(description = "是否标记为未读，默认 false（标为已读）", required = false) unread: Boolean? = null,
    ): Map<String, Any?> {
        val m = app.db.message(id) ?: throw IllegalArgumentException("message not found: $id")
        val target = unread ?: false
        app.db.markRead(id, target)
        app.bumpData()
        app.log(EglcLevel.Debug, "mcp.tool", "mark_read", "{\"id\":$id,\"unread\":$target}")
        return linkedMapOf("ok" to true, "id" to m.id, "unread" to target)
    }
}

class LogsTriageTool(private val app: AppGraph) {
    @EgmTool(
        name = "logs_triage",
        title = "日志概览",
        description = "返回 EGLC 日志统计（条数/字节/分段/丢弃）与最近 warn/error/fatal 记录（最多 limit 条）。",
        readOnly = true, destructive = false, idempotent = true, openWorld = false, outputSchema = "", meta = "",
    )
    fun logsTriage(
        @EgmToolParam(description = "最近异常日志条数，默认 30，最大 100", required = false) limit: Int? = null,
    ): Map<String, Any?> {
        val lim = (limit ?: 30).coerceIn(1, 100)
        val stats = app.logStore.stats()
        val page = app.logStore.query(EglcQuery(minLevel = EglcLevel.Warn, limit = lim, newestFirst = true))
        return linkedMapOf(
            "ok" to true,
            "stats" to linkedMapOf(
                "records" to stats.records,
                "bytes" to stats.bytes,
                "segments" to stats.segments,
                "dropped" to stats.dropped,
                "queued" to stats.queued,
                "failedWrites" to stats.failedWrites,
                "lastFailure" to stats.lastFailure,
            ),
            "recent" to page.items.map {
                linkedMapOf("ts" to it.ts, "level" to it.level.wire, "target" to it.target, "message" to it.message, "fields" to it.fields)
            },
        )
    }
}

class LogsQueryTool(private val app: AppGraph) {
    @EgmTool(
        name = "logs_query",
        title = "日志查询",
        description = "按最低级别、关键字、target 前缀查询 EGLC 日志（倒序，最多 200 条）。级别：trace/debug/info/warn/error/fatal。",
        readOnly = true, destructive = false, idempotent = true, openWorld = false, outputSchema = "", meta = "",
    )
    fun logsQuery(
        @EgmToolParam(description = "最低级别（含）：trace/debug/info/warn/error/fatal，可空", required = false) level: String? = null,
        @EgmToolParam(description = "关键字（ASCII 不区分大小写）", required = false) keyword: String? = null,
        @EgmToolParam(description = "target 前缀，如 sync / mcp", required = false) target: String? = null,
        @EgmToolParam(description = "返回条数，默认 50，最大 200", required = false) limit: Int? = null,
    ): Map<String, Any?> {
        val min = level?.trim()?.takeIf { it.isNotEmpty() }?.let {
            EglcLevel.fromWire(it) ?: throw IllegalArgumentException("unknown level: $level")
        }
        val lim = (limit ?: 50).coerceIn(1, 200)
        val page = app.logStore.query(
            EglcQuery(minLevel = min, keyword = keyword.orEmpty(), targetPrefix = target.orEmpty(), limit = lim, newestFirst = true),
        )
        return linkedMapOf(
            "ok" to true,
            "count" to page.items.size,
            "hasMore" to page.hasMore,
            "nextCursor" to page.nextCursor,
            "items" to page.items.map {
                linkedMapOf("ts" to it.ts, "level" to it.level.wire, "target" to it.target, "message" to it.message, "fields" to it.fields)
            },
        )
    }
}

class LogsStatsTool(private val app: AppGraph) {
    @EgmTool(
        name = "logs_stats",
        title = "日志统计",
        description = "返回 EGLC 日志统计与健康度（records/bytes/segments/dropped/queued/failedWrites/oldest/newest）。",
        readOnly = true, destructive = false, idempotent = true, openWorld = false, outputSchema = "", meta = "",
    )
    fun logsStats(): Map<String, Any?> {
        val s = app.logStore.stats()
        return linkedMapOf(
            "ok" to true,
            "records" to s.records,
            "bytes" to s.bytes,
            "segments" to s.segments,
            "dropped" to s.dropped,
            "queued" to s.queued,
            "failedWrites" to s.failedWrites,
            "oldestNs" to s.oldestNs,
            "newestNs" to s.newestNs,
            "lastFailure" to s.lastFailure,
            "eglcVersion" to app.eglcVersion,
        )
    }
}

class LogsExportTool(private val app: AppGraph) {
    @EgmTool(
        name = "logs_export",
        title = "日志导出",
        description = "把匹配的 EGLC 日志导出为 JSONL 到应用 files/eglc-exports 目录，返回路径与导出条数。",
        readOnly = false, destructive = false, idempotent = false, openWorld = false, outputSchema = "", meta = "",
    )
    fun logsExport(
        @EgmToolParam(description = "最低级别（含），可空", required = false) level: String? = null,
        @EgmToolParam(description = "关键字，可空", required = false) keyword: String? = null,
        @EgmToolParam(description = "只导出最近 N 分钟（可空/0 = 全部）", required = false) sinceMinutes: Int? = null,
    ): Map<String, Any?> {
        val min = level?.trim()?.takeIf { it.isNotEmpty() }?.let {
            EglcLevel.fromWire(it) ?: throw IllegalArgumentException("unknown level: $level")
        }
        val fromNs = (sinceMinutes ?: 0).let { if (it > 0) (System.currentTimeMillis() - it * 60_000L) * 1_000_000L else 0L }
        val dir = File(app.appContext.filesDir, "eglc-exports").apply { mkdirs() }
        val out = File(dir, "egmail-${System.currentTimeMillis()}.jsonl")
        val q = EglcQuery(minLevel = min, keyword = keyword.orEmpty(), fromNs = fromNs, newestFirst = false)
        val count = app.logStore.export(q, out.absolutePath)
        app.log(EglcLevel.Info, "mcp.tool", "logs_export", "{\"count\":$count}")
        return linkedMapOf("ok" to true, "path" to out.absolutePath, "count" to count)
    }
}
