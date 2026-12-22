# KugouAutoSignin

酷狗概念版每日自动签到的 LSPosed 模块。

**当前适配：酷狗概念版 5.3.4 (11640)**（上一版适配 5.2.9 (11590)），作用域 `com.kugou.android.lite`。

## 版本适配记录

### v1.0.1 — 适配 5.3.4 (11640)

5.3.4 的 R8 把**账号环境类**重打包了（方法名没变、类名变了）：

| 依赖 | 5.2.9 | 5.3.4 |
| --- | --- | --- |
| kugouid / token | `com.kugou.common.environment.a` 的 `V0()J` / `M0()String` | **`hx.a`** 的 `V0()J` / `M0()String` |
| 签名参数生成 | `com.kugou.common.network.y#d(Map,String)`（void） | 同名，返回类型变为 `Map` |
| Retrofit 构造器 | `retrofit2.w$b` 的 `n/o/m/e` | 不变 |
| 接口 | `IChannelCommonService#post3(Map,RequestBody)` | 不变 |
| 设置页 | `SettingFragment#onCreate`、`Preference#r0/p0/m0/l0`、`PreferenceGroup#z0` | 不变 |

旧版因为账号类找不到，在 `Activity.onResume` 里抛 `XposedHelpers$ClassNotFoundError`（被 try/catch 吞掉 → 自动签到从不执行），点设置入口没人接 → 直接 FC。

修复方式：

1. 账号类改为候选表：`hx.a` → `com.kugou.common.environment.a`，逐个小厂尝试；
2. 两者都失效时，用 `com.kugou.common.network.y.d(Map, "")` 回写的 `userid` / `token` 兜底，**不再硬依赖混淆类名**；
3. 适配 `d()` 的返回类型 `void` → `Map`；
4. 设置页弹窗全量 try/catch，类名再变也不会 FC。

实机验证（酷狗概念版 5.3.4 / Android 17，模块写回酷狗私有存储的记录）：

```
2026-12-23
每日签到：领取成功
VIP 领取：领取成功
```

两个接口均可用（`/youth/v1/listen_song/upgrade_vip_reward` 虽已从 5.3.4 包内移除，服务端仍有效）。

## 安装与使用

1. 安装 Release 中的 `KugouAutoSignin-*.apk`；
2. **LSPosed 中启用模块，并勾选作用域「酷狗概念版」**——只勾作用域、不打开「启用模块」开关不会注入；
3. 强行停止酷狗概念版后重新打开，并登录账号；
4. 每个账号每天首次进入 App 前台时，模块依次尝试「每日签到」和「VIP 领取」，日期按北京时间计算；
5. 在酷狗概念版的设置页点击 **KugouAutoSignin**，弹窗中可以查看最近结果、打开 GitHub、点击「手动补签」。

自动执行按账号和日期记录首次尝试，当天请求失败后可用「手动补签」重试。历史日期补领依赖平台接口。

## 接口与运行方式

| 功能 | POST 接口 | 业务参数 |
| --- | --- | --- |
| 每日签到 | `/youth/v1/recharge/receive_vip_listen_song` | `source_id=90139`、`receive_day=当天日期` |
| VIP 领取 | `/youth/v1/listen_song/upgrade_vip_reward` | `kugouid=当前账号`、`ad_type=1` |

模块复用宿主 `com.kugou.common.network.y.d` 的签名逻辑以及 Retrofit/OkHttp 请求链，使用当前登录账号、设备参数与原生请求头；两个接口分别处理异常，第一项失败后仍会尝试第二项。模块只在酷狗概念版主进程执行，请求在后台线程运行，每日记录与结果保存在酷狗概念版自身私有存储中。

## 构建

### 本地

需要 JDK 17+、Android SDK Platform 35（用 `ANDROID_HOME` 或 `local.properties` 指定）：

```powershell
.\gradlew.bat testDebugUnitTest lintRelease packageModule
```

产物在 `dist/KugouAutoSignin-<版本>.apk`。首次构建会自动生成 `.signing/module.jks`，请保留以便覆盖安装。

可选参数（CI 使用）：`-PmoduleVersionName=1.0.1 -PmoduleVersionCode=2025122301 -PmoduleStoreFile=.signing/module.jks -PmoduleStorePassword=... -PmoduleKeyAlias=... -PmoduleKeyPassword=...`

### GitHub Actions（自动签名 + 发布 Release）

工作流：`.github/workflows/build-release.yml`

- 触发：推送 `v*` 标签，或在 Actions 页面手动 `Run workflow`（可填版本号）；
- 流程：JDK 17 + Android SDK → 单元测试 / lint → `packageModule` → 上传 artifact → 创建/更新对应 tag 的 **Release**（标题标注「适配酷狗概念版 5.3.4」）。

**为了让签名稳定（可覆盖安装），请在仓库 Secrets 里配置**：

| Secret | 说明 |
| --- | --- |
| `MODULE_KEYSTORE_BASE64` | `.signing/module.jks` 的 base64（`base64 -w0 module.jks`） |
| `MODULE_KEYSTORE_PASSWORD` | 可选，默认 `kugou-module-build` |
| `MODULE_KEY_ALIAS` | 可选，默认 `kugou-module` |
| `MODULE_KEY_PASSWORD` | 可选，默认 `kugou-module-build` |

未配置 `MODULE_KEYSTORE_BASE64` 时工作流会临时生成新密钥（日志里有警告），这样的包**无法覆盖安装**旧版本，只能卸载后安装。

> Fork 仓库首次使用需在 **Settings → Actions → General** 允许工作流运行，并把 *Workflow permissions* 设为 **Read and write**（否则无法创建 Release）。

## 验证脚本

`scripts/check_apk_contract.py` 用于核对目标 APK 的方法契约与模块打包：

```bash
python scripts/check_apk_contract.py --host 酷狗概念版.apk --module dist/KugouAutoSignin-1.0.1.apk
```

已适配 5.3.4：账号类接受 `hx.a` 或旧的 `com.kugou.common.environment.a`（满足其一即可）。

## 已知注意事项

- 读取 `/data/adb/lspd/config/modules_config.db` 时必须连 `-wal` 一起复制，否则拿到的是旧数据；
- 模块生效需要 LSPosed 里 `启用模块` 与 `作用域勾选` 同时存在；
- 模块包名 `io.github.ysjohnson.kugouautosignin`，项目地址 https://github.com/YSJohnson/KugouAutoSignin 。
