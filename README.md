# ClockPulse (Android CPU & GPU Live Clock Monitor)

A lightweight Jetpack Compose Android app that displays live per-core CPU frequencies, GPU clock speeds, GPU load, and SoC temperature using **Shizuku** (`UserService`) or **Root (`su`)**.

## Features
- **Dual Privileged Backends**:
  - **Shizuku (`IClockMonitorService.aidl`)**: Binds a privileged `UserService` (`uid 2000` ADB or `uid 0` Root) for fast direct sysfs reads without spawning shell processes every tick.
  - **Root (`su`)**: Maintains a persistent interactive `su` shell session to minimize CPU overhead while polling `/sys/devices/system/cpu` and GPU sysfs nodes.
  - **Auto Mode**: Prefers Shizuku if running and authorized, falls back to Root, and finally attempts direct sysfs reads if SELinux allows.
- **Broad GPU Support**: Auto-detects Qualcomm Adreno (`/sys/class/kgsl/kgsl-3d0/gpuclk`), ARM Mali / Exynos / Tensor (`/sys/class/devfreq/*`), and MediaTek GED paths.
- **Live Telemetry UI**: Real-time sparkline charts, per-core MHz + governor + online indicator, configurable polling rate (`250ms`–`2000ms`), pause/resume, and Keep Screen On toggle.

## How to Build
1. Extract `ClockPulse-Android.zip` and open the `ClockPulse` folder in **Android Studio** (Ladybug or newer, JDK 17).
2. Let Gradle sync (downloads `dev.rikka.shizuku:api` & `provider` `13.1.5` and Jetpack Compose BOM).
3. Build & run on your Android device (Android 8.0+ / API 26+).
4. Grant **Shizuku** permission inside the app (if Shizuku is active) or grant **Root** when prompted by Magisk/KernelSU/APatch.
