# WeChatMonitor 模块与 API 文档

## 目标

WeChatMonitor 是面向微信进程 `com.tencent.mm` 的 libxposed API 101 模块，负责在微信运行时安装消息、支付、事件总线与界面相关 Hook，并把命中信息输出到 logcat 与本地 UTF-8 日志文件。当前代码以微信 8.0.72 的混淆类名为优先候选，同时保留 8.0.70 与 8.0.68 旧类名回退。

## libxposed API 101 接入

- 依赖：`io.github.libxposed:api:101.0.1`，使用 `compileOnly` 引入。
- 最低系统：libxposed API 当前声明 minSdk 26，项目 `minSdkVersion` 同步为 26。
- 入口文件：`app/src/main/resources/META-INF/xposed/java_init.list`。
- 模块属性：`app/src/main/resources/META-INF/xposed/module.prop`。
- 静态作用域：`app/src/main/resources/META-INF/xposed/scope.list`，当前只声明 `com.tencent.mm`。
- 入口类：`com.wechat.monitor.WeChatMonitorHook` 继承 `io.github.libxposed.api.XposedModule`。

## 入口生命周期

### `WeChatMonitorHook.onModuleLoaded(ModuleLoadedParam)`

模块进入目标进程时调用一次，创建 `MonitorContext`，记录进程名、框架名称、框架 API 版本与构建标识。

### `WeChatMonitorHook.onPackageLoaded(PackageLoadedParam)`

当加载包名为 `com.tencent.mm` 时执行，记录 `param.getDefaultClassLoader()`，随后 Hook `Application.attach(Context)`。真正的业务 Hook 不在这里直接安装，而是延迟到 `Application.attach` 回调之后安装，以拿到微信运行时 Context 和 Tinker/运行期 ClassLoader。

### `WeChatMonitorHook.onPackageReady(PackageReadyParam)`

当 AppComponentFactory 准备完成后执行。当前只记录 `param.getClassLoader()`，并明确继续等待 `Application.attach`，不在 `onPackageReady` 安装业务 Hook。

### `WeChatMonitorHook.hookApplicationAttach()`

Hook `android.app.Application.attach(Context)`。原方法执行后：

1. 使用 `Context` 初始化 `MonitorContext` 中的配置、日志、预览数据库和支付解析辅助对象。
2. 从 `Context.getClassLoader()` 取得微信运行时 ClassLoader。
3. 首次命中时调用 `installHooks(MonitorContext)` 安装全部业务 Hook。
4. 通过 `hooksInstalled` 防止重复安装。

## 核心模块

### `core.MonitorContext`

集中保存 Hook 运行态：进程名、微信 ClassLoader、Android Context、配置、日志器、支付解析器、去重指纹和事件总线限流计数。

主要 API：

- `initialize(Context)`：在 `Application.attach(Context)` 命中后初始化配置、文件日志与支付解析器。
- `setClassLoader(ClassLoader)` / `getClassLoader()`：维护微信进程 ClassLoader。
- `isMonitorEnabled()`：读取监听开关。
- `isFileLogEnabled()`：读取文件日志开关。
- `isWcdbTraceEnabled()`：读取 WCDB SQLite 跟踪开关（默认关闭，仅排查发送是否落库时启用）。
- `shouldEmit(String)`：按 1500ms 窗口去重重复消息。
- `canTraceEventBus()`：限制事件总线最多记录 220 次。
- `logMessage(String, String)`：写入 Xposed/logcat 和文件日志。
- `readStringField(Object, String)`：读取混淆类 String 字段。
- `extractMethodValue(Object, String)`：调用混淆类 getter 并转为字符串。
- `trimValue(String)`：清理换行并限制字段长度。
- `classifyMessage(String)`：按内容特征分类红包、转账、支付或普通消息。

### `core.HookInstaller`

所有 Hook 子模块的统一安装接口。

主要 API：

