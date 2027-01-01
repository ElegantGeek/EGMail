package com.elegantgeek.egmail.mcp

/** MCP 工具目录（UI 工具开关列表与运行期注册共用一份定义）。 */
data class McpToolSpec(
    val name: String,
    val title: String,
    val description: String,
    val readOnly: Boolean,
)

object McpCatalog {
    val tools: List<McpToolSpec> = listOf(
        McpToolSpec(
            "get_status", "服务状态",
            "返回 EGMail MCP 服务运行状态、账号数、未读数、邮件数与最近同步时间。",
            readOnly = true,
        ),
        McpToolSpec(
            "list_accounts", "账号列表",
            "列出已配置邮箱账号（id、名称、邮箱地址、IMAP/SMTP 主机；绝不含口令）。",
            readOnly = true,
        ),
        McpToolSpec(
            "list_folders", "文件夹列表",
            "列出账号的文件夹（id、服务器名、显示名、角色 inbox/sent/drafts/trash/archive/other）；accountId 可空。",
            readOnly = true,
        ),
        McpToolSpec(
            "list_messages", "邮件列表",
            "按账号 / 文件夹 / 统一收件箱列出邮件（倒序分页）；返回摘要，不含正文。",
            readOnly = true,
        ),
        McpToolSpec(
            "search_messages", "搜索邮件",
            "按关键字搜索主题、发件人、摘要与正文，返回匹配邮件摘要。",
            readOnly = true,
        ),
        McpToolSpec(
            "read_message", "读取邮件",
            "按本地邮件 id 读取邮件详情（正文纯文本截断 20000 字符、验证码、验证链接）。",
            readOnly = true,
        ),
        McpToolSpec(
            "latest_verification_code", "最新验证码",
            "返回最近一封带验证码的邮件中的验证码（可按账号、时间窗过滤）；不打印到日志。",
            readOnly = true,
        ),
        McpToolSpec(
            "list_verification_links", "验证链接列表",
            "返回最近邮件中识别出的验证链接（去重、主候选优先，可按账号、时间窗过滤）。",
            readOnly = true,
        ),
        McpToolSpec(
            "mark_read", "标记已读",
            "把指定本地邮件 id 标记为已读或未读。",
            readOnly = false,
        ),
        McpToolSpec(
            "logs_triage", "日志概览",
            "返回 EGLC 日志统计（条数/字节/分段/丢弃）与最近 warn/error/fatal 记录。",
            readOnly = true,
        ),
        McpToolSpec(
            "logs_query", "日志查询",
            "按最低级别、关键字、target 前缀查询 EGLC 日志（倒序，最多 200 条）。",
            readOnly = true,
        ),
        McpToolSpec(
            "logs_stats", "日志统计",
            "返回 EGLC 日志统计与健康度（records/bytes/segments/dropped/queued/failedWrites）。",
            readOnly = true,
        ),
        McpToolSpec(
            "logs_export", "日志导出",
            "把匹配的 EGLC 日志导出为 JSONL 文件到应用 files 目录，返回文件路径与导出条数。",
            readOnly = false,
        ),
    )

    fun byName(name: String): McpToolSpec? = tools.firstOrNull { it.name == name }
}
