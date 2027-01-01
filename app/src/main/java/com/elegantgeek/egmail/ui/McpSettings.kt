package com.elegantgeek.egmail.ui

import android.widget.Toast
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.elegantgeek.egmail.core.AppGraph
import com.elegantgeek.egmail.mcp.McpCatalog
import com.elegantgeek.egui.ext.EgEgmPanel
import com.elegantgeek.egui.ext.EgEgmPanelState
import com.elegantgeek.egui.ext.EgEgmTool
import com.elegantgeek.egui.ext.EgPopupDeckState
import com.elegantgeek.egm.EgmNetworks
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** MCP 服务主页：EgEgmPanel 纯 UI 面板 + 网络地址 / 工具 / 提示词 / token / 端口（地址与工具折叠在二级页面）。 */
@Composable
fun McpPage(deck: EgPopupDeckState, nav: (SettingsRoute) -> Unit) {
    val state by AppGraph.mcp.state.collectAsState()
    val copy = rememberCopyText()
    val ctx = LocalContext.current
    var portText by remember { mutableStateOf(AppGraph.prefs.mcpPort.toString()) }
    val panelState = EgEgmPanelState(
        running = state.running,
        host = state.host,
        port = state.port,
        tools = McpCatalog.tools.map { EgEgmTool(it.name, it.description, it.readOnly) },
        isLoading = state.busy,
        isBusy = state.busy,
        error = state.error,
        statusMessage = state.statusMessage,
        lastRefreshed = state.lastRefreshed,
    )
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        SubPageHeader(tr("MCP 服务", "MCP server"), onBack = { nav(SettingsRoute.Main) })
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = pageListPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                EgEgmPanel(
                    state = panelState,
                    onStart = { AppGraph.mcp.start() },
                    onStop = { AppGraph.mcp.stop() },
                    onRefresh = { AppGraph.mcp.refresh() },
                )
            }
            item {
                SectionCard(tr("配置（二级页面）", "Configuration (sub pages)")) {
                    SettingRow(
                        title = tr("网络地址", "Bind addresses"),
                        subtitle = if (state.boundAddresses.isEmpty()) tr("已清空：保存空列表会停止服务（不监听）", "Empty: saving an empty list stops the server")
                        else state.boundAddresses.joinToString(", "),
                        onClick = { nav(SettingsRoute.McpAddresses) },
                    )
                    HorizontalLine()
                    SettingRow(
                        title = tr("MCP 工具", "MCP tools"),
                        subtitle = tr("已启用", "Enabled") + " ${state.enabledTools.size} / ${McpCatalog.tools.size} · " + tr("每个工具可独立开关", "each tool can be toggled"),
                        onClick = { nav(SettingsRoute.McpTools) },
                    )
                }
            }
            item {
                SectionCard(tr("接入 AI 客户端", "Connect AI client")) {
                    SettingRow(
                        title = tr("复制接入提示词", "Copy client prompt"),
                        subtitle = tr("含明文 Bearer token；只写入剪贴板，不写日志", "Contains the plaintext Bearer token; clipboard only, never logged"),
                        onClick = {
                            val p = AppGraph.mcp.clientPrompt()
                            if (p.isNullOrBlank()) {
                                Toast.makeText(ctx, tr("请先添加并保存非空网络地址，再启动服务", "Add and save a non-empty bind address and start the server first"), Toast.LENGTH_SHORT).show()
                            } else {
                                copy(p, tr("已复制接入提示词", "Client prompt copied"))
                            }
                        },
                    )
                    HorizontalLine()
                    SettingRow(
                        title = tr("重置 Bearer token", "Reset Bearer token"),
                        subtitle = tr("当前（脱敏）：", "Current (masked): ") + state.maskedToken,
                        onClick = {
                            deck.push(
                                title = tr("重置 token？", "Reset token?"),
                                subtitle = tr("重置后旧客户端会立即 401，需重新复制接入提示词。", "Old clients will get 401 immediately; copy the new prompt."),
                                rows = emptyList(),
                                cancelText = tr("取消", "Cancel"),
                                confirmText = tr("重置", "Reset"),
                                onCancel = {},
                                onConfirm = { AppGraph.mcp.regenerateToken() },
                            )
                        },
                    )
                }
            }
            item {
                SectionCard(tr("端口", "Port")) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        EgTextField(portText, { portText = it.filter { c -> c.isDigit() } }, label = tr("监听端口（1024–65535，默认 18990）", "Port (1024–65535, default 18990)"))
                        Spacer(Modifier.height(8.dp))
                        PrimaryButton(tr("保存端口", "Save port"), modifier = Modifier.fillMaxWidth()) {
                            val p = portText.toIntOrNull()
                            if (p == null) {
                                Toast.makeText(ctx, tr("端口必须是数字", "Port must be a number"), Toast.LENGTH_SHORT).show()
                            } else {
                                AppGraph.mcp.savePort(p)
                                Toast.makeText(ctx, tr("已保存", "Saved"), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

// ───────────────────────── 网络地址（多选具体 IPv4） ─────────────────────────

data class AddrOption(val address: String, val label: String)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun McpAddressesPage(nav: (SettingsRoute) -> Unit) {
    val state by AppGraph.mcp.state.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    val options = remember(tick) {
        runCatching {
            EgmNetworks.list().flatMap { iface ->
                val label = iface.displayName.ifBlank { iface.name }
                iface.addresses.map { AddrOption(it.address, label) }
            }.distinctBy { it.address }.sortedWith(compareBy<AddrOption> { if (it.address == "127.0.0.1") 0 else 1 }.thenBy { it.address })
        }.getOrDefault(emptyList())
    }
    var selected by remember { mutableStateOf(state.boundAddresses.toSet()) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        SubPageHeader(tr("网络地址", "Bind addresses"), onBack = { nav(SettingsRoute.Mcp) }) {
            ActionIcon(MiuixIcons.Symbol.Refresh.toImageVector(), tr("刷新", "Refresh")) { tick++ }
        }
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = tr(
                    "多选要监听的具体 IPv4；127.0.0.1 是普通一项（只允许本机访问）。清空后保存 = 0 项，MCP 服务会自动停止且不监听；保存后生效。",
                    "Pick concrete IPv4 addresses to bind. 127.0.0.1 is an ordinary item (local only). Saving an empty list = 0 items and stops the MCP server (no listener). Applies on save.",
                ),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(text = tr("全选", "Select all"), onClick = { selected = options.map { it.address }.toSet() })
                Chip(text = tr("清空", "Clear"), onClick = { selected = emptySet() })
                Chip(text = tr("已选 ${selected.size}", "Selected ${selected.size}"))
            }
            Spacer(Modifier.height(10.dp))
            if (options.isEmpty()) {
                Text(tr("未枚举到可用的 IPv4 地址", "No IPv4 address found"), style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (o in options) {
                    val sel = o.address in selected
                    Chip(
                        text = (if (sel) "✓ " else "") + o.address + "  " + o.label,
                        background = if (sel) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (sel) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                        onClick = {
                            selected = if (sel) selected - o.address else selected + o.address
                        },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            PrimaryButton(tr("保存并应用", "Save & apply"), modifier = Modifier.fillMaxWidth()) {
                AppGraph.mcp.saveAddresses(selected.toList())
                nav(SettingsRoute.Mcp)
            }
            Spacer(Modifier.height(24.dp))
            Spacer(Modifier.height(navBottomPadding()))
        }
    }
}

// ───────────────────────── MCP 工具开关 ─────────────────────────

@Composable
fun McpToolsPage(nav: (SettingsRoute) -> Unit) {
    val state by AppGraph.mcp.state.collectAsState()
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        SubPageHeader(tr("MCP 工具", "MCP tools"), onBack = { nav(SettingsRoute.Mcp) })
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = pageListPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(
                    text = tr(
                        "已启用 ${state.enabledTools.size} / ${McpCatalog.tools.size}。每个工具可独立开关；运行中修改会自动重启服务使注册表生效。",
                        "Enabled ${state.enabledTools.size} / ${McpCatalog.tools.size}. Each tool can be toggled independently; changes restart the running server to rebuild the registry.",
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            items(McpCatalog.tools, key = { it.name }) { spec ->
                Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
                    SwitchRow(
                        title = spec.name + " · " + spec.title,
                        subtitle = spec.description,
                        checked = spec.name in state.enabledTools,
                        onCheckedChange = { AppGraph.mcp.setToolEnabled(spec.name, it) },
                    )
                }
            }
        }
    }
}
