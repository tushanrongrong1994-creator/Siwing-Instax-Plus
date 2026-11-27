# Siwing Instax Plus

一款极简、拟真的复古富士拍立得（Fujifilm Instax）Android 相机应用，完整支持 **Instax Mini**、**Instax SQUARE（SQ 正方形）** 与 **Instax Wide（宽幅横屏）** 三大系列画幅，兼顾实体光学取景仪式感与 200 万像素级别社交直出成片质感。

---

## 核心特性

### 1. 纯净物理感操作体验（极简减法）
- **所见非最终成品，重拾开盲盒显影惊喜**：光学取景器保持清晰通透，叠加真实旁轴视差偏移与取景框线，不在取景阶段套用成片色彩或颗粒；仅在按下快门吐出相纸后呈现富士 Instax 物理成像。
- **三大系列相纸模式（一键切换）**：
  - `Mini`：竖屏 3:4 经典小相纸（1450 × 2310 px 相纸卡片 / 1230 × 1640 ≈ **2.02 MP** 画幅）
  - `SQ`（SQUARE 系列）：竖屏 1:1 正方形方幅相纸（1650 × 1970 px 相纸卡片 / 1420 × 1420 ≈ **2.02 MP** 画幅）
  - `宽幅`（Wide）：切换后自动旋转至横屏握持 UI，16:10 宽画幅（1956 × 1558 px 相纸卡片 / 1792 × 1120 ≈ **2.01 MP** 画幅）
- **5 款经典配色机身皮肤**：奶油白、复古黑、薄荷绿、樱花粉、森林绿，状态栏与取景镜圈质感联动切换。
- **自动记忆设置**：相纸模式（Mini / SQ / 宽幅）、35mm 经典裁切 / 原生视角、闪光灯状态、前后摄像头与机身配色均持久化保存，下次打开即拍即用。

### 2. Plus 版影像科学升级（v2.0）
- **硬件 `-0.5 EV` 与柔和高光肩部防过曝**：通过 CameraX `ExposureControl` 自动向支持曝光补偿的传感器下发 `-0.5 EV`，结合 3D LUT 高光压缩肩部曲线，显著改善晴天高光溢出与死白现象。
- **偏冷色调与 +25% 高反差拍立得风格化滤镜**：参考「显影剩余5秒效果」调校，向清冷白平衡靠拢并配备 `p = 2.15` 高对比度风格化 S 曲线（约 +25% 反差提升），配合柔和光学微柔焦与暗角，去掉手机直出的生硬数码锐利感，塑造冷青高光与冷墨靛蓝暗部质感。
- **不规则无彩噪大颗粒银盐质感**：采用域扭曲（Domain-Warped）双频非周期有机噪声叠加于 2 MP 画幅（主颗粒尺度 ~2.7–4.3px），完全作用于纯亮度通道，彻底去除红绿蓝彩色噪点、方格马赛克感与涂抹浆糊感。
- **偏冷偏暗真实拍立得白边相纸**：采用更贴近真实相纸物理反光特性的微凉、微敛哑光白底（`#E5E8ED` 基底），并搭配内凹画框微阴影，使高光画面与相纸边框层次更自然。

### 3. 声效反馈、化学显影与相册同步
- **低延迟音频与震动联动**：采用 `AudioTrack (MODE_STATIC, USAGE_MEDIA)` 加载 44.1kHz PCM 机械快门声（`shutter_click.wav`）与马达吐片声（`motor_eject.wav`），配合 `Vibrator` 触觉脉冲反馈，在 Android 8 ~ Android 15/16 设备上稳定发声不失灵。
- **1.5s 顶部吐片 + 15s 非线性显影**：支持加速度计「轻晃加速」彩蛋，亦可点击「收起并继续拍摄」转入后台完成显影与导出。
- **双向相册同步 & 显式下载**：
  - 显影结束后自动保存至系统相册 `Pictures/Siwing Instax Plus/`。
  - 应用内相册提供「下载」（手动保存/另存副本到系统相册）与「删除」按钮；若用户在系统相册中删除了照片，回到应用时会自动同步清理应用内对应相片。

---

## 硬件与系统兼容性
- **系统支持**：Android 8.0（API 26）及以上，适配至 Android 15 / 16（`targetSdk = 35`）。
- **芯片平台**：高通 Snapdragon、联发科 MediaTek 等全平台兼容（直接从原生 JPEG 渲染，不依赖 RAW/DNG 能力；Camera2Interop 特效基于 `CameraCharacteristics` 安全能力探测）。
- **相机配置**：自动侦测后置主摄等效焦距（公式：`物理焦距 × 43.27 / 传感器对角线`，缺失兜底按 `24mm`），支持 `35mm` 经典视角裁切与原生广角模式；前后置摄像头一键切换，前置支持全屏柔光补光。

---

## 项目目录与输出文件

```
Siwing Instax Plus/
├── Siwing-Instax-Plus-v2.0-release.apk   # 已签名 Release 安装包 (applicationId: com.siwing.instax.plus)
├── Siwing Instax Plus 使用说明书.pdf        # 小红书风格小白图解说明书 (PDF)
├── README.md                              # 本说明文档
├── build.gradle.kts / settings.gradle.kts
├── gradle/
└── app/
    ├── siwing-instax-release.jks          # Release 签名密钥库
    └── src/
        ├── main/kotlin/com/siwing/instax/
        │   ├── MainActivity.kt
        │   ├── camera/
        │   │   ├── FocalLengthCalculator.kt
        │   │   └── InstantCameraManager.kt
        │   ├── data/
        │   │   ├── InstaxPreferences.kt
        │   │   └── InstaxPhotoRepository.kt
        │   ├── feedback/
        │   │   ├── InstaxFeedbackController.kt
        │   │   └── WavPcmLoader.kt
        │   ├── imaging/
        │   │   ├── ChemicalDevelopmentCurve.kt
        │   │   ├── InstaxColorLut.kt
        │   │   └── InstaxImageProcessor.kt
        │   └── ui/
        │       ├── CameraScreen.kt
        │       ├── CameraViewModel.kt
        │       ├── DevelopingPhotoOverlay.kt
        │       ├── InstaxGalleryOverlay.kt
        │       ├── InstaxOpticalViewfinder.kt
        │       └── theme/
        ├── test/                          # JVM 单元测试 (12 tests)
        └── androidTest/                   # Android 仪器化测试 (4 tests)
```

---

## 构建与测试

```bash
# 运行 JVM 单元测试
./gradlew testDebugUnitTest --no-daemon

# 构建签名 Release APK
./gradlew assembleRelease --no-daemon

# 在已连接设备 / 模拟器上运行仪器化测试
./gradlew connectedDebugAndroidTest --no-daemon
```
