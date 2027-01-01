package com.elegantgeek.egmail.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.elegantgeek.egmail.BuildConfig
import com.elegantgeek.egmail.core.AppGraph
import com.elegantgeek.egmail.eglc.EglcLevel
import com.elegantgeek.egmail.eglc.EglcQuery
import com.elegantgeek.egmail.eglc.EglcRecord
import com.elegantgeek.egui.ext.EgPopupDeckState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File

// ───────────────────────── 日志（EGLC） ─────────────────────────

@Composable
fun LogsPage(deck: EgPopupDeckState, nav: (SettingsRoute) -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    var keyword by remember { mutableStateOf("") }
    var levelIdx by remember { mutableIntStateOf(0) }
    val levels: List<EglcLevel?> = remember { listOf(null, EglcLevel.Trace, EglcLevel.Debug, EglcLevel.Info, EglcLevel.Warn, EglcLevel.Error, EglcLevel.Fatal) }
    val stats = remember(tick) { runCatching { AppGraph.logStore.stats() }.getOrNull() }
    val records = remember(tick, levelIdx) {
        runCatching {
            AppGraph.logStore.query(EglcQuery(minLevel = levels[levelIdx], limit = 200, newestFirst = true)).items
        }.getOrDefault(emptyList())
    }
    val filtered = remember(records, keyword) {
        if (keyword.isBlank()) records
        else records.filter {
            it.target.contains(keyword, ignoreCase = true) || it.message.contains(keyword, ignoreCase = true) || it.fields.contains(keyword, ignoreCase = true)
        }
    }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        SubPageHeader(tr("日志", "Logs"), onBack = { nav(SettingsRoute.Main) }) {
            ActionIcon(MiuixIcons.Symbol.Refresh.toImageVector(), tr("刷新", "Refresh")) { tick++ }
            ActionIcon(MiuixIcons.Symbol.Download.toImageVector(), tr("导出", "Export")) {
                scope.launch {
                    val r = withContext(Dispatchers.IO) {
                        runCatching {
                            val dir = File(AppGraph.appContext.filesDir, "eglc-exports").apply { mkdirs() }
                            val out = File(dir, "egmail-${System.currentTimeMillis()}.jsonl")
                            val n = AppGraph.logStore.export(EglcQuery(limit = 0, newestFirst = false), out.absolutePath)
                            out.absolutePath to n
                        }
                    }
                    val msg = r.fold(
                        onSuccess = { (path, n) -> tr("已导出 $n 条：", "Exported $n records: ") + path },
                        onFailure = { t -> tr("导出失败：", "Export failed: ") + (t.message ?: t.javaClass.simpleName) },
                    )
                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                }
            }
            ActionIcon(MiuixIcons.Symbol.Delete.toImageVector(), tr("清空", "Clear")) {
                deck.push(
                    title = tr("清空全部日志？", "Clear all logs?"),
                    subtitle = tr("EGLC 分段日志会被全部删除，不可恢复。", "All EGLC log segments will be deleted permanently."),
                    rows = emptyList(),
                    cancelText = tr("取消", "Cancel"),
                    confirmText = tr("清空", "Clear"),
                    onCancel = {},
                    onConfirm = {
                        runCatching { AppGraph.logStore.clear(0) }
                        tick++
                    },
                )
            }
        }
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = pageListPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                    Column {
                        Text(tr("EGLC 日志存储", "EGLC log storage"), style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = tr(
                                "记录 ${stats?.records ?: 0} · 分段 ${stats?.segments ?: 0} · 丢弃 ${stats?.dropped ?: 0} · 排队 ${stats?.queued ?: 0}\n字节 ${stats?.bytes ?: 0} · 写入失败 ${stats?.failedWrites ?: 0} · SDK ${AppGraph.eglcVersion}",
                                "Records ${stats?.records ?: 0} · Segments ${stats?.segments ?: 0} · Dropped ${stats?.dropped ?: 0} · Queued ${stats?.queued ?: 0}\nBytes ${stats?.bytes ?: 0} · Failed writes ${stats?.failedWrites ?: 0} · SDK ${AppGraph.eglcVersion}",
                            ),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = tr("口令 / token / 验证码 / 邮件正文不会写入日志；自动清理 max_files=8、64 MiB。", "Passwords / tokens / codes / mail bodies are never logged. Auto-prune max_files=8, 64 MiB."),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            item {
                EgTextField(keyword, { keyword = it }, label = tr("关键字过滤（target / message / fields）", "Filter (target / message / fields)"))
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    levels.forEachIndexed { i, lv ->
                        SelectChip(if (lv == null) tr("全部", "All") else lv.wire.uppercase(), levelIdx == i) { levelIdx = i }
                    }
                }
            }
            if (filtered.isEmpty()) {
                item { EmptyHint(tr("没有匹配的日志", "No matching logs")) }
            }
            items(filtered, key = { it.seq }) { rec -> LogRecordCard(rec) }
        }
    }
}

