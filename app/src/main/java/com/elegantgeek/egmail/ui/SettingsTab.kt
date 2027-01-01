package com.elegantgeek.egmail.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.elegantgeek.egmail.BuildConfig
import com.elegantgeek.egmail.core.AppGraph
import com.elegantgeek.egmail.core.PasswordCrypto
import com.elegantgeek.egmail.data.Account
import com.elegantgeek.egmail.data.AccountColors
import com.elegantgeek.egmail.eglc.EglcLevel
import com.elegantgeek.egmail.live.LiveMonitor
import com.elegantgeek.egmail.live.VerificationNotifier
import com.elegantgeek.egmail.mail.MailClient
import com.elegantgeek.egmail.mail.MailPresets
import com.elegantgeek.egmail.mail.ProviderPreset
import com.elegantgeek.egui.ext.EgCardRow
import com.elegantgeek.egui.ext.EgPopupDeckState
import com.elegantgeek.egui.ext.EgThemeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

sealed interface SettingsRoute {
    data object Main : SettingsRoute
    data object Accounts : SettingsRoute
    data class AccountEdit(val id: Long?) : SettingsRoute
    data object Mcp : SettingsRoute
    data object McpAddresses : SettingsRoute
    data object McpTools : SettingsRoute
    data object Logs : SettingsRoute
    data object About : SettingsRoute
}

private fun parentRoute(r: SettingsRoute): SettingsRoute = when (r) {
    is SettingsRoute.AccountEdit -> SettingsRoute.Accounts
    SettingsRoute.Accounts, SettingsRoute.Mcp, SettingsRoute.Logs, SettingsRoute.About -> SettingsRoute.Main
    SettingsRoute.McpAddresses, SettingsRoute.McpTools -> SettingsRoute.Mcp
    SettingsRoute.Main -> SettingsRoute.Main
}

