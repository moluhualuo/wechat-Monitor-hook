# 收款二维码 Hook 适配说明

作者：花落  
协议：MIT License

## 适配目标

本次针对微信 8.0.72 解包结果分析并接入两个收款二维码页面：

- `com.tencent.mm.plugin.collect.ui.WalletCollectQrCodeUI`
- `com.tencent.mm.plugin.collect.reward.ui.QrRewardMainUI`

新增模块：`hooks.CollectQrHook`。

## WalletCollectQrCodeUI

8.0.72 中该类位于：

`wx8072_mcp_decode/smali_classes11/com/tencent/mm/plugin/collect/ui/WalletCollectQrCodeUI.smali`

关键结构：

- `e:Ltv1/a3`：个人收款码数据模型。
- `f:Ltv1/a3`：商户收款码数据模型。
- `g:Ltv1/b3`、`h:Ltv1/b3`：页面视图与定时器状态。
- `d:int`：当前收款码类型，`2` 分支为商户模型，其余优先读取个人模型。

`tv1.a3` 关键字段：

- `a`：普通收款码 URL。
- `i`：固定金额收款码 URL，来自 `Intent` 的 `ftf_pay_url`。
- `k`：固定金额，单位为元。
- `m`：固定金额备注。
- `n`：备注占位文案。
- `o`：备注是否必填。
- `r`：普通码保存/渲染时使用的二维码字符串。
- `s`：固定金额码保存/渲染时使用的二维码字符串。
- `u`：二维码 Bitmap 缓存。

当前 Hook 点：

- `onCreate(Bundle)` / `onResume()`：记录页面打开和当前模型状态。
- `h8(Intent)`：记录设置金额页面返回后的 `ftf_pay_url`、金额、备注和备注规则。
- `E7(int, String, String, int)`：记录实际生成二维码 Bitmap 时传入的二维码字符串。
- `E7(int, String, String, int)` 返回 `Bitmap` 后会自动保存收款二维码 PNG 与同名元信息文本到 `Documents/WeChatMonitor/qrcodes/`。
- `z7(...)`：记录保存二维码到本地时使用的二维码字符串和模型状态。
- `W0(tv1.g2)`：记录页面接收到的 payer message，作为 Java 层收款到账观测点。

## QrRewardMainUI

8.0.72 中该类位于：

`wx8072_mcp_decode/smali_classes11/com/tencent/mm/plugin/collect/reward/ui/QrRewardMainUI.smali`

关键结构：

- `A`：赞赏码照片文案，网络响应中来自 `f35.zv.i`。
- `B`：赞赏码描述文案，网络响应中来自 `f35.zv.n`。
- `C`：引导文本，网络响应中来自 `f35.zv.r`。
- `D`：引导链接，网络响应中来自 `f35.zv.q`。
- `y`：照片 fileId / URL 入口，网络响应中来自 `f35.zv.g`。
- `z`：照片 URL v2，网络响应中来自 `f35.zv.w`。
- `I`：当前用户名，来自 `az0.z1.r()`。
- `E/F`：照片宽度和图标宽度。

当前 Hook 点：

- `onCreate(Bundle)`：记录页面初始化后的本地缓存状态。
- `onActivityResult(...)`：记录设置赞赏码信息返回后的状态。
- `onSceneEnd(...)`：记录 `uv1.d` / `uv1.j` 网络场景返回后的页面字段和响应字段。
- `y7()`：记录设置照片文案提交后的状态。

## 日志输出

日志通过现有 `MonitorContext.logMessage(...)` 写入：

- `收款码`：主收款码页面、二维码 URL、固定金额、备注、保存二维码等。
- `收款到账`：`WalletCollectQrCodeUI.W0(tv1.g2)` 接收到的 payer message。
- `赞赏码`：赞赏码页面状态、照片 URL、描述和网络响应摘要。

所有输出都走 `MonitorContext.shouldEmit(...)` 指纹去重，避免页面 `onResume` 或二维码重绘时短时间刷屏。

## 主动触发保存

新增 `sender.QrCaptureReceiver`，作者：花落，MIT License。该 Receiver 只在微信主进程 `com.tencent.mm` 注册，接收广播后在微信进程内启动 `WalletCollectQrCodeUI` 或 `QrRewardMainUI`，避免外部直接启动未导出 Activity 的限制。

主用户触发：

```powershell
adb shell am broadcast -p com.tencent.mm -a com.wechat.monitor.ACTION_QR_CAPTURE --es target collect
```

应用分身用户触发（MIUI/XSpace 常见 userId 为 `999`）：

```powershell
adb shell am broadcast --user 999 -p com.tencent.mm -a com.wechat.monitor.ACTION_QR_CAPTURE --es target collect
adb shell am broadcast --user 999 -p com.tencent.mm -a com.wechat.monitor.ACTION_QR_CAPTURE --es target reward
```

保存产物：

- PNG：`/storage/emulated/<user>/Documents/WeChatMonitor/qrcodes/collect_<timestamp>_type<collectType>.png`
- 元信息：`/storage/emulated/<user>/Documents/WeChatMonitor/qrcodes/collect_<timestamp>_type<collectType>.txt`

收款码元信息包含 `collectType`、`renderType`、`qr=wxp://...`、生成时间和 PNG 路径。重复二维码在 3 秒内会跳过保存，避免页面重绘造成重复文件。赞赏码通过 `QrRewardMainUI -> CdnImageView.b(...)` 链路保存 ImageView drawable 的真实图片，不使用页面截图。每次真实保存成功后会同步更新 `Documents/WeChatMonitor/qrcache/collect_latest.*` 或 `reward_latest.*`，模块 UI 按钮可先从缓存后台保存，缓存不可用时再回退页面触发。

## 后续验证

建议实机验证步骤：

1. 安装新构建 APK 并在 LSPosed 中启用模块。
2. 打开微信个人收款码页面，观察 `收款码` 日志。
3. 设置固定金额和备注，观察 `h8` 返回的 `ftf_pay_url`、`ftf_fixed_fee`、`ftf_fixed_desc`。
4. 保存二维码到本地，观察 `z7/E7` 输出的二维码字符串。
5. 打开赞赏码页面，观察 `赞赏码` 日志中的 `photoWord`、`desc`、`photoUrl`、`photoUrlV2`。
6. 完成一次面对面收款，观察是否出现 `收款到账` / `W0` 日志。