@Composable
private fun LogRecordCard(rec: EglcRecord) {
    Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(10.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val bg = when (rec.level) {
                    EglcLevel.Error, EglcLevel.Fatal -> MiuixTheme.colorScheme.errorContainer
                    EglcLevel.Warn -> MiuixTheme.colorScheme.tertiaryContainer
                    else -> MiuixTheme.colorScheme.secondaryContainer
                }
                val fg = when (rec.level) {
                    EglcLevel.Error, EglcLevel.Fatal -> MiuixTheme.colorScheme.onErrorContainer
                    EglcLevel.Warn -> MiuixTheme.colorScheme.onTertiaryContainer
                    else -> MiuixTheme.colorScheme.onSecondaryContainer
                }
                Chip(text = rec.level.wire.uppercase(), background = bg, contentColor = fg)
                Spacer(Modifier.padding(horizontal = 3.dp))
                Text(
                    text = rec.target,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = rec.ts.take(19).replace('T', ' '),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(text = rec.message, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurface)
            if (rec.fields.isNotBlank() && rec.fields != "{}") {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = rec.fields,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ───────────────────────── 关于 ─────────────────────────

@Composable
fun AboutPage(nav: (SettingsRoute) -> Unit) {
    val ctx = LocalContext.current
    val credits = listOf(
        "EGUI 0.25.1 — 基于 Miuix 的 Compose 插件层（EgTheme、玻璃悬浮导航栏、EgTabContent 转场、EgPopupDeck 牌堆、EgEgmPanel）",
        "Miuix 0.9.5 — 上游 MIUI / HyperOS 风格 Compose 组件库（随 EGUI 自包含本地 Maven 仓库提供）",
        "EGM 0.12.0 — Elegant Geek MCP Server SDK（内嵌 MCP 服务端：Streamable HTTP、强制 Bearer、多选具体 IPv4 绑定）",
        "EGLC 0.17.1 — Elegant Geek Log Core 纯 Rust 结构化日志 SDK（自建 JNI 桥 libegmail_eglc.so）",
        "AndroidX Activity Compose、Core KTX — 组件宿主与基础扩展",
        "AndroidX WorkManager 2.10.0 — 定时同步调度",
        "Android 版 JavaMail（com.sun.mail:android-mail 1.6.7 / android-activation）— IMAP / SMTP / MIME 协议实现",
        "Kotlin 2.5.0 · Compose Multiplatform 1.13 · Android Gradle Plugin 9.5.3 · Gradle 9.9.4 — 语言与构建工具链",
    )
    val references = listOf(
        "FairEmail（GPL-3.0）— 借鉴账号 / 文件夹 / 统一收件箱与设置结构思路",
        "Thunderbird for Android / K-9 Mail — 借鉴多账号组织与文件夹角色划分思路",
        "Flectar Mail — 借鉴本地验证码字段设计与 MCP 工具集设计",
        "MailX — 借鉴列表 / 详情交互细节",
    )
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        SubPageHeader(tr("关于", "About"), onBack = { nav(SettingsRoute.Main) })
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = pageListPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(18.dp)) {
                    Column {
                        Text(text = "EGMail", style = MiuixTheme.textStyles.title1, color = MiuixTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = tr("版本 ", "Version ") + BuildConfig.VERSION_NAME + " · GPL-3.0 · " + tr("开源、无付费门控", "open source, no paywall"),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = tr(
                                "自研安卓多账号邮箱客户端：多账号 IMAP/SMTP、统一收件箱、本地规则识别验证码与验证链接（收件箱行内 chip 一键复制 / 跳转）、内嵌 MCP 服务端（不内置 AI，AI 只从 MCP 接入）、EGLC 结构化日志、EGUI / Miuix 界面。",
                                "A from-scratch multi-account Android mail client: multi-account IMAP/SMTP, unified inbox, on-device verification-code & verification-link detection with inline copy/open chips, embedded MCP server (no built-in AI), EGLC logging and an EGUI / Miuix UI.",
                            ),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "https://github.com/ElegantGeek/EGMail",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.clickable { openUrl(ctx, "https://github.com/ElegantGeek/EGMail") },
                        )
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                    Column {
                        Text(tr("功能要点", "Highlights"), style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(6.dp))
                        for (line in listOf(
                            tr("QQ / 网易 163·126 / Gmail（应用密码）/ 自定义 IMAP+SMTP", "QQ / NetEase 163·126 / Gmail (app password) / custom IMAP+SMTP"),
                            tr("统一收件箱 + 账号筛选 + 文件夹浏览 + 纯文本读信（不加载远程内容）", "Unified inbox + account filter + folders + plain-text reading (no remote content)"),
                            tr("本地规则识别验证码 / 验证链接，收件箱行内 chip 一键复制 / 打开", "On-device code / link detection with inline copy/open chips"),
                            tr("实时验证提醒：后台监测新邮件，验证码 / 验证链接上岛（Android 16 Live Updates / 流体云），带一键复制 / 打开快捷按钮", "Live verification alerts: background mail monitoring shows codes / links as Android 16 Live Updates with one-tap actions"),
                            tr("EGM MCP 服务端：13 个工具，每个工具独立开关，Bearer 认证，默认 127.0.0.1:18990", "EGM MCP server: 13 tools, per-tool switches, Bearer auth, default 127.0.0.1:18990"),
                            tr("EGLC 日志：结构化记录、分段自动清理、查询与 JSONL 导出", "EGLC logs: structured records, auto-pruning, query and JSONL export"),
                            tr("无 Pro / 无内购 / 无闭源组件", "No Pro, no IAP, no closed-source components"),
                        )) {
                            Text("• $line", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(2.dp))
                        }
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                    Column {
                        Text(tr("引用清单（关于页展示）", "Credits"), style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(6.dp))
                        for (line in credits) {
                            Text("• $line", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            Spacer(Modifier.height(3.dp))
                        }
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                    Column {
                        Text(tr("参考的开源项目（仅借鉴思路）", "Inspired by open source"), style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(6.dp))
                        for (line in references) {
                            Text("• $line", style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            Spacer(Modifier.height(3.dp))
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