- `install(XposedInterface, MonitorContext)`：安装当前模块 Hook。
- `intercept(XposedInterface, Method, XposedInterface.Hooker)`：统一设置 `setAccessible(true)`，然后调用 `xposed.hook(method).intercept(hooker)` 注册拦截器。

### `model.HookTargets`

维护微信混淆类名与目标类名常量。8.0.72 优先候选包括 `u01.q1`、`u01.r1`、`u01.r0`、`com.tencent.mm.storage.f9`、`com.tencent.mm.storage.h9`、`az0.w9`；8.0.70 回退候选包括 `hz0.q1`、`hz0.r1`、`hz0.r0`、`com.tencent.mm.storage.y8`、`ox0.v9`；8.0.68 回退候选包括 `px0.q1`、`px0.r1`、`px0.r0`、`com.tencent.mm.storage.f8`、`com.tencent.mm.storage.h8`、`xv0.t9`、`xv0.wc`。稳定类名还包括 `IEvent`、红包 UI 与转账 UI、主界面 `com.tencent.mm.ui.LauncherUI`、`com.tencent.wcdb.database.SQLiteDatabase` 及消息表名常量 `MESSAGE_TABLE = "message"`。

### `model.DynamicHookResolver`

运行时动态适配解析器。`WeChatMonitorHook` 在 `Application.attach(Context)` 后、安装业务 Hook 前调用 `DynamicHookResolver.resolve(MonitorContext)`：

- 通过微信 `ApplicationInfo.sourceDir` 与 `splitSourceDirs` 创建 `DexFile` 并枚举类名。
- 仅加载结构上可能匹配的短混淆类，避免全量加载 20 万级类导致卡顿。
- 动态识别发送链路 `Q1/R1/R0`：`Q1` 需要具备 `g(String)`、`e(String)`、`h(int)`、`b()`；`R1` 需要 `static a(String): Q1`；`R0` 需要 `getType()`、`doScene(...)`、`onGYNetEnd(...)`。
- 动态识别消息入库链路：扫描短混淆 helper，寻找 `static n(messageEntity, com.tencent.mm.modelbase.p0)`，其中消息实体需具备 `getType()`、`j()` / `S1()` / `getContent()` 以及 talker 或 `convertTo()` 特征。
- 解析结果写入 `MonitorContext.setDynamicHookTargets(...)`，各 Hook 通过 `getQ1Candidates()`、`getMessageInfoCandidates()` 等接口取得“动态结果 + 静态候选表”的合并候选。
- 若动态解析失败，`DynamicHookTargets.EMPTY` 会让系统自然回退到 `HookTargets` 静态候选表。

## Hook 模块

### `hooks.ApplicationContextHook`

旧版辅助安装器，职责是 Hook `android.app.Application.attach(Context)` 并初始化 `MonitorContext`。当前 `WeChatMonitorHook` 已经内联实现 `Application.attach` 延迟安装流程，因此 `installHooks(...)` 列表没有注册 `ApplicationContextHook`，该类属于保留代码。

### `hooks.SendMessageHook`

负责发送链路 Hook，对应 `frida/send/frida_friend_send_chain.js` 中 Java 层链路的全部观察点。

- Q1 候选：优先 `u01.q1`，回退 `hz0.q1`、`px0.q1`。Hook `b()`、`a()` 与 8.0.70/8.0.72 常见的 `c(callback)` 执行路径，读取 `b` 字段作为 talker、`d` 字段作为 content，记录发送请求。
- Q1 setter：Hook `g(String)`、`e(String)`、`h(int)`，分别记录 talker、content、type 构造状态。
- R1 候选：优先 `u01.r1.a(String)`，回退 `hz0.r1.a(String)`、`px0.r1.a(String)`，原方法执行后记录发送 talker。
- NetSceneSend 候选：优先 `u01.r0`，回退 `hz0.r0`、`px0.r0`。Hook 构造方法、`getType()`、`doScene(...)`、`onGYNetEnd(...)`，记录 scene type（预期 `0x20a / 522`）、网络提交与回调。
- `fo1.g.j(q1)`：仅旧版本存在该发送分发入口时记录 q1 状态；8.0.70 中 `fo1.g` 已无该签名，缺失时跳过。

