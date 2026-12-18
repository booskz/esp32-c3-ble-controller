# ESP32-C3 BLE 控制器（C3-CTRL）

手机通过蓝牙连接 ESP32-C3，控制板载 WS2812 RGB 灯的颜色/亮度，以及 3 路 GPIO 的电平高低和脉冲输出。

## 功能

- RGB：手机端调色/调亮度，实时写入板载 WS2812 灯。
- GPIO：控制 GPIO3/4/5 输出低电平、高电平、连续脉冲、单次脉冲。
- 单次脉冲：电平翻转一次后自动恢复为之前选择的电平。
- 配置持久化：App 内添加的引脚卡片、延时和 RGB 数值会自动保存。

## 硬件与引脚（默认）

| 功能 | GPIO | 说明 |
| --- | --- | --- |
| WS2812 RGB 数据 | GPIO8 | 板载灯 |
| 控制脚 1 | GPIO3 | BLE 可控输出 |
| 控制脚 2 | GPIO4 | BLE 可控输出 |
| 控制脚 3 | GPIO5 | BLE 可控输出 |

引脚号可在 menuconfig 的 `Bluetooth IO Control` 菜单中修改。

## 目录结构

- `main/`：ESP32-C3 固件（ESP-IDF + NimBLE）。
- `android-app/`：原生 Android 控制 App（纯 Java，无 Android Studio）。
- `项目介绍.txt`：面向用户的简短说明。

## 使用方法

### 1. 烧录固件

方式一：使用预编译固件（见 Releases）

```powershell
esptool.py --chip esp32c3 -p COMx write_flash 0x0 C3-CTRL-v1.0.0-firmware.bin
```

方式二：源码编译（ESP-IDF v5.4）

```powershell
$env:PATH = 'C:\Users\chunk\.espressif\tools\idf-python\3.11.2;' + $env:PATH
. 'C:\Users\chunk\esp\v5.4\esp-idf\export.ps1'
idf.py set-target esp32c3
idf.py build
idf.py -p COMx flash monitor
```

### 2. 安装 Android App

- 从 Releases 下载 `C3-CTRL-v1.0.0.apk` 安装（Android 7.0+）。
- 或源码编译：运行 `android-app\build.bat`，产物在 `android-app\app\build\outputs\apk\debug\app-debug.apk`。

### 3. 连接与控制

1. 开发板上电，蓝牙广播名 `C3-CTRL`。
2. 打开手机蓝牙和定位权限，进入 App 点“扫描连接”。
3. “RGB 颜色与亮度”默认收起，点标题展开后调色/调亮度。
4. 点右上角“+”输入 GPIO 号（3/4/5）添加引脚卡片，长按卡片可删除。
5. 每张卡片可发送：低电平、高电平、连续脉冲、单次脉冲，并设置一个共用延时（毫秒）。

## BLE 协议

- 广播名：`C3-CTRL`
- 服务 UUID：`0x00FF`
- 特征 `0xFF01`（RGB+亮度）：写入 4 字节 `[R, G, B, 亮度]`，各 0~255。
- 特征 `0xFF02`（引脚控制）：写入 6 字节 `[引脚号, 模式, 延时低字节, 延时高字节, 保留, 保留]`。
  - 引脚号：`0/1/2` 对应 `GPIO3/4/5`。
  - 模式：`0`=低电平，`1`=高电平，`2`=连续脉冲，`3`=单次脉冲。
  - 延时为毫秒，uint16 小端序；连续脉冲按该延时对称翻转，单次脉冲翻转一次后恢复。