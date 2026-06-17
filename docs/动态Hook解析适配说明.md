# 动态 Hook 解析适配说明

作者：花落  
协议：MIT License

## 目标

当前微信版本间的混淆包名会从 `px0` 迁移到 `hz0`、`u01` 等不同命名空间。为了降低每次升级都手工维护候选表的成本，项目新增运行时动态解析能力，在微信进程内通过结构特征搜索目标类，并把解析结果作为 Hook 候选的最高优先级。

动态解析不是替代静态候选表，而是优先层。解析失败时继续使用 `HookTargets` 中的 8.0.72、8.0.70、8.0.68 候选。

## 模块

### `model.DynamicHookResolver`

入口：`DynamicHookResolver.resolve(MonitorContext)`。

执行时机：`WeChatMonitorHook` 在 `Application.attach(Context)` 回调中设置微信运行时 ClassLoader 后立即执行，早于 `SendMessageHook`、`ActiveSenderHook`、`StorageMessageHook` 安装。

核心流程：

1. 从 `Context.getApplicationInfo()` 读取 `sourceDir` 和 `splitSourceDirs`。
2. 使用 `dalvik.system.DexFile` 枚举类名。
3. 只加载可能命中的短混淆类，避免全量加载。
4. 通过方法签名和返回类型识别目标类。
5. 生成 `DynamicHookTargets` 并写入 `MonitorContext`。

### `model.DynamicHookTargets`

保存动态解析结果，提供候选合并接口：

- `q1Candidates(String[] fallback)`
- `r1Candidates(String[] fallback)`
- `netSceneSendCandidates(String[] fallback)`
- `messageInfoCandidates(String[] fallback)`
- `messageStorageCandidates(String[] fallback)`
- `messageStorageInsertHelperCandidates(String[] fallback)`

合并规则：动态结果非空时放在第一位，静态候选按原顺序追加并去重。

### `core.MonitorContext`

新增动态候选访问 API：

- `setDynamicHookTargets(DynamicHookTargets)`
- `getQ1Candidates()`
- `getR1Candidates()`
- `getNetSceneSendCandidates()`
- `getMessageInfoCandidates()`
- `getMessageStorageCandidates()`
- `getMessageStorageInsertHelperCandidates()`

现有 Hook 不直接访问动态解析器，只通过 `MonitorContext` 获取最终候选。

## 识别规则

### 发送构造类 Q1

候选类名先过滤为 simple name `q1`，再检查：

- `g(String)` 返回自身类型。
- `e(String)` 返回自身类型。
- `h(int)` 返回自身类型。
- `b()` 无参方法存在。
- 类不是 interface 或 abstract。

### 发送工厂 R1

候选类名先过滤为 simple name `r1`，再检查：

- 存在 `static a(String)`。
- 返回类型兼容已识别的 Q1。

### NetSceneSend R0

候选类名先过滤为 simple name `r0`，再检查：

- 存在 `getType()` 且返回 `int`。
- 存在 `doScene(...)`。
- 存在 `onGYNetEnd(...)`。

### 消息入库 helper

候选类名过滤为短混淆名，例如 `w9`、`v9`、`x9`。解析器寻找：

- `static n(messageEntity, com.tencent.mm.modelbase.p0)`。
- `messageEntity` 具备 `getType()`。
- `messageEntity` 具备 `j()`、`S1()` 或 `getContent()`。
- `messageEntity` 具备 `E0()`、`L0()`、`getTalker()` 或 `convertTo()`。

命中后会同时记录 helper 类和消息实体类。

### 消息存储类

在 `com.tencent.mm.storage.*` 短混淆类中查找第一个参数兼容消息实体，且返回 `long`、`int` 或 `void` 的写入相关方法。该结果用于提高 `StorageMessageHook` 的直接存储方法命中率；即使未命中，helper 链路仍可工作。

## 性能边界

- 解析只在首次 `Application.attach` 后执行一次。
- helper 扫描上限为 `16000` 个短混淆类。
- storage 扫描上限为 `4000` 个 `com.tencent.mm.storage.*` 短混淆类。
- 解析结果会输出到 logcat，格式为 `Dynamic resolver result Q1=... R1=... R0=... Msg=... Storage=... Helper=... cost=...ms`。

## 回退规则

动态解析失败不会阻断 Hook 安装：

1. `DynamicHookResolver` 捕获异常并返回空结果。
2. `MonitorContext` 合并候选时自动使用 `HookTargets` 静态表。
3. 各 Hook 继续按原逻辑逐个候选加载。

## 当前覆盖范围

已动态覆盖：

- 文本发送链路：Q1、R1、R0。
- 消息入库 helper。
- 消息实体。
- 部分直接消息存储类。

仍使用静态目标：

- `com.tencent.mm.sdk.event.IEvent`
- `com.tencent.wcdb.database.SQLiteDatabase`
- `com.tencent.mm.ui.LauncherUI`
- 红包/转账 UI
- 联系人存储 `com.tencent.mm.storage.l3`

这些类名相对稳定，暂不做动态扫描。