### `hooks.ActiveSenderHook`

`sender.ActiveSender` 的预热器。

- 在 `WeChatMonitorHook.installHooks(...)` 中紧随 `SendMessageHook` 之后执行。
- 调用 `ActiveSender.warmUp(MonitorContext)`，按候选加载并缓存 `u01.r1/u01.q1`、`hz0.r1/hz0.q1` 或 `px0.r1/px0.q1` 的 `a(String)`、`g(String)`、`e(String)`、`h(int)`、`b()` 反射引用。
- 所有微信进程都会尝试预热反射缓存。
- 只有主进程 `com.tencent.mm` 会注册 `SendCommandReceiver` 和启动 `CommandPoller`。`:push`、`:appbrand` 等子进程会跳过命令接收和文件轮询，避免在上下文不完整的进程里触发发送。
- 成功后日志输出 `ActiveSender 就绪 (R1=... Q1=... Q1.g=... Q1.e=... Q1.h=... Q1.b=...)`。
- 失败时不阻断后续 Hook 安装，`sendText` 调用时会再次尝试懒加载。

### `hooks.WcdbMessageHook`

对应 `frida_friend_send_chain.js` 末段对 `com.tencent.wcdb.database.SQLiteDatabase` 的跟踪。

- 仅在 `MonitorContext.isWcdbTraceEnabled()` 为 `true` 时启用（默认关闭）。
- Hook `insert / insertWithOnConflict / replace / update` 的全部 overload。
- 只在第一个参数 `String table` 等于 `message` 时记录，避免性能爆炸。
- `update` 的 `ContentValues` 在参数索引 1，其他三种在索引 2。
- 日志类型 `WCDB写入`，包含 `ContentValues.toString()` 和返回值。

### `hooks.SendTriggerHook`

主动发送的命令文件触发器，Hook `Activity.onResume` 并按类名 `com.tencent.mm.ui.LauncherUI` 过滤。

- 只在微信主进程 `com.tencent.mm` 安装。
- 每次微信主界面恢复（启动或从后台切回）触发一次。
- 回调内调用 `SendCommandFile.pollAndSend(MonitorContext)`，由 `SendCommandFile` 内部 200ms 防抖，并通过处理后重命名 `send.json` 防止同一命令重复发送。
- 不依赖 `LauncherUI` 自身是否 override `onResume`，通过过滤父类方法的 `this` 类名实现。

### `hooks.StorageMessageHook`

负责消息入库、分发与消息对象字段探针。

- 8.0.72：`az0.w9.n(f9, p0)`，其中 `com.tencent.mm.storage.f9` 是实际消息实体；同时尝试 `com.tencent.mm.storage.h9.na(f9)` / `ta(f9, boolean)` 存储方法。
- 8.0.70：`ox0.v9.n(y8, p0)`，其中 `com.tencent.mm.storage.y8` 是实际消息实体，插入后解析消息对象并记录。
- 8.0.68 回退：`com.tencent.mm.storage.h8.U8(f8)` / `W8(f8, boolean)`，插入成功后解析消息对象并记录。
- 8.0.68 回退：`xv0.t9.n(f8, p0)`，记录消息入库链路。
- `xv0.wc.j(p0)`：记录消息分发链路。
- 当前会优先从消息对象的 `field_talker`、`field_content`、`getType()`、`getMsgId()` 读取基础字段。8.0.72 的 `f9` 和 8.0.70 的 `y8` 继承链中字段位于父类，反射字段读取会向上遍历；方法回退包含 `E0()`、`L0()`、`j()`、`S1()`、`W0()`、`v0()`、`T1()`。昵称优先从 `field_displayName`、`field_nickname`、`field_remark`、`field_conRemark`、`field_digestUser` 及同名 getter 候选中提取，未命中时回退到 `MonitorContext` 中缓存的 `talker -> displayName` 映射。

