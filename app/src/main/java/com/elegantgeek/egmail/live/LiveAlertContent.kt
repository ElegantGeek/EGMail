package com.elegantgeek.egmail.live

/** 一条实时验证提醒的展示内容（纯数据，无 Android 依赖，便于单测）。 */
data class LiveAlertContent(
    val title: String,
    val text: String,
    val shortText: String,
    val code: String?,
    val link: String?,
    val timeoutMs: Long,
)

/** 从识别结果构造实时提醒内容：验证码优先显示快捷复制；无验证码时显示验证链接快捷打开。 */
object LiveAlertContentBuilder {
    const val SHORT_CRITICAL_MAX = 7
    const val TIMEOUT_CODE_MS = 10 * 60_000L
    const val TIMEOUT_LINK_MS = 30 * 60_000L

    fun build(
        accountLabel: String,
        subject: String,
        code: String?,
        links: List<String>,
        zh: Boolean = true,
    ): LiveAlertContent? {
        val c = code?.trim().orEmpty()
        val l = links.firstOrNull { it.trim().startsWith("http://", true) || it.trim().startsWith("https://", true) }?.trim()
        if (c.isBlank() && l == null) return null
        val label = accountLabel.trim().ifBlank { "EGMail" }
        val subj = subject.trim()
        val title = if (c.isNotBlank()) {
            if (zh) "验证码 $c" else "Code $c"
        } else {
            if (zh) "验证链接" else "Verification link"
        }
        val text = if (c.isNotBlank()) {
            val hint = if (zh) "点击复制验证码" else "Tap to copy code"
            buildString {
                append(label).append(" · ").append(hint)
                if (subj.isNotBlank()) append(" · ").append(subj.take(32))
            }
        } else {
            if (subj.isBlank()) label else "$label · ${subj.take(56)}"
        }
        val shortText = if (c.isNotBlank()) {
            if (c.length <= SHORT_CRITICAL_MAX) c else if (zh) "验证码" else "Code"
        } else {
            if (zh) "打开链接" else "Open link"
        }
        val timeout = if (c.isNotBlank() && l == null) TIMEOUT_CODE_MS else TIMEOUT_LINK_MS
        return LiveAlertContent(
            title = title,
            text = text,
            shortText = shortText,
            code = c.takeIf { it.isNotBlank() },
            link = l,
            timeoutMs = timeout,
        )
    }
}
