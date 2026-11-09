# HID 探针 v0.3.0 — 测试说明

本包做两件事：**确认小米 15 Pro（澎湃）是否允许普通应用把手机注册成蓝牙 HID 键盘 / 鼠标**；以及**能否把手机的蓝牙设备类别（CoD）改成"外设-键盘"**。

第一步过了，后面的正式应用才有意义；不过就没必要往下写了。

## v0.3.0 新增：⑪ 开始 BLE 广播 / ⑫ 停止 BLE 广播

**背景**：电视实测能列出蓝牙耳机和小度音箱、唯独列不出手机，说明电视的"添加配件"列表按设备类别做了筛选。手机的 Classic 蓝牙 CoD 是 `0x5A020C`（手机类），而 AOSP 不给普通应用改 CoD（见上节实测），Classic 路线在电视上无解。

**思路**：改走 BLE 通道。电视列表里既然能出现蓝牙音频设备，说明它扫 BLE；若在 BLE 广播里带上 HID 服务 UUID（`0x1812`），电视的扫描器有可能把它当成键盘类外设列出来。

**本按钮只做最便宜的一步**：播一段可连接 BLE 广播，只带 `0x1812` UUID + 设备名，**不做 GATT 服务**。目的仅是判断"电视会不会列出这串广播"。

**测试步骤**：

1. 打开电视「添加配件」列表，让它保持扫描
2. 手机装 v0.3.0，打开，点 ⑪
3. 观察电视列表里有没有出现「电脑谜的Xiaomi 15 Pro·模拟键鼠」
4. 测完点 ⑫ 停止（不停会持续耗电）

**判读**：

| 结果 | 含义 | 下一步 |
|---|---|---|
| 电视列出了手机 | 电视认 BLE HID 广播 | 值得投入写完整 HOGP GATT 服务（Report Map + Report 特征 + 协议模式） |
| 电视仍不列出 | 电视按别的条件筛（或只认音频类） | BLE 路线也走不通，电视场景放弃，App 专注 PS5/PC |

注意：广播只是"能被扫到"，**真正能当键盘用还需要完整的 GATT HID 服务**，所以这一步成功不等于功能立刻可用，只是判掉方向。

## v0.2.0 新增：⑩ 试改设备类别 CoD

**目的**：部分电视（如 TCL）的"添加配件"列表只显示遥控器/手柄/耳机等外设，手机类（CoD 0x5A020C）会被滤掉，导致手机根本不出现在列表里。此按钮尝试把本机 CoD 改成 `0x05C0`（外设-键盘+鼠标），看能否骗过过滤。

**实测结论（Xiaomi 15 Pro / 澎湃 4.0.0.19，2026-11-09）：**

```
getBluetoothClass 被拦: NoSuchMethodException: android.bluetooth.BluetoothAdapter.getBluetoothClass []
构造 BluetoothClass(0x05C0) 失败: NoSuchMethodException: android.bluetooth.BluetoothClass.<init> [int]
改后读回失败: NoSuchMethodException
系统属性 bluetooth.device.class_of_device = 90,2,12   → 0x5A020C（手机类）
```

**结论：这条路在非 root 机器上不可行。**

三条拦路都是硬性的：

1. 公开 SDK 的 `BluetoothAdapter` 没有任何 CoD 相关方法（`javap` 全量方法表确认，仅 `setName` / `getScanMode` 等）
2. `getBluetoothClass` / `setBluetoothClass` / `BluetoothClass(int)` 均为 `@hide`，Android 17 + targetSdk 37 下反射直接 `NoSuchMethodException`
3. CoD 默认值来自系统属性 `bluetooth.device.class_of_device`（本机 `0x5A020C`），只有 root 或系统签名能改

因此「靠改 CoD 让电视认出手机」的方案**不成立**，只能改走 BLE HID（HOGP）或换别的路径。

## v0.1.1 改了什么

**v0.1.1 的修复：**

| 问题 | 修法 |
|---|---|
| ① 按钮被状态栏/标题栏压住，看不到也点不到 | 去掉 ActionBar，整页可滚动，并自行处理系统栏 insets |
| 必须手动点①才出结论 | 启动 1.5 秒后**自动发起一次注册**，结果直接进日志 |
| 编译平台比真机旧（API 35 vs 37） | 编译/目标平台对齐 API 37，build-tools 37.0.0 |

**装完直接打开等 3 秒，看日志最后一行即可，不用点任何按钮。**

## 一、安装

**方式 A（无线调试，推荐）**



1. 手机：设置 → 我的设备 → 全部参数与信息 → 连点 "OS 版本"7 次开启开发者选项