支付消息逻辑：当前 `StorageMessageHook` 会读取消息对象的 `field_content`、`type`、`msgId` 和 talker 信息，然后通过 `MonitorContext.classifyMessage(...)` 按内容特征分类。内容包含 `paymsg` 或“支付”时会归类为“支付消息”并写入日志/预览。

注意：`PayMessageMonitor.parsePaymentXml(...)` 已实现 XML 字段解析能力，但当前主 Hook 链路尚未调用它，因此 APK 现阶段只能做支付消息粗分类，还不会输出结构化 `PayMsgType`、`WalletType` 和 paymsg 字段摘要。

### `hooks.ContactNicknameHook`

负责联系人昵称解析。

- `com.tencent.mm.storage.l3.n(String, boolean)`：查询联系人对象。
- 返回的 `com.tencent.mm.storage.a3` / `com.tencent.mm.contact.r` 上优先读取 `h2()` 作为展示名。
- 若 `h2()` 为空，再回退 `O0()`、`u0()` 与字段候选。
- 命中后把 `talker -> displayName` 写入 `MonitorContext`，供消息预览和聊天页回退使用。

### `hooks.EventBusHook`

Hook `com.tencent.mm.sdk.event.IEvent.e()`，对 `com.tencent.mm.autogen.events.*` 下包含 `chatmsg`、`sendmsg`、`message`、`notify` 的事件记录命中，并使用 `MonitorContext.canTraceEventBus()` 限流。

### `hooks.UiEventHook`

负责界面行为 Hook。

- `Activity.onResume()`：记录微信 Activity 页面恢复。
- `LuckyMoneyNewReceiveUI.onCreate(Bundle)`：记录打开红包领取页。
- `FMessageTransferUI.onCreate(Bundle)`：记录打开转账页面。

### `hooks.LauncherMenuHook`

微信主界面自定义菜单 Hook 模块，作者：花落，MIT License。
- 目标类：`com.tencent.mm.ui.LauncherUI`
- Hook `onCreateOptionsMenu(Menu)`：在微信主界面右上角"+"菜单中添加"监控中心"选项（Menu ID: `0x7f099999`）。
- Hook `onOptionsItemSelected(MenuItem)`：拦截自定义菜单点击，打开 `MonitorCenterActivity`。
- 打开逻辑：通过 `Intent.setClassName("com.wechat.monitor", "com.wechat.monitor.MonitorCenterActivity")` 启动监控中心界面。
- 日志类型：安装时输出"LauncherMenuHook installed"，失败时输出失败原因。

### `hooks.AppBrandOpenHook`

