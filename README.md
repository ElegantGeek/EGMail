# EGMail

自研开源安卓多账号邮件客户端。界面用 EGUI（Miuix 风格），内嵌 EGM MCP 服务端，日志走 EGLC；收件箱行内显示**验证码 chip（一键复制）**与**验证链接 chip（一键跳转）**。不内置 AI，AI 通过 MCP 接入；无付费门控、无闭源组件；许可证 GPL-3.0。

- 当前版本：v0.2.0（新增实时验证提醒：后台监测新邮件 → 验证码 / 验证链接直接上岛（Android 16 Live Updates / 流体云）→ 一键复制验证码 / 一键打开验证链接）
- 开发文档：[docs/开发文档.md](docs/开发文档.md)
- 许可证：GPL-3.0（见 [LICENSE](LICENSE)）

## 功能

- **多账号 IMAP / SMTP**：QQ 邮箱、网易邮箱（163/126）、Gmail（应用密码）、自定义服务器；授权码 / 应用密码用 Android Keystore（AES-256-GCM）加密存储
- **收件箱 / 文件夹 / 读信 / 写信回复**：统一收件箱 + 账号筛选、文件夹列表、纯文本读信、回复与写信（SMTP）
- **本地规则识别验证码与验证链接**（无 AI、不联网）：关键词窗口打分 + 年份 / 日期 / 金额 / 订单号过滤；链接按验证类关键词筛选并排除退订 / 跟踪 / CDN，最多 3 条
  - 收件箱列表行内 chip：`验证码 123456 · 复制`、`验证链接 · 打开`
  - 「验证码」Tab：验证码中心，汇总全部识别结果
- **实时验证提醒（流体云 / 上岛）**：前台服务常驻监测收件箱（5 秒增量轮询，断线自动重连，游标持久化）；新邮件识别到验证码 / 验证链接后推 Android 16 Live Updates（`POST_PROMOTED_NOTIFICATIONS` + `setRequestPromotedOngoing` + `setShortCriticalText`），状态栏胶囊 / 流体云 / Lunaris Bar 直接展示；通知快捷按钮「复制验证码」一键写剪贴板并收起，「打开链接」一键打开验证链接；低版本降级为普通高优先级通知
- **内嵌 MCP 服务端（EGM）**：Streamable HTTP，默认 `127.0.0.1:18990`，强制 Bearer token，绑定地址多选具体 IPv4，13 个工具每个可独立开关，一键复制接入提示词
- **EGLC 结构化日志**：JNI 桥接入 Rust SDK，自动清理（8 文件 / 64 MiB / 7 天），支持级别与关键字过滤、JSONL 导出
- **EGUI 界面**：玻璃悬浮导航栏（根级 Box overlay）、三 Tab 常驻转场、`EgPopupDeck` 弹窗牌堆、`EgEgmPanel` MCP 面板；7 预设主题色 + 跟随系统、亮暗 / 中英文即时切换
- 设置：账户管理 / 外观 / 实时提醒（开关、通知权限、系统实时通知/流体云设置入口、测试验证码/链接提醒）/ 服务（MCP、日志）/ 关于

## MCP 工具（13 个）

`get_status`、`list_accounts`、`list_folders`、`list_messages`、`search_messages`、`read_message`、`latest_verification_code`、`list_verification_links`、`mark_read`、`logs_triage`、`logs_query`、`logs_stats`、`logs_export`

## 构建

```bash
export JAVA_HOME=$HOME/.gradle/jdks/eclipse_adoptium-21-amd64-linux.2
export ANDROID_HOME=/home/user/android-sdk
./gradlew :app:assembleRelease :app:testDebugUnitTest --no-daemon --console=plain
```

- 依赖本地 Maven：`libs/EGUI-0.25.1-maven`、`libs/EGM-0.12.0-maven`
- EGLC JNI 桥在 `eglc-jni/`，预编译产物在 `app/src/main/jniLibs/arm64-v8a/libegmail_eglc.so`
- 签名配置读 `local.properties`（`KEYSTORE_PATH` / `KEY_ALIAS` / `KEYSTORE_PASS` / `KEY_PASSWORD`，不入库）

## 引用清单与致谢（关于页展示）

| 组件 | 说明 |
|---|---|
| EGUI 0.25.1 | 基于 Miuix 的 Compose 插件层：EgTheme、玻璃悬浮导航栏、EgTabContent 转场、EgPopupDeck 牌堆、EgEgmPanel 纯 UI 面板 |
| Miuix 0.9.5 | 上游 MIUI / HyperOS 风格 Compose 组件库（随 EGUI 自包含本地 Maven 仓库提供），另用 miuix-icons-symbol 0.9.5 图标 |
| EGM 0.12.0 | Elegant Geek MCP Server SDK：内嵌 Streamable HTTP MCP 服务端、强制 Bearer、多选具体 IPv4 绑定、每工具独立开关 |
| EGLC 0.17.1 | Elegant Geek Log Core 纯 Rust 结构化日志 SDK，自建 JNI 桥 libegmail_eglc.so |
| AndroidX Activity Compose 1.13.1 / Core KTX 1.19.0 | 组件宿主与基础扩展 |
| AndroidX WorkManager 2.10.0 | 定时同步调度 |
| Android 版 JavaMail（android-mail 1.6.7 / android-activation 1.6.7） | IMAP / SMTP / MIME 协议实现 |
| Kotlin 2.5.0 · Compose Multiplatform 1.13 · Android Gradle Plugin 9.5.3 · Gradle 9.9.4 | 语言与构建工具链 |
| kotlinx-coroutines-android 1.10.2 | Kotlin 协程 |
| JUnit 4.13.2 | 单元测试框架（仅测试） |

### 参考的开源项目（仅借鉴思路，不复制代码）

- FairEmail（GPL-3.0）：账号 / 文件夹 / 统一收件箱与设置结构思路
- Thunderbird for Android / K-9 Mail：多账号组织与文件夹角色划分思路
- Flectar Mail：本地验证码字段设计与 MCP 工具集设计
- MailX：列表 / 详情交互细节

## 红线

- 不内置 AI、不调云模型；AI 只从 MCP 接入
- 不引入付费 / 闭源组件（无 IAP、无 Pro 门控）
- 口令 / token / 验证码 / 邮件正文不进日志
- MCP 默认只绑 `127.0.0.1` + Bearer，不默认暴露 `0.0.0.0`