2. 开发者选项 → 无线调试 → 打开 → "使用配对码配对设备"，记下 IP: 端口 和 6 位配对码

3. 电脑执行（两台设备需同一 WiFi）：



```
H:\android-dev\sdk\platform-tools\adb.exe pair 手机IP:配对端口
（按提示输入 6 位配对码）

H:\android-dev\sdk\platform-tools\adb.exe connect 手机IP:调试端口

H:\android-dev\sdk\platform-tools\adb.exe install -r "H:\PHONE-KB AND MOUSE\HID探针-v0.1.1.apk"
```

**方式 B（手动）**

把 APK 传到手机（微信文件 / 数据线 / 网盘），点击安装，允许 "安装未知来源应用"。

## 二、必做的系统设置



| 位置                   | 设置                        |
| -------------------- | ------------------------- |
| 应用管理 → HID 探针 → 权限   | **附近的设备** → 允许（澎湃必弹，别点拒绝） |
| 应用管理 → HID 探针 → 省电策略 | **无限制**                   |
| 应用管理 → HID 探针 → 自启动  | 允许                        |
| 任务卡片                 | 下拉**加锁**，防止后台被杀导致 HID 断开  |

## 三、验证流程（按顺序点，别跳）



1. **点「① 拿 HID 代理 + 注册」**

* 期望日志：`getProfileProxy(HID_DEVICE=19) 返回 true` → `onServiceConnected profile=19 ...` → `registerApp 返回 true  ✅ 注册成功`

* **这就是唯一的关键结论。**

* 失败形态有三种，含义完全不同：


  * `返回 false`（没抛异常）→ 系统服务层拒绝，多半是签名权限 `BLUETOOTH_PRIVILEGED` 卡住

  * `SecurityException` → 权限硬拦截，这条路在澎湃 2 上直接封死

  * `返回 false` 且日志里有 `onServiceConnected` → 代理拿到了但注册被拒，同样是权限问题

1. **点「② 让手机可被发现（120s）」**

2. **电脑上配对**：设置 → 蓝牙和其他设备 → 添加设备 → 蓝牙 → 选你的手机

* 电脑侧应把你识别为**输入设备**（键盘）

* 手机日志应出现：`onConnectionStateChanged 已连接 ...`、`onSetProtocol protocol=1(REPORT)`

1. **点「③ 发一次 'A'」** → 电脑光标处应打出一个 `A`

2. **点「④ 发 'Hello'」** → 应连续打出 `Hello`

3. **点「⑤ 鼠标移动测试」** → 鼠标指针应右移一小段

4. 全部通过后点「⑧ 复制日志」，把日志发我。

## 四、如果第 3 步电脑搜不到手机 / 配对后无输入

按这个顺序排查：



1. 电脑蓝牙列表里手机是否显示为 "键盘" 类设备？显示为 "其他设备" 说明 SDP 记录没注册成功。

2. 手机端 HID 探针是否还在前台 / 未被清掉？澎湃杀进程会同时注销 HID。

3. 已在电脑端 "删除设备" 后重新配对（旧的 SDP 缓存会干扰）。

4. 用日志抓真实报错（电脑连 USB，二选一）：



```
H:\android-dev\sdk\platform-tools\adb.exe logcat -s HIDPROBE
H:\android-dev\sdk\platform-tools\adb.exe logcat | findstr /i "BluetoothHidDevice privileg"
```

## 五、结论怎么读



| 结果             | 含义                          | 下一步                                            |
| -------------- | --------------------------- | ---------------------------------------------- |
| 注册成功 + 电脑能打出 A | 小米 15 Pro 放行 Classic BT HID | 直接做正式应用（软键盘 + 触控板 + 长文本注入）                     |
| 注册被拒           | 澎湃封了第三方 HID 从设备             | 转 BLE HID over GATT 方案，只能覆盖 PC / 部分电视，PS5 基本没戏 |
| 代理都拿不到         | 更深层封禁                       | 这条路放弃，改硬件方案                                    |

## 六、源码位置



```
H:\PHONE-KB AND MOUSE\probe\
 ├─ AndroidManifest.xml
 ├─ src\com\kbprobe\hid\MainActivity.java   ← HID 注册/发报全部逻辑
 └─ build.ps1                               ← 手工构建流水线（javac→d8→aapt2→zipalign→apksigner）
```

工具链在 `H:\android-dev`（JDK 17 + SDK platform 35 + build-tools 35.0.0），不占 C 盘。

改完源码后直接跑 `powershell -File "H:\PHONE-KB AND MOUSE\probe\build.ps1"` 重新出包。