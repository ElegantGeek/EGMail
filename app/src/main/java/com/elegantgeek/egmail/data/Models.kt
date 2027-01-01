package com.elegantgeek.egmail.data

import org.json.JSONArray

/** 邮箱账号（口令经 Android Keystore AES-GCM 加密后存 [passwordEnc]，明文永不落库/落日志）。 */
data class Account(
    val id: Long = 0,
    val name: String,
    val email: String,
    val color: Int,
    val imapHost: String,
    val imapPort: Int,
    val imapSecurity: String,
    val smtpHost: String,
    val smtpPort: Int,
    val smtpSecurity: String,
    val username: String,
    val passwordEnc: String,
    val createdAt: Long = System.currentTimeMillis(),
)

data class Folder(
    val id: Long = 0,
    val accountId: Long,
    val serverName: String,
    val displayName: String,
    val role: String,
)

data class Message(
    val id: Long = 0,
    val accountId: Long,
    val folderId: Long,
    val uid: Long,
    val messageId: String = "",
    val subject: String,
    val fromName: String,
    val fromAddr: String,
    val toAddr: String = "",
    val ccAddr: String = "",
    val dateMillis: Long,
    val preview: String = "",
    val bodyText: String = "",
    val bodyHtml: String = "",
    val unread: Boolean = true,
    val hasAttachments: Boolean = false,
    val verificationCode: String = "",
    val verificationLinks: String = "[]",
    val fetchedAt: Long = 0,
) {
    val links: List<String>
        get() = runCatching {
            val arr = JSONArray(verificationLinks)
            List(arr.length()) { i -> arr.optString(i) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())

    val hasVerification: Boolean get() = verificationCode.isNotBlank() || links.isNotEmpty()
}

/** 文件夹角色常量。 */
object FolderRole {
    const val INBOX = "inbox"
    const val SENT = "sent"
    const val DRAFTS = "drafts"
    const val TRASH = "trash"
    const val ARCHIVE = "archive"
    const val OTHER = "other"

    fun displayName(role: String, serverName: String, zh: Boolean): String = when (role) {
        INBOX -> if (zh) "收件箱" else "Inbox"
        SENT -> if (zh) "已发送" else "Sent"
        DRAFTS -> if (zh) "草稿" else "Drafts"
        TRASH -> if (zh) "废件箱" else "Trash"
        ARCHIVE -> if (zh) "归档" else "Archive"
        else -> serverName
    }
}

/** 账号色条候选色（与 Miuix 主题协调的 8 个色值）。 */
object AccountColors {
    val palette: List<Int> = listOf(
        0xFF36D167.toInt(), 0xFF3B82F6.toInt(), 0xFFA855F7.toInt(), 0xFFF59E0B.toInt(),
        0xFFEF4444.toInt(), 0xFFEC4899.toInt(), 0xFF14B8A6.toInt(), 0xFF6366F1.toInt(),
    )
    fun colorAt(index: Int): Int = palette[Math.floorMod(index, palette.size)]
}
