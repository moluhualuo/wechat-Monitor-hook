# 白蓝主题 UI 适配说明

作者：花落  
协议：MIT License

## 适配范围

本次适配调整 `SettingsActivity` 的界面主题、显示文案和页面切换方式，不改变 Hook 安装、消息监听、主动发送、日志读写等业务逻辑。

## 视觉改动

- 页面背景从暗色钛灰渐变改为浅蓝到白色渐变。
- 删除顶部“微信聊天监听”标题卡片，让主页内容直接进入首屏。
- `SettingsActivity` 使用 `WeChatMonitorTheme`，系统标题栏改为 `NoActionBar`，状态栏和底部系统导航栏同步为白蓝色浅色主题。
- 内容分区统一为半透明白蓝雾化玻璃卡片、浅蓝描边、轻量蓝色阴影。
- 主操作按钮使用蓝色渐变；次级按钮使用白底蓝边；危险按钮保留红色语义。
- 底部导航新增 `res/color/nav_button_text.xml` 文字状态色，选中态白字，默认态蓝字。
- 输入框、预览框和日志位置框统一为白底浅蓝边框。
- `SettingsActivity.setupSwipeNavigation()` 新增横向滑动切换：左滑进入后一页，右滑返回前一页，同时保留底部按钮导航。

## 资源映射

| 资源 | 职责 |
| --- | --- |
| `drawable/titanium_background.xml` | 白蓝页面背景 |
| `drawable/glass_header_panel.xml` | 保留的蓝色标题面板资源，当前设置页不直接引用 |
| `drawable/glass_card.xml` | 雾化玻璃内容卡片 |
| `drawable/button_primary.xml` | 蓝色主按钮 |
| `drawable/button_secondary.xml` | 白底蓝边按钮 |
| `drawable/button_nav.xml` | 底部导航按钮状态背景 |
| `color/nav_button_text.xml` | 底部导航文字状态色 |
| `drawable/input_background.xml` | 输入框背景 |
| `drawable/glass_code_box.xml` | 消息预览和日志路径背景 |
| `values/styles.xml#WeChatMonitorTheme` | 顶部状态栏、系统导航栏和无标题栏主题 |

## 文案同步

`res/values/strings.xml` 已同步修正为 UTF-8 中文文案，副标题改为“白蓝色模块控制台”，以匹配新的 UI 主题。