@Composable
fun SettingsTab(
    deck: EgPopupDeckState,
    colorModeName: String,
    onColorModeChange: (String) -> Unit,
    themeColorIndex: Int,
    onThemeColorChange: (Int) -> Unit,
    zh: Boolean,
    onLanguageChange: (Boolean) -> Unit,
) {
    var route by remember { mutableStateOf<SettingsRoute>(SettingsRoute.Main) }
    BackHandler(enabled = route != SettingsRoute.Main) { route = parentRoute(route) }
    val nav: (SettingsRoute) -> Unit = { route = it }
    when (val r = route) {
        SettingsRoute.Main -> SettingsMain(
            deck = deck,
            colorModeName = colorModeName,
            onColorModeChange = onColorModeChange,
            themeColorIndex = themeColorIndex,
            onThemeColorChange = onThemeColorChange,
            zh = zh,
            onLanguageChange = onLanguageChange,
            nav = nav,
        )
        SettingsRoute.Accounts -> AccountsPage(nav)
        is SettingsRoute.AccountEdit -> AccountEditPage(r.id, deck, nav)
        SettingsRoute.Mcp -> McpPage(deck, nav)
        SettingsRoute.McpAddresses -> McpAddressesPage(nav)
        SettingsRoute.McpTools -> McpToolsPage(nav)
        SettingsRoute.Logs -> LogsPage(deck, nav)
        SettingsRoute.About -> AboutPage(nav)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsMain(
    deck: EgPopupDeckState,
    colorModeName: String,
    onColorModeChange: (String) -> Unit,
    themeColorIndex: Int,
    onThemeColorChange: (Int) -> Unit,
    zh: Boolean,
    onLanguageChange: (Boolean) -> Unit,
    nav: (SettingsRoute) -> Unit,
) {
    val version by AppGraph.dataVersion.collectAsState()
    val accounts = remember(version) { AppGraph.db.accounts() }
    val mcpState by AppGraph.mcp.state.collectAsState()
    val liveState by LiveMonitor.state.collectAsState()
    val ctx = LocalContext.current
    var liveTick by remember { mutableIntStateOf(0) }
    var liveEnabled by remember { mutableStateOf(AppGraph.prefs.liveMonitorEnabled) }
    val notifGranted = remember(liveTick, version) { VerificationNotifier.hasNotificationPermission(ctx) }
    val promotedAllowed = remember(liveTick, version) { VerificationNotifier.canPromote(ctx) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            AppGraph.prefs.liveMonitorEnabled = true
            liveEnabled = true
            LiveMonitor.start(ctx)
        } else {
            Toast.makeText(ctx, tr("未授予通知权限，无法显示实时提醒", "Notification permission is required for live alerts"), Toast.LENGTH_SHORT).show()
        }
        liveTick++
    }
    fun enableLive() {
        if (Build.VERSION.SDK_INT >= 33 && !VerificationNotifier.hasNotificationPermission(ctx)) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            AppGraph.prefs.liveMonitorEnabled = true
            liveEnabled = true
            LiveMonitor.start(ctx)
            liveTick++
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        PageHeader(tr("设置", "Settings"))
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = pageListPadding()) {
            item {
                SectionCard(tr("账户", "Accounts")) {
                    if (accounts.isEmpty()) {
                        SettingRow(tr("还没有邮箱账号", "No account yet"), tr("点右侧 + 添加 QQ / 网易 / Gmail 或自定义邮箱", "Tap + to add QQ / NetEase / Gmail or custom IMAP"))
                        HorizontalLine()
                    }
                    for (a in accounts) {
                        SettingRow(
                            title = a.name.ifBlank { a.email },
                            subtitle = a.email + " · " + a.imapHost,
                            onClick = { nav(SettingsRoute.AccountEdit(a.id)) },
                            trailing = { ColorDot(Color(a.color), 14) },
                        )
                        HorizontalLine()
                    }
                    SettingRow(
                        title = tr("添加账户", "Add account"),
                        subtitle = tr("QQ / 网易 163 / 126 / Gmail / 自定义 IMAP+SMTP", "QQ / NetEase / Gmail / custom IMAP+SMTP"),
                        onClick = { nav(SettingsRoute.AccountEdit(null)) },
                        trailing = {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                    )
                }
            }
            item {
                SectionCard(tr("外观", "Appearance")) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(tr("深浅模式", "Color mode"), style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ModeChip(tr("跟随系统", "System"), colorModeName == "system") { onColorModeChange("system") }
                            ModeChip(tr("浅色", "Light"), colorModeName == "light") { onColorModeChange("light") }
                            ModeChip(tr("深色", "Dark"), colorModeName == "dark") { onColorModeChange("dark") }
                        }
                    }
                    HorizontalLine()
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(tr("主题色", "Accent color"), style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EgThemeColor.entries.forEachIndexed { i, c ->
                                ModeChip(themeColorLabel(c), themeColorIndex == i) { onThemeColorChange(i) }
                            }
                        }
                    }
                    HorizontalLine()
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(tr("语言", "Language"), style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ModeChip("中文", zh) { onLanguageChange(true) }
                            ModeChip("English", !zh) { onLanguageChange(false) }
                        }
                    }
                }
            }
            item {
                SectionCard(tr("实时提醒（流体云 / 上岛）", "Live alerts (Fluid Cloud / island)")) {
                    SwitchRow(
                        title = tr("实时验证码提醒", "Live verification alerts"),
                        subtitle = tr("后台监测新邮件：验证码 / 验证链接直接上岛（Android 16 实时通知），带一键复制 / 打开按钮", "Monitors new mail in background and shows codes / links as Android 16 Live Updates with one-tap actions"),
                        checked = liveEnabled,
                        onCheckedChange = { checked ->
                            if (checked) {
                                enableLive()
                            } else {
                                AppGraph.prefs.liveMonitorEnabled = false
                                liveEnabled = false
                                LiveMonitor.stop(ctx)
                                liveTick++
                            }
                        },
                    )
                    HorizontalLine()
                    SettingRow(
                        title = tr("监测状态", "Monitor status"),
                        subtitle = if (liveState.running) {
                            tr("运行中 · ${liveState.accounts} 个账号", "Running · ${liveState.accounts} account(s)")
                        } else {
                            tr("未运行（需通知权限并保持应用可用）", "Stopped (needs notification permission)")
                        },
                    )
                    HorizontalLine()
                    SettingRow(
                        title = tr("通知权限", "Notification permission"),
                        subtitle = if (notifGranted) tr("已授权", "Granted") else tr("未授权，点击授权后才会显示实时提醒", "Not granted — tap to allow live alerts"),
                        trailingText = if (notifGranted) tr("已开启", "On") else tr("去授权", "Allow"),
                        onClick = if (!notifGranted) {
                            { if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else enableLive() }
                        } else null,
                    )
                    HorizontalLine()
                    SettingRow(
                        title = tr("系统实时通知 / 流体云设置", "System Live Updates / Fluid Cloud settings"),
                        subtitle = if (Build.VERSION.SDK_INT >= 36) {
                            if (promotedAllowed) tr("系统已允许实时通知，会以状态栏胶囊 / 流体云展示", "Allowed — shown as status bar chip / Live Update")
                            else tr("系统尚未允许实时通知，点此开启后再测试", "Not allowed yet — tap to enable before testing")
                        } else {
                            tr("当前系统低于 Android 16，将使用普通高优先级通知", "Below Android 16 — falls back to a high-priority notification")
                        },
                        onClick = { openLiveSettings(ctx) },
                    )
                    HorizontalLine()
                    SettingRow(
                        title = tr("发送测试验证码提醒", "Send test code alert"),
                        subtitle = tr("验证码 482913，带「复制验证码」快捷按钮", "Code 482913 with a Copy code action"),
                        onClick = { VerificationNotifier.postTest(ctx, "code") },
                    )
                    HorizontalLine()
                    SettingRow(
                        title = tr("发送测试验证链接提醒", "Send test link alert"),
                        subtitle = tr("模拟验证链接邮件，带「打开链接」快捷按钮", "Mock verification link with an Open link action"),
                        onClick = { VerificationNotifier.postTest(ctx, "link") },
                    )
                }
            }
            item {
                SectionCard(tr("服务", "Services")) {
                    SettingRow(
                        title = "MCP " + tr("服务", "server"),
                        subtitle = tr("内嵌 EGM 服务端，AI 通过 MCP 接入（不内置 AI）", "Embedded EGM server for external AI over MCP (no built-in AI)"),
                        trailingText = if (mcpState.running) tr("运行中", "Running") else tr("已停止", "Stopped"),
                        onClick = { nav(SettingsRoute.Mcp) },
                    )
                    HorizontalLine()
                    SettingRow(
                        title = tr("日志", "Logs"),
                        subtitle = "EGLC " + AppGraph.eglcVersion + " · " + tr("本地结构化日志与导出", "local structured logs & export"),
                        onClick = { nav(SettingsRoute.Logs) },
                    )
                }
            }
            item {
                SectionCard(tr("关于", "About")) {
                    SettingRow(
                        title = "EGMail",
                        subtitle = tr("版本", "Version") + " " + BuildConfig.VERSION_NAME + " · GPL-3.0 · " + tr("开源无付费", "open source, no paywall"),
                        onClick = { nav(SettingsRoute.About) },
                    )
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ModeChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Chip(
        text = text,
        background = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
        onClick = onClick,
    )
}

// ───────────────────────── 账户列表 ─────────────────────────

@Composable
private fun AccountsPage(nav: (SettingsRoute) -> Unit) {
    val version by AppGraph.dataVersion.collectAsState()
    val accounts = remember(version) { AppGraph.db.accounts() }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        SubPageHeader(tr("账户", "Accounts"), onBack = { nav(SettingsRoute.Main) }) {
            ActionIcon(MiuixIcons.Symbol.Add.toImageVector(), tr("添加账户", "Add account")) { nav(SettingsRoute.AccountEdit(null)) }
        }
        if (accounts.isEmpty()) {
            EmptyHint(tr("还没有邮箱账号\n点右上角 + 添加", "No mailbox yet.\nTap + to add one."))
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = pageListPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(accounts, key = { it.id }) { a ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        insideMargin = PaddingValues(0.dp),
                    ) {
                        SettingRow(
                            title = a.name.ifBlank { a.email },
                            subtitle = "${a.email}\nIMAP ${a.imapHost}:${a.imapPort} · SMTP ${a.smtpHost}:${a.smtpPort}",
                            onClick = { nav(SettingsRoute.AccountEdit(a.id)) },
                            trailing = { ColorDot(Color(a.color), 14) },
                        )
                    }
                }
            }
        }
    }
}

