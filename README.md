# 微信聊天消息监听模块

> **目标微信版本：8.0.70 优先，8.0.68 回退**（其他版本未做兼容验证，类名/字段名混淆产物可能不一致）

基于 LSPosed/Xposed 框架开发的微信聊天消息监听模块，支持监听普通消息、支付消息、红包消息等多种类型。

## 功能特性

- ✅ 实时监听微信聊天消息
- ✅ 支持多种消息类型识别
- ✅ 支付消息监听（钱包更新、C2C转账）
- ✅ 红包消息监听（收发红包、红包详情）
- ✅ 本地日志记录
- ✅ 日志导出功能
- ✅ 主动发送文本消息（广播触发，文件轮询兜底）
- ✅ 可配置的监听选项

## 环境要求

- Android 8.0+ (API 26+)
- 已安装支持 libxposed API 101 的 LSPosed/Xposed 框架
- 已 Root 的设备
- **微信版本：8.0.70 / 8.0.68**（当前 Hook 候选优先适配 8.0.70，并保留 8.0.68 回退）

## 安装步骤

### 1. 编译项目

```powershell
# 克隆项目后进入工程
cd WeChatMonitor

# 本地离线构建，不触发 wrapper 下载
$env:GRADLE_USER_HOME='F:\nx\wx Android\WeChatMonitor\.gradle-user-home'
$env:ANDROID_USER_HOME='F:\nx\wx Android\WeChatMonitor\.android-user-home'
& 'D:\ck\gardle\gradle-8.7\bin\gradle.bat' assembleDebug --offline

# APK 位置
# app/build/outputs/apk/debug/app-debug.apk
```

当前本机环境优先使用本地 Gradle 发行目录 `D:\ck\gardle\gradle-8.7`。如果直接执行 `gradlew.bat`，Wrapper 可能会把本地 Gradle 目录当作 zip 解压并失败。

### 2. 安装模块

1. 将编译好的 APK 安装到手机
2. 在 LSPosed/Xposed 管理器中激活模块
3. 在模块作用域中勾选微信
4. 重启微信应用

### 3. 配置模块

1. 打开模块应用
2. 启用监听开关
3. 启用日志记录
4. 查看日志保存位置

## 核心实现

### 1. libxposed API 101 入口

入口类 `com.wechat.monitor.WeChatMonitorHook` 继承 `io.github.libxposed.api.XposedModule`。模块只处理 `com.tencent.mm`，并在 `Application.attach(Context)` 之后取得微信运行时 ClassLoader，再安装所有业务 Hook。

### 2. 消息接收与入库监听

`hooks.StorageMessageHook` 覆盖 8.0.70 的 `com.tencent.mm.storage.y8` / `ox0.v9.n(...)`，并保留 8.0.68 的 `com.tencent.mm.storage.f8`、`com.tencent.mm.storage.h8.U8/W8`、`xv0.t9.n(...)`、`xv0.wc.j(...)` 回退。命中后读取 `field_talker`、`field_content`、`getType()`、`getMsgId()`，写入 logcat、UTF-8 日志和预览数据库。

### 3. 发送链路与主动发送

`hooks.SendMessageHook` 监听 `hz0/px0` 发送构造对象、工厂、NetScene 和回调链路。`sender.ActiveSender` 通过反射执行 `R1.a(talker) -> Q1.g/e/h/b` 主动发送文本；外部触发优先走 `SendCommandReceiver` 动态广播，`CommandPoller` 和 `SendTriggerHook` 作为文件兜底。

## 项目结构

```
WeChatMonitor/
├── app/
│   ├── src/main/
│   │   ├── java/com/wechat/monitor/
│   │   │   ├── WeChatMonitorHook.java      # Xposed Hook 主类
│   │   │   ├── core/                       # Hook 安装接口与运行态
│   │   │   ├── hooks/                      # 接收、发送、UI、事件 Hook
│   │   │   ├── model/                      # 微信混淆类名候选
│   │   │   ├── sender/                     # 主动发送与命令通道
│   │   │   ├── ConfigManager.java          # 配置管理
│   │   │   ├── MessageLogger.java          # 消息日志记录器
│   │   │   ├── MessageDatabase.java        # 最近消息预览数据库
│   │   │   └── SettingsActivity.java       # 设置界面
│   │   ├── assets/
│   │   │   └── xposed_init                 # Xposed 入口配置
│   │   ├── resources/META-INF/xposed/      # libxposed API 101 元数据
│   │   ├── res/
│   │   │   ├── layout/
│   │   │   │   └── activity_settings.xml   # 设置界面布局
│   │   │   └── values/
│   │   │       ├── strings.xml             # 字符串资源
│   │   │       └── arrays.xml              # 数组资源
│   │   └── AndroidManifest.xml             # 清单文件
│   └── build.gradle                        # 模块构建配置
├── build.gradle                            # 项目构建配置
├── docs/                                   # 模块/API/逆向分析文档
├── frida/                                  # Frida 验证脚本
└── settings.gradle                         # 项目设置
```