小程序打开/恢复 Hook 模块，作者：花落，MIT License。
- 目标父类：`com.tencent.mm.plugin.appbrand.ui.AppBrandUI`，覆盖微信 8.0.68 中 `AppBrandUI00`、`AppBrandUI01`、`AppBrandUI02`、`AppBrandUI03`、`AppBrandUI04` 五个小程序容器槽位。
- 当前逆向实测首先看到 `AppBrandUI00`，安装成功日志会输出 `availableSlots=...` 标明运行时可加载的槽位；父类 Hook 用于保证 `AppBrandUI00` 命中，同时兼容微信复用 `AppBrandUI01-04` 的场景。
- Hook `onCreate(Bundle)`：页面首次创建后记录“小程序 打开”。
- Hook `onNewIntent(Intent)`：复用已有容器重新进入小程序时记录“小程序 重新打开”。
- Hook `onResume()`：容器恢复到前台时记录“小程序 恢复”，并通过 `MonitorContext.shouldEmit(...)` 做 1500ms 指纹去重。
- Intent 字段提取：`key_app_id`、`key_username`、`key_path` / `key_appbrand_path` / `key_launch_path`、`key_scene`、`key_version_type`、`key_remote_debug`。
- 初始化配置提取：通过 `AppBrandUI.y7()` 读取 `AppBrandInitConfigWC`，再反射输出 `appId(d)`、`brandName(e)`、`debugType(g)`、`orientation(h)`、`enterPath(i)`、`username(x)`、`shareName(B)`、`shareKey(C)`、`appVersion(L)`、`extInfo(F)`、`wsEndpoint(H)`、`b2/c2/x2/y2`，并附带 `toString()` 摘要。
- Intent extras 摘要：遍历 `Intent.getExtras().keySet()`，最多输出 24 个键值，单项通过 `MonitorContext.trimValue(...)` 限长。
- UI 快照：`onCreate`、`onNewIntent`、`onResume` 后延迟 300ms 读取 `Activity.getTitle()`、decor view 类名与尺寸，并通过 `MonitorContext.snapshotTextViews(...)` 输出最多 20 个 TextView 文本。
- 日志类型：`小程序` 与 `小程序UI`。输出示例：`打开 activity=com.tencent.mm.plugin.appbrand.ui.AppBrandUI00 appId=... username=... path=... scene=... config={brandName=... | enterPath=... | appVersion=...} intentExtras={...}`；UI 示例：`恢复UI activity=com.tencent.mm.plugin.appbrand.ui.AppBrandUI00 title=... decor=... textViews=[TextView#...=...]`。

### `hooks.CollectQrHook`

收款二维码与赞赏码页面 Hook 模块，作者：花落，MIT License。

- `WalletCollectQrCodeUI.onCreate(Bundle)` / `onResume()`：记录主收款码页面打开和当前 `tv1.a3` 数据模型状态。
- `WalletCollectQrCodeUI.h8(Intent)`：记录设置固定金额返回的 `ftf_pay_url`、`ftf_fixed_fee`、`ftf_fixed_desc`、备注必填和占位文案。
- `WalletCollectQrCodeUI.E7(int, String, String, int)`：记录生成二维码 Bitmap 时实际传入的二维码字符串，并把返回的 `Bitmap` 保存为 PNG。
- `WalletCollectQrCodeUI.z7(...)`：记录保存二维码到本地时使用的二维码字符串，以及普通码/固定金额码缓存字段 `a/i/r/s`。
- `WalletCollectQrCodeUI.W0(tv1.g2)`：记录页面接收到的 payer message，日志类型为 `收款到账`。
- `QrRewardMainUI.onCreate(Bundle)` / `onActivityResult(...)` / `onSceneEnd(...)` / `y7()`：记录赞赏码页面的 `A/B/C/D/y/z/I/E/F/H/x` 字段和 `uv1.d` / `uv1.j` 网络响应摘要。
- `CdnImageView.b(String, int, int, int)`：当调用栈来自 `QrRewardMainUI` 时，等待图片加载后读取 `ImageView.getDrawable()`，保存赞赏码真实图片 PNG，不使用页面截图。
- 保存成功时会通过 `qr.QrCacheStore` 同步更新 `/storage/emulated/<user>/Documents/WeChatMonitor/qrcache/collect_latest.*` 或 `reward_latest.*`，供模块 UI 后台保存按钮优先复用。

输出日志类型：`收款码`、`收款到账`、`赞赏码`。详细字段映射见 [收款二维码Hook适配说明.md](收款二维码Hook适配说明.md)。

### `qr.QrCacheStore`

二维码缓存保存模块，作者：花落，MIT License。

- `updateCollectCache(Bitmap, qr, collectType, renderType)`：由微信 Hook 进程调用，保存最近一次收款码 PNG 和 UTF-8 元信息。
- `updateRewardCache(Bitmap, url, requestedWidth, requestedHeight)`：由微信 Hook 进程调用，保存最近一次赞赏码 PNG 和 URL 元信息。
- `saveCachedCollect()`：模块设置页后台复制最近一次收款码缓存到 `qrcodes/collect_cached_<timestamp>_type*.png`，不打开微信页面。
- `saveCachedReward()`：模块设置页优先按缓存 `photoUrlV2` 后台下载赞赏码图片；下载失败时复制最近一次 `reward_latest.png` 缓存。
- 缓存目录：`/storage/emulated/<user>/Documents/WeChatMonitor/qrcache/`。

