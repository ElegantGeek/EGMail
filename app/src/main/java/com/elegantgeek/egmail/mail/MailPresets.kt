package com.elegantgeek.egmail.mail

/** 常见邮箱服务商预设（IMAP / SMTP 主机、端口与加密方式）。 */
data class ProviderPreset(
    val id: String,
    val label: String,
    val imapHost: String,
    val imapPort: Int,
    val imapSecurity: String,
    val smtpHost: String,
    val smtpPort: Int,
    val smtpSecurity: String,
    val hint: String,
)

object MailPresets {
    const val SEC_SSL = "ssl"
    const val SEC_STARTTLS = "starttls"
    const val SEC_NONE = "none"

    val QQ = ProviderPreset(
        id = "qq", label = "QQ 邮箱",
        imapHost = "imap.qq.com", imapPort = 993, imapSecurity = SEC_SSL,
        smtpHost = "smtp.qq.com", smtpPort = 465, smtpSecurity = SEC_SSL,
        hint = "需在 QQ 邮箱网页版「设置 → 账户 → POP3/IMAP/SMTP」开启 IMAP 并生成授权码；密码处填授权码。",
    )
    val NETEASE_163 = ProviderPreset(
        id = "163", label = "网易 163 邮箱",
        imapHost = "imap.163.com", imapPort = 993, imapSecurity = SEC_SSL,
        smtpHost = "smtp.163.com", smtpPort = 465, smtpSecurity = SEC_SSL,
        hint = "需开启 IMAP/SMTP 服务并设置客户端授权密码；密码处填授权码。",
    )
    val NETEASE_126 = ProviderPreset(
        id = "126", label = "网易 126 邮箱",
        imapHost = "imap.126.com", imapPort = 993, imapSecurity = SEC_SSL,
        smtpHost = "smtp.126.com", smtpPort = 465, smtpSecurity = SEC_SSL,
        hint = "需开启 IMAP/SMTP 服务并设置客户端授权密码；密码处填授权码。",
    )
    val GMAIL = ProviderPreset(
        id = "gmail", label = "Gmail",
        imapHost = "imap.gmail.com", imapPort = 993, imapSecurity = SEC_SSL,
        smtpHost = "smtp.gmail.com", smtpPort = 465, smtpSecurity = SEC_SSL,
        hint = "需开启两步验证并生成「应用专用密码」；密码处填 16 位应用密码。",
    )
    val CUSTOM = ProviderPreset(
        id = "custom", label = "自定义 IMAP/SMTP",
        imapHost = "", imapPort = 993, imapSecurity = SEC_SSL,
        smtpHost = "", smtpPort = 465, smtpSecurity = SEC_SSL,
        hint = "填写任意 IMAP / SMTP 服务地址、端口与加密方式。",
    )

    val all: List<ProviderPreset> = listOf(QQ, NETEASE_163, NETEASE_126, GMAIL, CUSTOM)

    /** 根据邮箱地址猜测预设；识别不出返回 CUSTOM。 */
    fun guess(email: String): ProviderPreset {
        val domain = email.substringAfter('@', "").lowercase()
        return when {
            domain == "qq.com" || domain == "vip.qq.com" || domain == "foxmail.com" -> QQ
            domain == "163.com" -> NETEASE_163
            domain == "126.com" -> NETEASE_126
            domain == "gmail.com" || domain == "googlemail.com" -> GMAIL
            else -> CUSTOM
        }
    }

    fun byId(id: String): ProviderPreset = all.firstOrNull { it.id == id } ?: CUSTOM
}
