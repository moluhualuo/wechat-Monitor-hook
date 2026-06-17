# UI 布局结构说明

作者：花落  
协议：MIT License

## 模块范围

本文记录 `SettingsActivity` 设置页的白蓝色控制台 UI。页面布局文件为 `app/src/main/res/layout/activity_settings.xml`，样式集中在 `app/src/main/res/values/styles.xml`，视觉资源位于 `app/src/main/res/drawable/` 与 `app/src/main/res/color/`。

## 布局结构

设置页根节点为 `FrameLayout`，使用 `titanium_background.xml` 提供浅蓝到白色的线性背景。内容区使用纵向 `LinearLayout`，中部 `ScrollView` 承载三页内容，保证小屏设备可以完整滚动，并支持左右滑动切换页面。

- 底部页面导航：`nav_home`、`nav_features`、`nav_settings` 三个按钮通过 `SettingsActivity.showPage(...)` 切换页面容器。
- 滑动导航：`SettingsActivity.setupSwipeNavigation()` 监听 `scroll_settings` 的横向手势，左滑进入后一页，右滑返回前一页。
- 系统顶部区域：`WeChatMonitorTheme` 使用 `NoActionBar`，`SettingsActivity.applySystemBarTheme()` 把状态栏和系统导航栏同步为白蓝浅色。
- 主页：展示 `tv_status` 运行状态和 `tv_preview` 最近消息预览。
- 功能页：展示 `et_send_talker`、`et_send_content`、`btn_send` 主动发送入口；新增 `btn_capture_collect`、`btn_capture_reward` 二维码保存按钮，点击后先通过 `QrCacheStore` 后台保存最近缓存，缓存不可用时再触发微信页面 fallback；同时保留 `btn_export`、`btn_clear` 日志操作。
- 设置页：展示 `switch_monitor`、`switch_log`、`tv_location`，集中处理模块配置。

## 主题资源职责

- `titanium_background.xml`：浅蓝白页面背景，保留旧资源名以兼容布局引用。
- `glass_card.xml`：雾化玻璃卡片，使用半透明白蓝渐变、浅蓝描边和低透明蓝色阴影模拟毛玻璃质感。
- `glass_header_panel.xml`：保留的蓝色渐变标题面板资源，当前设置页已删除顶部应用名卡片，不再直接引用。
- `input_background.xml` / `glass_code_box.xml`：半透明白蓝输入框和代码预览框，使用浅蓝边框。
- `button_primary.xml`：蓝色主操作按钮。
- `button_secondary.xml`：白底蓝边次级按钮。
- `button_danger.xml`：红色危险操作按钮，保留危险语义。
- `button_nav.xml`：底部导航按钮背景状态；选中态为蓝色，默认态为白底蓝边。
- `color/nav_button_text.xml`：底部导航按钮文字状态；选中态白字，默认态蓝字。
- `status_pill.xml`：蓝色运行状态标签。

## 兼容性

业务控件 ID 保持不变。UI 从暗色钛灰玻璃风格调整为白蓝色雾化玻璃风格，不改变监听、日志、预览、底部导航和主动发送逻辑；新增滑动导航只改变页面切换入口。