### `sender.QrCaptureReceiver`

收款二维码主动触发入口，作者：花落，MIT License。

- action：`com.wechat.monitor.ACTION_QR_CAPTURE`
- 参数：`target=collect` 或 `target=reward`
- 注册位置：微信主进程 `com.tencent.mm`，由 `ActiveSenderHook` 在 `Application.attach(Context)` 后注册。
- 行为：`target=collect` 时启动 `com.tencent.mm.plugin.collect.ui.WalletCollectQrCodeUI`，页面生成二维码时由 `CollectQrHook.E7(...)` 自动保存 PNG 和元信息文本；`target=reward` 时启动 `com.tencent.mm.plugin.collect.reward.ui.QrRewardMainUI`，由 `CdnImageView` Hook 保存赞赏码 ImageView 的真实图片。
- UI 入口：`SettingsActivity` 功能页的“保存收款码”和“保存赞赏码”按钮会先调用 `QrCacheStore` 尝试后台缓存保存；缓存缺失或保存失败时，再发送该广播到微信进程作为页面触发 fallback。在应用分身中打开模块设置页时，广播会跟随当前用户触发分身微信。
- 应用分身触发示例：`adb shell am broadcast --user 999 -p com.tencent.mm -a com.wechat.monitor.ACTION_QR_CAPTURE --es target collect`；赞赏码使用 `--es target reward`。
- 保存目录：`/storage/emulated/<user>/Documents/WeChatMonitor/qrcodes/`。

## 主动发送模块

对应 `frida/send/frida_active_send_rpc.js`。把 Frida 中通过 `rpc.exports.sendtext(...)` 的主动文本发送能力以 Java 反射 + 主线程异步执行的方式集成进 LSPosed 模块；外部触发优先使用微信主进程内动态注册的 BroadcastReceiver，文件轮询与 LauncherUI.onResume 作为兜底通道，不引入 Socket / HTTP 服务。

### `sender.ActiveSender`

线程安全的静态工具类。

主要 API：

- `warmUp(MonitorContext)`：优先加载并缓存 `u01.r1.a(String)`、`u01.q1.g(String)`、`u01.q1.e(String)`、`u01.q1.h(int)`、`u01.q1.b()`；失败时回退 `hz0.r1/hz0.q1` 与 `px0.r1/px0.q1`。幂等，重复调用直接返回 true。
- `isReady()`：判断反射缓存是否就绪。
- `sendText(MonitorContext, String talker, String content, int type)`：主动发送一条文本消息。

调用流程：

1. 参数校验：`talker`、`content` 非空；`type` 必须等于 `1`（与 Frida 脚本一致的安全护栏）。
2. 若反射缓存未就绪，则尝试 `warmUp`，失败时返回 `SendResult.fail`。
3. `warmUp` 按候选解析 `u01.r1/u01.q1`、`hz0.r1/hz0.q1`、`px0.r1/px0.q1`；若 R1 工厂不可用但 Q1 有无参构造，则使用 Q1 直接构造兜底。
4. 通过 `MonitorContext.logMessage("主动发送", ...)` 记录入队。
5. `Handler(Looper.getMainLooper()).post(...)` 切到 WeChat 主线程异步执行：
   - `R1.a(talker)` 或 `Q1.<init>()` 得到 q1 实例
   - `Q1.g(talker)` 写入 talker
   - `Q1.e(content)` 写入内容
   - `Q1.h(type)` 写入类型
   - `Q1.b()` 触发实际发送
6. 每一步都通过 `logMessage("主动发送", ...)` 输出阶段日志。
7. 反射调用会重新触发 `SendMessageHook` 的拦截器，按 1500ms 指纹去重后输出 chain 日志，主动发送的实际链路因此被双重记录。

