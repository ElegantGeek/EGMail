# 项目开发规范 — EGMail

- 项目：EGMail｜自研开源安卓多账号邮箱客户端（多账号 IMAP/SMTP、本地规则识别验证码/验证链接并出收件箱行内 chip、内嵌 EGM MCP 服务端、EGLC 日志、EGUI/Miuix 界面，不内置 AI、无付费门控，GPL-3.0）｜平台 Android（arm64-v8a，minSdk 26 / target 37）
- 已启用 skill：
  | skill | 负责面 |
  |---|---|
  | egui | 宿主 UI 接线：EgTheme、根 Box overlay EgNavigationBar、layerBackdrop、EgTabContent、EgPopupDeck、EgEgmPanel/EgEglcPanel、egui audit |
  | egm | 内嵌 MCP 服务端：EgmServer 装配、13 个 @EgmTool、Bearer token、多选具体 IPv4 绑定、独立工具开关、接入提示词 |
  | eglink | 设备连接与 APK 装机（easytier-mesh / adbd / eginstall / mcp-link 由 eglink 调度） |
  | egspec | 项目规范 AGENTS.md 与 ~/.egdev/projects.json 登记 / 校验 |
  | egabout | 关于页与引用清单核对（scan / list / check） |
  | eglc | EGLC 结构化日志接入：JNI 桥、app_id=EGMail、自动清理、查询 / 导出 |
- 约定：
  - 版本口径：最新版（以环境 skill 根当前版本为准，不写死版本号）；当前实际：EGUI 0.25.1 / Miuix 0.9.5 / EGM 0.12.0 / EGLC SDK 0.17.1（eglc Skill 0.19.1）。
  - 构建验证命令与环境：`JAVA_HOME=$HOME/.gradle/jdks/eclipse_adoptium-21-amd64-linux.2 ANDROID_HOME=/home/user/android-sdk ./gradlew :app:assembleRelease :app:testDebugUnitTest --no-daemon --console=plain`（Gradle 9.9.4 / AGP 9.5.3 / Kotlin 2.5.0）；EGLC JNI：`cd eglc-jni && ANDROID_NDK_HOME=/home/user/android-sdk/ndk/28.2.13676358 cargo ndk -t arm64-v8a -o ../app/src/main/jniLibs build --release --lib --offline`。
  - 目录禁区 / 用户约束：`local.properties`（含签名路径 / 口令）与 `.dl/`、`build/`、`.gradle/` 不入库；不内置 AI、不调云模型；不引入付费 / 闭源 / Pro 门控组件；口令 / token / 验证码 / 邮件正文不进日志；MCP 默认只绑 `127.0.0.1:18990` + 强制 Bearer，不默认 `0.0.0.0`。
  - 基线：git 提交 `docs: 初始化 EGMail 仓库与开发文档（M0）` + 本次 M0 功能提交（main）。
  - 开发文档：`docs/开发文档.md`
- 偏差审计：M0 相对 2026-12-30 设计稿的偏差 —— ① UI 根骨架由 `Scaffold(bottomBar)` 改为 EGUI 0.25.1 规范要求的根 Box overlay；② EGM 0.9.0 → 0.12.0、EGUI 0.24.0 → 0.25.1；③ 存储由 Room 改为原生 SQLiteOpenHelper（零额外依赖）；④ 邮件协议由 Jakarta/Angus Mail 改为 Android 版 JavaMail 1.6.7（android-mail）；⑤ MCP 空地址保存策略按 EGM 最新规范：清空 = 0 项并自动 stop，不弹窗；⑥ 读信正文只展示纯文本（HTML 仅提取文本与链接，未接 WebView）；⑦ 日志页自绘列表卡片（等价 EgEglcPanel 能力展示统计与查询，不使用全量列表面板）。egui audit：PASS。⑨ v0.1.1 修复 Release 下 JavaMail Provider 被 R8 改名/裁剪（`Session.getStore("imaps")`/`getTransport("smtp")` 报 `NoSuchProviderException: imaps/smtp`），`proguard-rules.pro` 保留 `javax.mail.** / javax.activation.** / com.sun.mail.**` 及 Provider/DataContentHandler 实现，mapping 确认类名未改。⑧ 真机首装启动崩溃（R8 裁剪 `WorkDatabase_Impl.<init>`）已通过 `proguard-rules.pro` 保留 Room/WorkManager/Startup 规则修复，重装后主 Activity 正常恢复并渲染邮件 Tab。
- 待验证 / 遗留：真机已验证：APK 安装成功（base.apk md5 与本地 release 一致）、启动无崩溃、邮件 Tab 与 EGUI 玻璃底栏渲染正常；其余账号添加 / 连接测试 / 同步 / 验证码 chip / 写信 / MCP 启停与工具调用 / 日志导出 / 主题与中英文切换 / 导航栏滚动与牌堆交互待验（设备经 EasyTier 中继转发，adb shell 常以 255 结束，eginstall 末步判失败但实际已安装）；HTML 正文渲染（WebView）未实现；Gmail 用应用密码而非 OAuth；IMAP IDLE 实时推送未实现（当前 WorkManager 定时 15 分钟 + 手动刷新）；附件展示 / 下载未实现；文件夹仅默认同步收件箱；`egabout check` 需以真实依赖清单复核。
- 引用清单（关于页展示）：
  | 名称（项目 / 组件） | 一句说明（版本可写实际使用版本或最新版） |
  |---|---|
  | EGUI 0.25.1 | 基于 Miuix 的 Compose 插件层：EgTheme、玻璃悬浮导航栏、EgTabContent 转场、EgPopupDeck 牌堆、EgEgmPanel 纯 UI 面板 |
  | Miuix 0.9.5 | 上游 MIUI / HyperOS 风格 Compose 组件库（随 EGUI 自包含本地 Maven 仓库提供，另用 miuix-icons-symbol 0.9.5 图标） |
  | EGM 0.12.0 | Elegant Geek MCP Server SDK：内嵌 Streamable HTTP MCP 服务端、强制 Bearer、多选具体 IPv4 绑定、每工具独立开关 |
  | EGLC 0.17.1 | Elegant Geek Log Core 纯 Rust 结构化日志 SDK：自建 JNI 桥 libegmail_eglc.so（eglc-jni，依赖 eglc / jni / serde_json） |
  | AndroidX Activity Compose 1.13.1 / Core KTX 1.19.0 | 组件宿主与基础扩展 |
  | AndroidX WorkManager 2.10.0 | 定时同步调度（周期任务 egmail-periodic-sync） |
  | Android 版 JavaMail（android-mail 1.6.7 / android-activation 1.6.7） | IMAP / SMTP / MIME 协议实现 |
  | Kotlin 2.5.0 · Compose Multiplatform 1.13 · Android Gradle Plugin 9.5.3 · Gradle 9.9.4 | 语言与构建工具链 |
  | kotlinx-coroutines-android 1.10.2 | Kotlin 协程（同步 / 网络 IO 调度） |
  | JUnit 4.13.2 | 单元测试框架（仅测试，VerificationEngineTest） |
  | FairEmail | 参考的开源项目（GPL-3.0）：借鉴账号 / 文件夹 / 统一收件箱与设置结构思路 |
  | Thunderbird for Android / K-9 Mail | 参考的开源项目：借鉴多账号组织与文件夹角色划分思路 |
  | Flectar Mail | 参考的开源项目：借鉴本地验证码字段设计与 MCP 工具集设计 |
  | MailX | 参考的开源项目：借鉴列表 / 详情交互细节 |