// ───────────────────────── 账户编辑 ─────────────────────────

@Composable
private fun AccountEditPage(accountId: Long?, deck: EgPopupDeckState, nav: (SettingsRoute) -> Unit) {
    val existing = remember(accountId) { accountId?.let { AppGraph.db.account(it) } }
    val isEdit = existing != null
    var presetId by remember { mutableStateOf(if (isEdit) "" else MailPresets.QQ.id) }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var email by remember { mutableStateOf(existing?.email ?: "") }
    var password by remember { mutableStateOf("") }
    var username by remember { mutableStateOf(existing?.username ?: "") }
    var imapHost by remember { mutableStateOf(existing?.imapHost ?: MailPresets.QQ.imapHost) }
    var imapPort by remember { mutableStateOf((existing?.imapPort ?: MailPresets.QQ.imapPort).toString()) }
    var imapSec by remember { mutableStateOf(existing?.imapSecurity ?: MailPresets.QQ.imapSecurity) }
    var smtpHost by remember { mutableStateOf(existing?.smtpHost ?: MailPresets.QQ.smtpHost) }
    var smtpPort by remember { mutableStateOf((existing?.smtpPort ?: MailPresets.QQ.smtpPort).toString()) }
    var smtpSec by remember { mutableStateOf(existing?.smtpSecurity ?: MailPresets.QQ.smtpSecurity) }
    var showAdvanced by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val zh = LocalZh.current

    fun applyPreset(p: ProviderPreset) {
        presetId = p.id
        if (p.id != MailPresets.CUSTOM.id) {
            imapHost = p.imapHost
            imapPort = p.imapPort.toString()
            imapSec = p.imapSecurity
            smtpHost = p.smtpHost
            smtpPort = p.smtpPort.toString()
            smtpSec = p.smtpSecurity
        }
        result = ""
    }

    fun validate(): String? {
        if (email.isBlank() || !email.contains('@')) return tr("请填写正确的邮箱地址", "Enter a valid email address")
        if (imapHost.isBlank() || smtpHost.isBlank()) return tr("请填写 IMAP / SMTP 服务器地址", "IMAP / SMTP host is required")
        if ((imapPort.toIntOrNull() ?: 0) !in 1..65535 || (smtpPort.toIntOrNull() ?: 0) !in 1..65535) return tr("端口必须是 1–65535", "Port must be 1–65535")
        if (!isEdit && password.isBlank()) return tr("请填写授权码 / 应用密码", "Authorization / app password is required")
        return null
    }

    fun buildAccount(): Account {
        val enc = if (password.isNotBlank()) PasswordCrypto.encrypt(password) else existing?.passwordEnc.orEmpty()
        return Account(
            id = existing?.id ?: 0,
            name = name.trim().ifBlank { email.trim().substringBefore('@') },
            email = email.trim(),
            color = existing?.color ?: AccountColors.colorAt(AppGraph.db.accounts().size),
            imapHost = imapHost.trim(),
            imapPort = imapPort.trim().toInt(),
            imapSecurity = imapSec,
            smtpHost = smtpHost.trim(),
            smtpPort = smtpPort.trim().toInt(),
            smtpSecurity = smtpSec,
            username = username.trim().ifBlank { email.trim() },
            passwordEnc = enc,
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
        )
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        SubPageHeader(if (isEdit) tr("编辑账户", "Edit account") else tr("添加账户", "Add account"), onBack = { nav(SettingsRoute.Accounts) })
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(tr("邮箱服务商", "Provider"), style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 4.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (p in MailPresets.all) {
                    ModeChip(p.label, presetId == p.id) { applyPreset(p) }
                }
            }
            val curPreset = MailPresets.byId(presetId.ifBlank { MailPresets.CUSTOM.id })
            if (curPreset.hint.isNotBlank()) {
                Text(
                    text = curPreset.hint,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            EgTextField(email, { email = it }, label = tr("邮箱地址", "Email address"), placeholder = "name@qq.com")
            EgTextField(name, { name = it }, label = tr("显示名称（可选）", "Display name (optional)"), placeholder = tr("默认取邮箱前缀", "Defaults to email prefix"))
            EgTextField(
                password,
                { password = it },
                label = if (isEdit) tr("授权码 / 应用密码（留空不修改）", "Authorization / app password (leave blank to keep)") else tr("授权码 / 应用密码", "Authorization / app password"),
                placeholder = tr("不是邮箱登录密码；QQ/网易填授权码，Gmail 填应用密码", "Not your login password; use authorization / app password"),
            )
            EgTextField(username, { username = it }, label = tr("登录用户名（可选，默认同邮箱）", "Login username (optional, defaults to email)"))

            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                Column {
                    SettingRow(
                        title = tr("高级设置：IMAP / SMTP 服务器", "Advanced: IMAP / SMTP servers"),
                        subtitle = "IMAP ${imapHost}:${imapPort} · SMTP ${smtpHost}:${smtpPort}",
                        onClick = { showAdvanced = !showAdvanced },
                        trailingText = if (showAdvanced) tr("收起", "Hide") else tr("展开", "Show"),
                    )
                    if (showAdvanced) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EgTextField(imapHost, { imapHost = it }, label = "IMAP " + tr("服务器", "host"))
                            EgTextField(imapPort, { imapPort = it }, label = "IMAP " + tr("端口", "port"))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (s in listOf(MailPresets.SEC_SSL, MailPresets.SEC_STARTTLS, MailPresets.SEC_NONE)) {
                                    ModeChip(secLabel(s), imapSec == s) { imapSec = s }
                                }
                            }
                            EgTextField(smtpHost, { smtpHost = it }, label = "SMTP " + tr("服务器", "host"))
                            EgTextField(smtpPort, { smtpPort = it }, label = "SMTP " + tr("端口", "port"))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (s in listOf(MailPresets.SEC_SSL, MailPresets.SEC_STARTTLS, MailPresets.SEC_NONE)) {
                                    ModeChip(secLabel(s), smtpSec == s) { smtpSec = s }
                                }
                            }
                        }
                    }
                }
            }

            if (result.isNotBlank()) {
                Text(
                    text = result,
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (result.startsWith("✓")) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                PrimaryButton(if (busy) tr("请稍候…", "Working…") else tr("测试连接", "Test"), modifier = Modifier.weight(1f), enabled = !busy) {
                    val err = validate()
                    if (err != null) {
                        result = err
                        return@PrimaryButton
                    }
                    val pwd = password.ifBlank { existing?.let { AppGraph.decryptPassword(it) }.orEmpty() }
                    busy = true
                    result = tr("正在测试 IMAP / SMTP 连接…", "Testing IMAP / SMTP…")
                    val acc = buildAccount()
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching { MailClient.testConnection(acc, pwd) } }
                        busy = false
                        result = r.fold(
                            onSuccess = { res ->
                                val mark = if (res.imapOk && res.smtpOk) tr("✓ ", "✓ ") else tr("✗ ", "✗ ")
                                mark + res.detail.replace("\n", "；")
                            },
                            onFailure = { t -> tr("✗ 测试失败：", "✗ Failed: ") + (t.message ?: t.javaClass.simpleName) },
                        )
                    }
                }
                PrimaryButton(tr("保存", "Save"), modifier = Modifier.weight(1f), enabled = !busy) {
                    val err = validate()
                    if (err != null) {
                        result = err
                        return@PrimaryButton
                    }
                    busy = true
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching {
                                val acc = buildAccount()
                                if (isEdit) {
                                    AppGraph.db.updateAccount(acc)
                                } else {
                                    val id = AppGraph.db.insertAccount(acc)
                                    AppGraph.log(EglcLevel.Info, "account", "account added", JSONObject().put("accountId", id).toString())
                                }
                            }
                        }
                        busy = false
                        ok.fold(
                            onSuccess = {
                                AppGraph.bumpData()
                                nav(SettingsRoute.Accounts)
                            },
                            onFailure = { t -> result = tr("✗ 保存失败：", "✗ Save failed: ") + (t.message ?: t.javaClass.simpleName) },
                        )
                    }
                }
            }
            if (isEdit && existing != null) {
                PrimaryButton(tr("删除账号", "Delete account"), modifier = Modifier.fillMaxWidth(), enabled = !busy) {
                    deck.push(
                        title = tr("删除账号？", "Delete account?"),
                        subtitle = existing.email + tr("\n会同时删除本地缓存邮件与识别结果（服务器邮件不受影响）。", "\nLocal cached mail and detections for this account will also be removed."),
                        rows = emptyList(),
                        cancelText = tr("取消", "Cancel"),
                        confirmText = tr("删除", "Delete"),
                        onCancel = {},
                        onConfirm = {
                            AppGraph.db.deleteAccount(existing.id)
                            AppGraph.log(EglcLevel.Info, "account", "account deleted", JSONObject().put("accountId", existing.id).toString())
                            AppGraph.bumpData()
                            nav(SettingsRoute.Accounts)
                        },
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Spacer(Modifier.height(navBottomPadding()))
        }
    }
}

@Composable
private fun secLabel(sec: String): String = when (sec) {
    MailPresets.SEC_SSL -> "SSL/TLS"
    MailPresets.SEC_STARTTLS -> "STARTTLS"
    else -> tr("无加密", "None")
}