### `sender.SendResult`

简单值对象。

- `isOk() / getMessage() / getError()`
- 静态工厂：`SendResult.ok(message) / SendResult.fail(message) / SendResult.fail(message, throwable)`

### `sender.SendCommandFile`

文件触发器,被 `CommandPoller` 和 `SendTriggerHook` 共同调用。

- 命令文件路径：`/sdcard/WeChatMonitor/send.json`（UTF-8,可由 SettingsActivity 或 adb push 写入）。
- 格式：`{"talker":"wxid_xxx", "content":"hello", "type":1}`。
- `pollAndSend(MonitorContext)`：200ms 防抖 → 读文件 → JSONObject 解析 → `ActiveSender.sendText` → 重命名为 `send.json.done.<ts>` 或 `.failed.<ts>`。
- 真正去重靠 rename 机制(文件处理完就消失),防抖只是避免高频触发器重复 IO。

### `sender.CommandPoller`

Hook 进程内的命令轮询线程。

- `start(MonitorContext)`：启动 HandlerThread "WeChatMonitor-CommandPoller",每 1000ms 调用一次 `SendCommandFile.pollAndSend`。
- `stop()`：停止线程并清理回调(目前没有调用方,模块生命周期内常驻)。
- 由 `hooks.ActiveSenderHook.install(...)` 在 ActiveSender 预热成功后启动。
- 与 `SendTriggerHook` 并存:Poller 提供"任意时刻立即发送"体验,onResume Hook 作为兜底。

### 与 Frida 脚本的对应关系

| Frida 行为 | LSPosed 等价 |
|---|---|
| `Java.use('px0.r1')` + 拦截 | `XposedInterface.hook(Method).intercept(...)` |
| `Java.use('px0.r1').a(talker)` | `R1.a(talker)`，8.0.72 优先 `u01.r1`，8.0.70 回退 `hz0.r1` |
| `q1.g(talker)` | `q1G.invoke(q1, talker)` |
| `send({type, line})` 推日志 | `MonitorContext.logMessage(type, content)` |
| `rpc.exports.sendtext(...)` | `ActiveSender.sendText(...)` |
| `rpc.exports.ping()` | `ActiveSender.isReady()` |

详细使用说明见 [主动发送集成说明.md](主动发送集成说明.md)。

## 数据与辅助模块

### `ConfigManager`

基于 `SharedPreferences` 管理监听开关、文件日志开关、日志保存目录与 WCDB 跟踪开关。默认优先使用 `/sdcard/Documents/WeChatMonitor/logs`，并兼容历史配置目录迁移。

- `isMonitorEnabled() / setMonitorEnabled(boolean)`：消息监听总开关，默认开。
- `isLogEnabled() / setLogEnabled(boolean)`：文件日志开关，默认开。
- `isWcdbTraceEnabled() / setWcdbTraceEnabled(boolean)`：WCDB SQLite message 表写入跟踪开关，默认关。SharedPreferences key 为 `wcdb_trace_enabled`。
- `getSaveLocation() / setSaveLocation(String)`：日志保存目录。

### `MessageLogger`

按日期创建 `wechat_monitor_yyyyMMdd.txt`，使用 UTF-8 无 BOM 追加写入日志。支持列出日志、清空日志、导出占位接口与恢复日志目录。

### `PayMessageMonitor`

支付 XML 解析辅助类。通过微信 XML 工具 `com.tencent.mm.sdk.platformtools.aa.d(String, String, String)` 解析 `<sysmsg type="paymsg">`，提取 paymsg 相关字段并提供支付类型描述。

当前接入状态：

- 已在 `MonitorContext.initialize(Context)` 中初始化。
- 已提供 `parsePaymentXml(String, ClassLoader)`。
- 已提供 `getPayMsgTypeDesc(String)`，覆盖 `16`、`17`、`37`。
- 尚未被 `StorageMessageHook` 或其他主 Hook 链路实际调用。

