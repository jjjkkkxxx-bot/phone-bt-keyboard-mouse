# 手机蓝牙模拟键鼠（Phone BT Keyboard & Mouse）

把一台安卓手机变成**标准蓝牙 HID 键盘 + 鼠标**，PC、Mac、PS5 等宿主把它当成普通蓝牙外设——对面不用装软件、不用驱动、不用接收器。

> Android phone as a Bluetooth HID keyboard / mouse device (Classic BT HID Device), pair directly with Windows / macOS / Linux / PS5.

- 正式应用包名：`com.jjjkk.hidkbmouse`
- 最低系统：Android 9（API 28）；目标 / 编译：Android 17（API 37）
- 构建方式：无 Gradle 手工流水线（javac → d8 → aapt2 → zipalign → apksigner）
- 已在 Xiaomi 15 Pro / Android 17 / 澎湃 OS 4 上实机验证（Windows 主机）

## 功能特性

- **软键盘**：字母 / 数字 / 符号 / Tab / Esc / Enter / 退格 / 方向键，修饰键点按锁定、发完自动释放；附音量、播放暂停、上下一曲等多媒体键（Consumer Report）
- **触控板**：单指移动、轻点左键、长按右键、双击按住拖动、双指滚轮、底部左右键 / 中键 / 滚动按钮
- **横竖屏自适应**：竖屏上下分栏，横屏左右分栏；可手动强制旋转，长按交还重力感应
- **设备名后缀**：HID 注册期间临时在蓝牙名后加 `·模拟键鼠`，注销自动还原
- **主动回连**：注册后自动尝试连接上次配对过的宿主（3 次）
- **文本注入（实验功能）**：仅 ASCII 字符，逐键码发送；中文需宿主自带输入法配合
- **前台服务保活**：常驻通知防止系统杀进程

## 界面预览

**竖屏**：键盘在上，触控板占满剩余高度

<img src="screenshots/screen-portrait.png" width="280" alt="竖屏界面：键盘在上，触控板在下">

**横屏**：左侧键盘，右侧触控板与鼠标按键

<img src="screenshots/screen-landscape.png" width="600" alt="横屏界面：键盘在左，触控板在右">

> 截图取自 Android 模拟器，仅作布局示意；蓝牙注册与实际连接状态以真机为准。

## 兼容性边界

| 宿主 | 状态 | 说明 |
|---|---|---|
| Windows / macOS / Linux | ✅ | 原生识别为标准 HID 键鼠 |
| PS5 | ✅ 通用支持 | 系统支持标准蓝牙键盘（设置 → 配件 → 蓝牙） |
| Android TV / 电视盒子 | ⚠️ 视机型 | 部分电视「添加配件」列表按设备类别筛选，手机（CoD 为手机类）可能被滤掉 |
| Xbox Series X\|S | ❌ | 只认 USB 有线或授权 2.4G，通用蓝牙 HID 被拒 |
| Nintendo Switch | ❌ | 同上，只认 USB |

> 电视场景已在一台 TCL 55T7G（Android 底层）上实测：Classic HID、反射改设备类别、BLE 广播携带 HID UUID `0x1812` 三条路线均被系统层拦住，非 root 不可行。详细实测过程见 [蓝牙键鼠-使用说明.md](蓝牙键鼠-使用说明.md)。
>
> USB 有线模拟键鼠（gadget HID）必须 root，本项目未实现。

## 快速开始

1. 手机安装 App，授予「附近的设备」「通知」权限，省电策略设为**无限制**，允许自启动，最近任务卡片加锁
2. 打开 App，状态变为「已注册，等待宿主连接」
3. 点「可被发现 120s」
4. 在宿主蓝牙列表选择手机名配对；配对成功后状态显示「已连接：xxx」，键盘与触控板即可使用

配对过一次后通常自动重连；连不上可点顶栏「重新注册」或「连接上次」，必要时在宿主端删除设备重新配对。

## 仓库结构

