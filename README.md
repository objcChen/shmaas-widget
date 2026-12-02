# shmaas-widget (随申行快捷 2x1 桌面小组件)

参考 Lume 跨端剪切板风格的 Android 2×1 桌面小组件，用于一键打开随申行「乘车码」和「停车缴费」，并在进入及退出随申行时自动保护并恢复屏幕亮度。

## 功能特性

- **2×1 深色半透明磨砂小组件**：支持浅色/深色主题自动适配。
- **双快捷按钮**（目标包名 `cn.shmaas.maas`）：
  - **乘车码**：`shmaasuser://ssm/home`
  - **停车缴费**：`shmaasuser://parking/payList?payType=0&plateId=沪AFS3567`
- **屏幕亮度自动记录与恢复**：
  - 打开随申行前记录当前屏幕亮度、自动/手动模式及自动亮度偏移量。
  - 进入随申行期间实时监听并拦截系统亮度拉高。
  - 退出随申行、切到后台或息屏时，通过分步重置（手动写入原亮度 → 180ms 后切回自动亮度）与三阶段复核（0ms / 700ms / 1500ms）彻底恢复原始亮度，完成后自动停止服务，零后台常驻。

## 构建与安装

需本机安装 JDK 17 与 Android SDK（`platforms/android-36`、`build-tools/36.0.0`）：

```bash
./build.sh
adb install -r --no-incremental build/shmaas-widget.apk
```

通过 ADB 一键授予所需权限：

```bash
adb shell appops set --uid com.k100.shmaaswidget WRITE_SETTINGS allow
adb shell appops set com.k100.shmaaswidget WRITE_SETTINGS allow
adb shell appops set --uid com.k100.shmaaswidget GET_USAGE_STATS allow
adb shell appops set com.k100.shmaaswidget GET_USAGE_STATS allow
```
