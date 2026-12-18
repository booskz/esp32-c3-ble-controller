# C3 BLE 控制 App（原生 Android，无 Android Studio）

原生 Android 应用，通过 BLE 连接开发板 `C3-CTRL`，控制板载 RGB 灯的颜色/亮度，以及 3 路 GPIO 的高低电平和循环脉冲。

## 环境（已就绪）

- JDK 17：`C:\Program Files\BellSoft\LibericaJDK-17`
- Android SDK：`C:\Users\chunk\Android\Sdk`（platform-tools / platforms;android-34 / build-tools;34.0.0）
- Gradle：`C:\Users\chunk\Android\gradle-8.9`
- 依赖仓库已配置阿里云镜像加速。

## 构建 APK

双击 `build.bat`，或在 PowerShell 里执行：

```powershell
$env:JAVA_HOME='C:\Program Files\BellSoft\LibericaJDK-17'
$env:ANDROID_HOME='C:\Users\chunk\Android\Sdk'
$env:ANDROID_SDK_ROOT='C:\Users\chunk\Android\Sdk'
$env:PATH='C:\Users\chunk\Android\gradle-8.9\bin;C:\Users\chunk\Android\Sdk\platform-tools;' + $env:PATH
cd C:\Users\chunk\Desktop\C3\android-app
gradle assembleDebug
```

产物：`app\build\outputs\apk\debug\app-debug.apk`

## 安装到手机

- 方式一（USB 调试）：手机开启“开发者选项 → USB 调试”，连电脑后执行：
  ```powershell
  adb install -r app\build\outputs\apk\debug\app-debug.apk
  ```
- 方式二：把 `app-debug.apk` 发到手机（微信/QQ/网盘等），点击安装（需允许“安装未知来源应用”）。

## 使用

1. 先给开发板烧录 BLE 固件并上电，确保它在广播（设备名 `C3-CTRL`）。
2. 打开手机 App，首次会请求蓝牙/定位权限，点允许。
3. 点“扫描连接”，连上后即可：
   - “RGB 颜色与亮度”默认收起，点击标题展开后拖动 R/G/B 和亮度滑条调色，数值会自动保存。
   - 点右上角“+”输入 GPIO 号（3 / 4 / 5）添加引脚卡片；长按卡片可删除。
   - 每个卡片可点“低”“高”“连续脉冲”“单次脉冲”，并设置一个延时（毫秒）：连续脉冲按该延时循环翻转；单次脉冲翻转一次后自动恢复为之前选择的电平。
4. 界面显示板子丝印 `GPIO3/4/5`（对应固件引脚索引 0/1/2），添加的卡片和延时、RGB 数值都会持久化保存。

## 说明

- minSdk 24（Android 7.0+），targetSdk 34。
- 纯 Java + 程序化 UI，不依赖 AndroidX，体积小、构建快。
- BLE 服务 UUID `0x00FF`，特征 `0xFF01`（RGB+亮度 4 字节）、`0xFF02`（引脚 6 字节）。