```
├─ app/                        正式应用
│  ├─ AndroidManifest.xml
│  ├─ build.ps1                手工构建脚本
│  ├─ res/mipmap-*/            五档启动图标
│  └─ src/com/jjjkk/hidkbmouse/
│     ├─ HidCore.java          HID 注册（含设备名后缀）+ 键盘/鼠标/多媒体 Report
│     ├─ HidService.java       前台保活服务
│     ├─ KeyMap.java           字符 → HID Usage 映射
│     ├─ KeypadPane.java       软键盘界面
│     ├─ TrackpadView.java     触控板视图
│     ├─ Fx.java               按键外观与触觉反馈
│     └─ MainActivity.java     主界面、横竖屏分栏、文本注入
├─ probe/                      HID 探针（诊断 ROM 是否放行 HID Device 注册）
├─ tools/                      图标源图与五档图标生成脚本
├─ screenshots/                竖屏 / 横屏界面预览截图
├─ archive/版本记录.md          历史 APK 的时间 / 体积 / SHA256 索引（APK 本身不入库）
├─ release.ps1                 一键发布：构建 → 归档 → 记版本 → 提交 → 打标签
├─ 蓝牙键鼠-使用说明.md          完整使用说明与兼容实测记录
├─ HID探针-测试说明.md           探针使用与判读方法
└─ 版本管控说明.md               git + archive 双轨版本约定
```

## 自行构建

**工具链要求**

- JDK 17
- Android SDK（platform 37 与对应 build-tools；脚本会自动选取本机最新 platform / build-tools）
- PowerShell 7

**构建步骤**

```powershell
# 正式应用（版本号用环境变量注入，可选）
$env:PROJECT_VERSION = "1.6.0"
pwsh -File app\build.ps1

# 探针
pwsh -File probe\build.ps1
```

- 脚本顶部 `$Root` / `$Dev` 为本机目录常量，迁移到其他机器时按实际源码、JDK、SDK 路径修改
- 调试签名口令放在本机未跟踪文件（`ks.pass`），**不写入脚本、不进入仓库**；缺失时脚本随机生成一个 16 位口令并落盘
- `*.keystore` / `*.jks` / `*.pass` / `*.apk` 均被 `.gitignore` 排除，不随源码分发

**一键发布（本地归档 + git 提交 + 打标签）**

```powershell
pwsh -File release.ps1 -Target app -Version 1.6.0 -Note "改动说明"
pwsh -File release.ps1 -Target probe -Version 0.3.0 -Note "探针说明"
```

版本号只增不改，已存在的标签不可复用；历史安装包保留在本机 `archive/`，不进 git。

## 文档索引

- [蓝牙键鼠-使用说明.md](蓝牙键鼠-使用说明.md) — 配对、界面手势、常见问题、电视 / USB 评估结论、实机验收状态表
- [HID探针-测试说明.md](HID探针-测试说明.md) — ROM 放行情况与 BLE 广播判读
- [版本管控说明.md](版本管控说明.md) — 目录约定、回退操作、版本规矩
- [archive/版本记录.md](archive/版本记录.md) — 各版本 APK 的 SHA256 索引

## 标签

正式应用与探针共用一套语义化标签：`v0.1.0` ~ `v0.3.0` 为探针阶段，`v1.0.0` 起为正式应用版本，当前正式版 **v1.6.0**。

## 许可

本项目基于 [PolyForm Noncommercial License 1.0.0](LICENSE) 发布。非商业目的下允许使用、修改与公开分发，包括 fork、提交修改分支与 Pull Request；**禁止任何商业用途**，商业使用须取得版权人书面授权；不得再许可他人，分发时须保留协议与版权声明。本项目为源码可见（source-available）项目，不属于 OSI 认可的开源软件。

## 声明

- 本项目为个人学习 / 自用项目，按现状提供，不附带任何担保
- HID 报文只能发送键码，无法直接发送汉字；文本注入为实验功能，仅保证 ASCII 字符
- 源码仓库不含 APK；安装包在 [Releases](https://github.com/jjjkkkxxx-bot/phone-bt-keyboard-mouse/releases) 页面下载（当前正式版 v1.6.0）