## 使用说明

### 启动监听

1. 打开模块应用
2. 开启"启用监听"开关
3. 开启"记录消息日志"开关
4. 打开微信，开始聊天

### 查看日志

日志文件优先查看：
- `/sdcard/Documents/WeChatMonitor/logs/`

兼容和迁移目录：
- `/sdcard/WeChatMonitor/logs/`
- `/storage/emulated/0/Android/data/com.tencent.mm/files/logs/`
- `/storage/emulated/0/Android/data/com.wechat.monitor/files/logs/`

日志格式：
```
[2024-01-01 12:00:00] [消息] 消息内容...
[2024-01-01 12:00:01] [消息接收] 消息内容...
```

### 导出日志

1. 点击"导出日志"按钮
2. 日志将导出到应用私有目录
3. 可以通过文件管理器查看

### 清空日志

1. 点击"清空日志"按钮
2. 所有历史日志将被删除

## 技术细节

### Hook 点分析

1. **Application.attach**
   - 入口延迟安装点，保证拿到微信运行时 ClassLoader 和 Context。

2. **消息入库链路**
   - 8.0.70：`ox0.v9.n(com.tencent.mm.storage.y8, com.tencent.mm.modelbase.p0)`。
   - 8.0.68：`com.tencent.mm.storage.h8.U8/W8`、`xv0.t9.n(...)`、`xv0.wc.j(...)`。

3. **发送链路**
   - 8.0.70：`hz0.r1`、`hz0.q1`、`hz0.r0`。
   - 8.0.68：`px0.r1`、`px0.q1`、`px0.r0`。

4. **UI 与事件**
   - `Activity.onResume` 记录微信界面恢复，并在 `LauncherUI` 恢复时兜底检查命令文件。
   - `IEvent.e()` 限流记录聊天/消息/通知类事件。

### 消息数据结构

```text
// 消息实体候选
com.tencent.mm.storage.y8   // 微信 8.0.70
com.tencent.mm.storage.f8   // 微信 8.0.68 回退

// 常用字段/方法
field_talker
field_content
getType()
getMsgId()

// 文本发送链路
R1.a(talker) -> Q1.g(talker) -> Q1.e(content) -> Q1.h(1) -> Q1.b()

// 消息内容格式
<sysmsg>
    <paymsg>
        <PayMsgType>...</PayMsgType>
    </paymsg>
    <chatrecordstartexport>
        <DeviceName>...</DeviceName>
        <ContactName>...</ContactName>
    </chatrecordstartexport>
</sysmsg>
```

## 注意事项

⚠️ **重要提示**

1. **法律合规**: 仅用于学习和研究目的，不得用于非法用途
2. **隐私保护**: 尊重他人隐私，不要监听他人聊天
3. **数据安全**: 日志文件可能包含敏感信息，请妥善保管
4. **稳定性**: 模块可能影响微信稳定性，请谨慎使用
5. **兼容性**: 当前优先适配**微信 8.0.70**，并保留**微信 8.0.68** 回退；其他版本可能因混淆产物变化导致 Hook 失效

## 常见问题

### Q: 模块无法激活？
A: 确保 LSPosed/Xposed 框架正确安装，并授予模块 Root 权限。

### Q: 没有监听到消息？
A: 
1. 检查模块是否正确激活
2. 确认微信在模块作用域中
3. 重启微信应用

### Q: 日志文件找不到？
A: 
1. 检查存储权限
2. 优先检查公共目录 `/sdcard/Documents/WeChatMonitor/logs/`
3. 再检查兼容目录 `/sdcard/WeChatMonitor/logs/` 和微信进程目录 `/storage/emulated/0/Android/data/com.tencent.mm/files/logs/`

### Q: 微信崩溃？
A: 
1. 禁用模块
2. 清除微信数据
3. 重新安装微信

## 更新日志

### v1.0 (2024-01-01)
- ✅ 初始版本发布
- ✅ 实现基础消息监听功能
- ✅ 添加日志记录功能
- ✅ 实现设置界面

## 开发计划

- [ ] 支持更多消息类型
- [ ] 添加消息过滤功能
- [ ] 实现远程日志上传
- [ ] 添加消息通知功能
- [ ] 支持多设备同步

## 许可证

本项目仅供学习研究使用，请勿用于非法用途。

## 联系方式

如有问题或建议，请提交 Issue。