因此该类目前属于“已实现、待接入”的支付解析模块。

### `SettingsActivity`

模块配置界面，当前使用白蓝色雾化玻璃控制台布局，包含以下区块：

- **底部页面导航**：`nav_home`、`nav_features`、`nav_settings` 三个按钮通过 `showPage(...)` 切换 `page_home`、`page_features`、`page_settings`。
- **滑动页面导航**：`setupSwipeNavigation()` 监听 `scroll_settings` 横向手势，左滑进入后一页，右滑返回前一页，纵向滚动不受影响。
- **主页**：运行状态 `tv_status` 和最近消息预览 `tv_preview`。
- **功能页**：talker 输入框（默认 `filehelper`）、content 多行输入框、`立即发送` 按钮。点击后发送 `com.wechat.monitor.ACTION_SEND_TEXT` 广播到微信进程，由主动发送 Hook 执行；“二维码保存”卡片中的 `保存收款码` / `保存赞赏码` 按钮会先从 `QrCacheStore` 后台保存最近缓存，缓存不可用时发送 `com.wechat.monitor.ACTION_QR_CAPTURE` 广播触发微信页面 fallback；同时包含导出日志和清空日志操作。
- **设置页**：监听开关、消息日志开关和当前写入目录。

UI 资源：`activity_settings.xml` 负责三页导航和页面容器结构，`styles.xml` 提供 `WeChatMonitorTheme`、`ModuleTitle`、`ModuleDescription`、`GlassSection`、`TitaniumNavButton`、`GlassSwitch`、`GlassInput`、`TitaniumPrimaryButton` 等样式；`WeChatMonitorTheme` 关闭系统标题栏并把状态栏/系统导航栏同步为白蓝浅色主题；`drawable/titanium_background.xml` 负责浅蓝白页面背景，`glass_card.xml`、`input_background.xml`、`glass_code_box.xml` 负责半透明白蓝雾化玻璃内容区，`button_nav.xml`、`button_primary.xml`、`button_secondary.xml`、`button_danger.xml` 与 `color/nav_button_text.xml` 负责白蓝按钮和导航状态。顶部应用名标题卡片已从布局删除，`glass_header_panel.xml` 作为保留资源不再直接引用。

## 构建与验证

```powershell
# Windows 本地离线构建，不触发 wrapper 下载
$env:GRADLE_USER_HOME='F:\nx\wx Android\WeChatMonitor\.gradle-user-home'
$env:ANDROID_USER_HOME='F:\nx\wx Android\WeChatMonitor\.android-user-home'
& 'D:\ck\gardle\gradle-8.7\bin\gradle.bat' assembleDebug --offline
```

说明：当前本机环境使用本地 Gradle 发行目录 `D:\ck\gardle\gradle-8.7`。如果直接执行 `gradlew.bat`，Wrapper 会把 `file:///D:/ck/gardle/gradle-8.7` 当作发行包 zip 解压，可能出现 `zip END header not found`。因此本项目在该环境下优先使用上面的本地 Gradle 命令。

验证点：

1. APK 内存在 `META-INF/xposed/java_init.list`、`META-INF/xposed/module.prop`、`META-INF/xposed/scope.list`。
2. 模块管理器识别 API 101 入口类 `com.wechat.monitor.WeChatMonitorHook`。
3. 微信进程 logcat 出现 `onModuleLoaded`、`onPackageLoaded`、`Application.attach classLoader=...`、`Hook installation complete`。
4. 发送/接收普通消息、红包/转账/支付消息后，配置目录或默认 `/sdcard/Documents/WeChatMonitor/logs` 生成 UTF-8 无 BOM 日志。
5. 微信 8.0.72 发送日志应出现 `u01.r1` / `u01.q1` / `u01.r0`；微信 8.0.70 回退日志应出现 `hz0.r1` / `hz0.q1` / `hz0.r0`；微信 8.0.68 回退日志应出现 `px0.r1` / `px0.q1` / `px0.r0`。
