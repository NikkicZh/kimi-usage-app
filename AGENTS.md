# AGENTS.md

## 项目简介

本项目是一个 Android 应用（Kimi 用量看板），用于在常开常亮的安卓手机上常驻展示 Kimi Code 的用量信息（周配额、速率窗口、会话计数等），定位是一个「用量信息看板」。

参考实现：[Kayuii/kimi-usage](https://github.com/Kayuii/kimi-usage)（VSCode 扩展，使用与官方 kimi-cli 相同的 OAuth device-code 登录流程获取配额数据）。

## 语言与文档规范（必须遵守）

- **提交信息（commit message）**：一律使用中文。
- **文档（README、docs/ 下所有文档）**：一律使用中文。
- **代码注释**：一律使用中文（标识符、API 名称等技术术语保留英文原文）。
- **AI 的思考过程与回复**：一律使用中文。

## 动作留痕日志（必须遵守）

- 所有开发动作（需求变更、架构决策、功能开发、问题修复、构建/发布等）都必须留痕。
- 日志存放路径：`docs/action-logs/`，按日期分文件，命名格式：`YYYY-MM-DD.md`。
- 每次完成一个动作后，在当天日志文件中追加一条记录，格式如下：

```markdown
## HH:mm 动作标题

- 背景/原因：……
- 动作内容：……
- 涉及文件：……
- 结果：……
```

- 如果当天的日志文件不存在，先创建并以 `# YYYY-MM-DD 动作日志` 作为标题。

## 技术约定

- 目标平台：Android（常开常亮设备做看板，需考虑屏幕常亮、自动刷新、低功耗等场景）。
- 实际选型（v0.1.0）：Kotlin + Jetpack Compose（Material 3）、AGP 9.2.1 + Gradle 9.4.1、OkHttp + kotlinx.serialization、DataStore Preferences、minSdk 24 / targetSdk 36。
- 注意：AGP 9 内置 Kotlin，**不要**再应用 `org.jetbrains.kotlin.android` 插件。
- 认证方式：OAuth device-code 流程（与官方 kimi-cli 一致），可选 API Key（sk-...）兜底。
- 凭据必须存储在应用私有存储中（DataStore Preferences），不得写入配置文件或日志。
