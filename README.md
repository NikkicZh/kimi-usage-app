# Kimi 用量看板（Android）

一个常驻展示的 Kimi Code 用量看板 App：把闲置的安卓手机常开常亮，实时展示周配额、速率窗口、并发上限等用量信息。

数据获取逻辑复刻自 VSCode 扩展 [Kayuii/kimi-usage](https://github.com/Kayuii/kimi-usage)（与官方 kimi-cli 相同的 OAuth device-code 登录流程）。

## 效果截图

![实机运行效果](docs/screenshots/dashboard.png)

## 功能

- **单屏大字仪表盘**：周配额已用百分比（超大字号）、进度条、已用/总量/剩余、重置倒计时
- **速率窗口**：短期限额用量与重置倒计时
- **pace 进度对齐**：按一周 168 小时计算时间进度，用量进度超前 10% 以内显示黄色、超过 10% 显示红色，正常为绿色
- **OAuth device-code 登录**：App 内展示验证码，任意浏览器打开确认页完成授权，无需粘贴 token
- **API Key 兜底**：支持 `sk-...` key 登录（在 [Kimi Code 控制台](https://www.kimi.com/code/console) 创建）
- **自动刷新**：每 60 秒拉取一次用量；token 临期自动刷新（提前 300 秒）
- **屏幕常亮**：`FLAG_KEEP_SCREEN_ON`，深色主题省电（OLED 友好）

## 技术栈

- Kotlin + Jetpack Compose（Material 3）
- AGP 9.2.1（内置 Kotlin，无需单独 KGP 插件）+ Gradle 9.4.1
- OkHttp（接口请求）+ kotlinx.serialization（JSON）
- DataStore Preferences（凭据存储，应用私有目录）
- minSdk 24 / targetSdk 36

## 接口说明

| 用途 | 端点 |
| --- | --- |
| 请求 device code | `POST https://auth.kimi.com/api/oauth/device_authorization` |
| 轮询/刷新 token | `POST https://auth.kimi.com/api/oauth/token` |
| 查询用量 | `GET https://api.kimi.com/coding/v1/usages` |

注意事项：

- token 端点出错时也返回 HTTP 200，需解析 body 中的 `error` 字段（`authorization_pending` / `slow_down` 继续轮询）。
- 用量接口必须带 `User-Agent: KimiCLI/1.6`，否则返回 `access_terminated_error`。
- 用量接口返回的数值字段均为字符串，需自行解析。
- `client_id` 使用 kimi-cli 官方值 `17e5f671-d194-4dfb-9706-5516cb48c098`。

## 构建

```bash
./gradlew assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`，安装到备用手机后登录即可常亮展示。

> 首次构建需在 `local.properties` 中配置 `sdk.dir` 指向本机 Android SDK（该文件不入库）。

## 安全说明

- OAuth token 与 API key 仅存储在应用私有 DataStore 中，不写入配置文件、不打印日志。
- `refresh_token` 轮换时会自动持久化新值；刷新失败（401/403）会自动清除凭据并要求重新登录。

## 目录结构

```
app/src/main/java/com/nikkiczh/kimiusage/
├── MainActivity.kt          # 入口，屏幕常亮
├── auth/                    # OAuth device flow、token 刷新、凭据存储
├── api/                     # 用量接口与 pace 计算
└── ui/                      # Compose 看板界面与 ViewModel
```

## 开发日志

开发动作留痕见 [docs/action-logs/](docs/action-logs/)（按日期分文件），协作规范见 [AGENTS.md](AGENTS.md)。
