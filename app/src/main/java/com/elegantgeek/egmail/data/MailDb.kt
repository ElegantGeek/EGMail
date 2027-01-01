package com.elegantgeek.egmail.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** EGMail 本地数据库（SQLite）：账号 / 文件夹 / 邮件（含验证码与验证链接识别结果）。 */
class MailDb(context: Context) : SQLiteOpenHelper(context, "egmail.db", null, 1) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE accounts(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                email TEXT NOT NULL,
                color INTEGER NOT NULL,
                imap_host TEXT NOT NULL,
                imap_port INTEGER NOT NULL,
                imap_security TEXT NOT NULL,
                smtp_host TEXT NOT NULL,
                smtp_port INTEGER NOT NULL,
                smtp_security TEXT NOT NULL,
                username TEXT NOT NULL,
                password_enc TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )""",
        )
        db.execSQL(
            """CREATE TABLE folders(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                account_id INTEGER NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
                server_name TEXT NOT NULL,
                display_name TEXT NOT NULL,
                role TEXT NOT NULL,
                UNIQUE(account_id, server_name)
            )""",
        )
        db.execSQL(
            """CREATE TABLE messages(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                account_id INTEGER NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
                folder_id INTEGER NOT NULL REFERENCES folders(id) ON DELETE CASCADE,
                uid INTEGER NOT NULL,
                message_id TEXT NOT NULL DEFAULT '',
                subject TEXT NOT NULL DEFAULT '',
                from_name TEXT NOT NULL DEFAULT '',
                from_addr TEXT NOT NULL DEFAULT '',
                to_addr TEXT NOT NULL DEFAULT '',
                cc_addr TEXT NOT NULL DEFAULT '',
                date INTEGER NOT NULL DEFAULT 0,
                preview TEXT NOT NULL DEFAULT '',
                body_text TEXT NOT NULL DEFAULT '',
                body_html TEXT NOT NULL DEFAULT '',
                unread INTEGER NOT NULL DEFAULT 1,
                has_attachments INTEGER NOT NULL DEFAULT 0,
                verification_code TEXT NOT NULL DEFAULT '',
                verification_links TEXT NOT NULL DEFAULT '[]',
                fetched_at INTEGER NOT NULL DEFAULT 0,
                UNIQUE(folder_id, uid)
            )""",
        )
        db.execSQL("CREATE INDEX idx_messages_date ON messages(date DESC)")
        db.execSQL("CREATE INDEX idx_messages_folder ON messages(folder_id, date DESC)")
        db.execSQL("CREATE INDEX idx_messages_code ON messages(verification_code)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // ───────────── 账号 ─────────────

    private fun readAccount(c: Cursor) = Account(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        name = c.getString(c.getColumnIndexOrThrow("name")),
        email = c.getString(c.getColumnIndexOrThrow("email")),
        color = c.getInt(c.getColumnIndexOrThrow("color")),
        imapHost = c.getString(c.getColumnIndexOrThrow("imap_host")),
        imapPort = c.getInt(c.getColumnIndexOrThrow("imap_port")),
        imapSecurity = c.getString(c.getColumnIndexOrThrow("imap_security")),
        smtpHost = c.getString(c.getColumnIndexOrThrow("smtp_host")),
        smtpPort = c.getInt(c.getColumnIndexOrThrow("smtp_port")),
        smtpSecurity = c.getString(c.getColumnIndexOrThrow("smtp_security")),
        username = c.getString(c.getColumnIndexOrThrow("username")),
        passwordEnc = c.getString(c.getColumnIndexOrThrow("password_enc")),
        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at")),
    )

    @Synchronized
    fun accounts(): List<Account> {
        val out = ArrayList<Account>()
        readableDatabase.rawQuery("SELECT * FROM accounts ORDER BY created_at ASC, id ASC", null).use { c ->
            while (c.moveToNext()) out += readAccount(c)
        }
        return out
    }

    @Synchronized
    fun account(id: Long): Account? {
        readableDatabase.rawQuery("SELECT * FROM accounts WHERE id = ?", arrayOf(id.toString())).use { c ->
            return if (c.moveToFirst()) readAccount(c) else null
        }
    }

    private fun accountValues(a: Account) = ContentValues().apply {
        put("name", a.name)
        put("email", a.email)
        put("color", a.color)
        put("imap_host", a.imapHost)
        put("imap_port", a.imapPort)
        put("imap_security", a.imapSecurity)
        put("smtp_host", a.smtpHost)
        put("smtp_port", a.smtpPort)
        put("smtp_security", a.smtpSecurity)
        put("username", a.username)
        put("password_enc", a.passwordEnc)
        put("created_at", a.createdAt)
    }

    @Synchronized
    fun insertAccount(a: Account): Long =
        writableDatabase.insertOrThrow("accounts", null, accountValues(a))

    @Synchronized
    fun updateAccount(a: Account) {
        writableDatabase.update("accounts", accountValues(a), "id = ?", arrayOf(a.id.toString()))
    }

    @Synchronized
    fun deleteAccount(id: Long) {
        writableDatabase.delete("accounts", "id = ?", arrayOf(id.toString()))
    }

    // ───────────── 文件夹 ─────────────

    private fun readFolder(c: Cursor) = Folder(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        accountId = c.getLong(c.getColumnIndexOrThrow("account_id")),
        serverName = c.getString(c.getColumnIndexOrThrow("server_name")),
        displayName = c.getString(c.getColumnIndexOrThrow("display_name")),
        role = c.getString(c.getColumnIndexOrThrow("role")),
    )

    @Synchronized
    fun folders(accountId: Long): List<Folder> {
        val out = ArrayList<Folder>()
        readableDatabase.rawQuery("SELECT * FROM folders WHERE account_id = ? ORDER BY id ASC", arrayOf(accountId.toString())).use { c ->
            while (c.moveToNext()) out += readFolder(c)
        }
        return out
    }

    @Synchronized
    fun allFolders(): List<Folder> {
        val out = ArrayList<Folder>()
        readableDatabase.rawQuery("SELECT * FROM folders ORDER BY account_id ASC, id ASC", null).use { c ->
            while (c.moveToNext()) out += readFolder(c)
        }
        return out
    }

    @Synchronized
    fun folder(id: Long): Folder? {
        readableDatabase.rawQuery("SELECT * FROM folders WHERE id = ?", arrayOf(id.toString())).use { c ->
            return if (c.moveToFirst()) readFolder(c) else null
        }
    }

    @Synchronized
    fun upsertFolders(accountId: Long, list: List<Folder>): List<Folder> {
        val db = writableDatabase
        for (f in list) {
            val cv = ContentValues().apply {
                put("account_id", accountId)
                put("server_name", f.serverName)
                put("display_name", f.displayName)
                put("role", f.role)
            }
            db.insertWithOnConflict("folders", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
        return folders(accountId)
    }

    @Synchronized
    fun ensureFolder(accountId: Long, serverName: String, displayName: String, role: String): Folder {
        val existing = folders(accountId).firstOrNull { it.serverName == serverName }
        if (existing != null) return existing
        val cv = ContentValues().apply {
            put("account_id", accountId)
            put("server_name", serverName)
            put("display_name", displayName)
            put("role", role)
        }
        val id = writableDatabase.insertWithOnConflict("folders", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        return folders(accountId).firstOrNull { it.serverName == serverName } ?: Folder(id = id, accountId = accountId, serverName = serverName, displayName = displayName, role = role)
    }

    // ───────────── 邮件 ─────────────

    private fun readMessage(c: Cursor) = Message(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        accountId = c.getLong(c.getColumnIndexOrThrow("account_id")),
        folderId = c.getLong(c.getColumnIndexOrThrow("folder_id")),
        uid = c.getLong(c.getColumnIndexOrThrow("uid")),
        messageId = c.getString(c.getColumnIndexOrThrow("message_id")),
        subject = c.getString(c.getColumnIndexOrThrow("subject")),
        fromName = c.getString(c.getColumnIndexOrThrow("from_name")),
        fromAddr = c.getString(c.getColumnIndexOrThrow("from_addr")),
        toAddr = c.getString(c.getColumnIndexOrThrow("to_addr")),
        ccAddr = c.getString(c.getColumnIndexOrThrow("cc_addr")),
        dateMillis = c.getLong(c.getColumnIndexOrThrow("date")),
        preview = c.getString(c.getColumnIndexOrThrow("preview")),
        bodyText = c.getString(c.getColumnIndexOrThrow("body_text")),
        bodyHtml = c.getString(c.getColumnIndexOrThrow("body_html")),
        unread = c.getInt(c.getColumnIndexOrThrow("unread")) != 0,
        hasAttachments = c.getInt(c.getColumnIndexOrThrow("has_attachments")) != 0,
        verificationCode = c.getString(c.getColumnIndexOrThrow("verification_code")),
        verificationLinks = c.getString(c.getColumnIndexOrThrow("verification_links")),
        fetchedAt = c.getLong(c.getColumnIndexOrThrow("fetched_at")),
    )

    private fun messageValues(m: Message) = ContentValues().apply {
        put("account_id", m.accountId)
        put("folder_id", m.folderId)
        put("uid", m.uid)
        put("message_id", m.messageId)
        put("subject", m.subject)
        put("from_name", m.fromName)
        put("from_addr", m.fromAddr)
        put("to_addr", m.toAddr)
        put("cc_addr", m.ccAddr)
        put("date", m.dateMillis)
        put("preview", m.preview)
        put("body_text", m.bodyText)
        put("body_html", m.bodyHtml)
        put("unread", if (m.unread) 1 else 0)
        put("has_attachments", if (m.hasAttachments) 1 else 0)
        put("verification_code", m.verificationCode)
        put("verification_links", m.verificationLinks)
        put("fetched_at", m.fetchedAt)
    }

    data class UpsertResult(val newCount: Int, val inserted: List<Message>)

    /** 写入或更新一批邮件（按 folder_id + uid 去重）；返回新增条数与新增邮件（带本地 id）。 */
    @Synchronized
    fun upsertMessages(list: List<Message>): UpsertResult {
        val db = writableDatabase
        val insertedList = ArrayList<Message>()
        for (m in list) {
            val cv = messageValues(m)
            val id = db.insertWithOnConflict("messages", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            if (id == -1L) {
                db.update("messages", cv, "folder_id = ? AND uid = ?", arrayOf(m.folderId.toString(), m.uid.toString()))
            } else {
                insertedList += m.copy(id = id)
            }
        }
        return UpsertResult(insertedList.size, insertedList)
    }

    /** 某文件夹本地已同步的最大 UID（无记录返回 0）。 */
    @Synchronized
    fun maxUid(folderId: Long): Long {
        readableDatabase.rawQuery("SELECT MAX(uid) FROM messages WHERE folder_id = ?", arrayOf(folderId.toString())).use { c ->
            return if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
        }
    }

    @Synchronized
    fun message(id: Long): Message? {
        readableDatabase.rawQuery("SELECT * FROM messages WHERE id = ?", arrayOf(id.toString())).use { c ->
            return if (c.moveToFirst()) readMessage(c) else null
        }
    }

    @Synchronized
    fun markRead(id: Long, unread: Boolean) {
        val cv = ContentValues().apply { put("unread", if (unread) 1 else 0) }
        writableDatabase.update("messages", cv, "id = ?", arrayOf(id.toString()))
    }

    /** 统一收件箱（所有账号 role=inbox 的邮件，按时间倒序）。 */
    @Synchronized
    fun inboxMessages(accountId: Long?, limit: Int = 200, offset: Int = 0): List<Message> {
        val where = StringBuilder("f.role = ?")
        val args = ArrayList<String>()
        args += FolderRole.INBOX
        if (accountId != null) {
            where.append(" AND m.account_id = ?")
            args += accountId.toString()
        }
        args += limit.toString()
        args += offset.toString()
        val out = ArrayList<Message>()
        readableDatabase.rawQuery(
            "SELECT m.* FROM messages m JOIN folders f ON m.folder_id = f.id WHERE $where ORDER BY m.date DESC, m.id DESC LIMIT ? OFFSET ?",
            args.toTypedArray(),
        ).use { c -> while (c.moveToNext()) out += readMessage(c) }
        return out
    }

    /** 某文件夹邮件（任意 role）。 */
    @Synchronized
    fun folderMessages(folderId: Long, limit: Int = 200, offset: Int = 0): List<Message> {
        val out = ArrayList<Message>()
        readableDatabase.rawQuery(
            "SELECT * FROM messages WHERE folder_id = ? ORDER BY date DESC, id DESC LIMIT ? OFFSET ?",
            arrayOf(folderId.toString(), limit.toString(), offset.toString()),
        ).use { c -> while (c.moveToNext()) out += readMessage(c) }
        return out
    }

    /** 全文搜索（主题 / 发件人 / 摘要 / 正文）。 */
    @Synchronized
    fun searchMessages(query: String, accountId: Long? = null, limit: Int = 50): List<Message> {
        val q = "%${query.replace("%", "\\%").replace("_", "\\_")}%"
        val where = StringBuilder("(subject LIKE ? ESCAPE '\\' OR from_addr LIKE ? ESCAPE '\\' OR from_name LIKE ? ESCAPE '\\' OR preview LIKE ? ESCAPE '\\' OR body_text LIKE ? ESCAPE '\\')")
        val args = arrayListOf(q, q, q, q, q)
        if (accountId != null) {
            where.append(" AND account_id = ?")
            args += accountId.toString()
        }
        args += limit.toString()
        val out = ArrayList<Message>()
        readableDatabase.rawQuery(
            "SELECT * FROM messages WHERE $where ORDER BY date DESC, id DESC LIMIT ?",
            args.toTypedArray(),
        ).use { c -> while (c.moveToNext()) out += readMessage(c) }
        return out
    }

    /** 带验证码或验证链接的邮件（验证码中心 / MCP / 列表）。 */
    @Synchronized
    fun verificationMessages(accountId: Long? = null, sinceMs: Long = 0L, limit: Int = 100): List<Message> {
        val where = StringBuilder("(verification_code != '' OR (verification_links != '' AND verification_links != '[]'))")
        val args = ArrayList<String>()
        if (accountId != null) {
            where.append(" AND account_id = ?")
            args += accountId.toString()
        }
        if (sinceMs > 0) {
            where.append(" AND date >= ?")
            args += sinceMs.toString()
        }
        args += limit.toString()
        val out = ArrayList<Message>()
        readableDatabase.rawQuery(
            "SELECT * FROM messages WHERE $where ORDER BY date DESC, id DESC LIMIT ?",
            args.toTypedArray(),
        ).use { c -> while (c.moveToNext()) out += readMessage(c) }
        return out
    }

    // ───────────── 统计 ─────────────

    @Synchronized
    fun unreadCount(accountId: Long? = null): Int {
        val sql = if (accountId == null) {
            "SELECT COUNT(*) FROM messages m JOIN folders f ON m.folder_id=f.id WHERE m.unread=1 AND f.role='${FolderRole.INBOX}'"
        } else {
            "SELECT COUNT(*) FROM messages m JOIN folders f ON m.folder_id=f.id WHERE m.unread=1 AND f.role='${FolderRole.INBOX}' AND m.account_id=${accountId}"
        }
        readableDatabase.rawQuery(sql, null).use { c -> return if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    @Synchronized
    fun messageCount(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM messages", null).use { c -> return if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    @Synchronized
    fun verificationCount(sinceMs: Long = 0L): Int {
        val sql = if (sinceMs > 0) {
            "SELECT COUNT(*) FROM messages WHERE (verification_code != '' OR (verification_links != '' AND verification_links != '[]')) AND date >= $sinceMs"
        } else {
            "SELECT COUNT(*) FROM messages WHERE verification_code != '' OR (verification_links != '' AND verification_links != '[]')"
        }
        readableDatabase.rawQuery(sql, null).use { c -> return if (c.moveToFirst()) c.getInt(0) else 0 }
    }
}
