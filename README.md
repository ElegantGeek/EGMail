# EGMail

开源安卓多账号邮件客户端（自研）。界面用 EGUI（Miuix 风格），内嵌 EGM MCP 服务端，日志走 EGLC；收件箱行内显示**验证码 chip（一键复制）**与**验证链接 chip（一键跳转）**。不内置 AI，AI 通过 MCP 接入。

- 状态：M0（初始化：仓库 + 文档 + 骨架）
- 开发文档：[docs/开发文档.md](docs/开发文档.md)
- 许可证：GPL-3.0（见 LICENSE）

## 规划中的能力

- 多账号 IMAP / SMTP：QQ 邮箱、网易邮箱（授权码）、Gmail（应用密码）与自定义服务器
- 统一收件箱 + 按账号/文件夹浏览，读信、基础写信/回复
- 本地规则识别验证码与验证链接（无 AI），收件箱预览行内 chip：`复制` / `打开`
- 内嵌 MCP 服务端（EGM，Streamable HTTP，默认 `127.0.0.1`，Bearer 鉴权，工具单独开关）
- 设置页：账号 / 通用 / MCP（EgEgmPanel）/ 日志（EgEglcPanel）/ 关于
- EGLC 结构化日志（JSONL，自动清理）

## 借鉴的开源项目（只借鉴、不引入付费或闭源组件）

- FairEmail（GPLv3，Java）
- Thunderbird for Android / K-9 Mail（Kotlin）
- Flectar Mail（AGPL-3.0，Rust）
- MailX