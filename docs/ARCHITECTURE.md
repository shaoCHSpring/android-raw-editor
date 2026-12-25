# 技术架构与项目结构

## 处理链路

```text
系统文件选择器（SAF，多选）
  │
  │ 复制原文件（LibRaw 需要真实文件路径，不能直接读 SAF URI）
  ▼
应用私有目录 files/library/photos/<id>.<ext>
  │
  │ nativeOpen / nativeProcessToBuffer（JNI）
  ▼
LibRaw 0.21.3（NDK，静态链接）
  ├─ open_file + unpack
  │    → 传感器数据、元数据
  ├─ unpack_thumb（导入照片库时）
  │    → 内嵌 JPEG 缩略图
  └─ dcraw_process
       ├─ 相机色彩矩阵（use_camera_matrix=1）
       ├─ 相机白平衡（初始 use_camera_wb=1）
       ├─ 输出 sRGB（output_color=1）、16bit（output_bps=16）
       ├─ 不做自动提亮（no_auto_bright=1）
       ├─ 高光恢复（highlight=2）
       └─ half_size=true（预览）/ false（导出）
  ▼
Kotlin 16bit 色调管线（ToneProcessor）
  曝光 → 高光 → 白色/黑色 → 曲线 → 阴影 → 对比度
       → 自然饱和度/饱和度
  ▼
8bit Bitmap
  ├─ JPEG（质量 60–100）
  └─ PNG（8bit RGB，流式编码）
  ▼
MediaStore（Android 10+）/ 应用专属目录（Android 8–9）
```

色温/色调变化会回到 native 重新做白平衡解码；其他参数只在 Kotlin 管线中处理。裁剪、旋转、翻转在导出阶段由 `CropProcessor` 应用到全尺寸位图。

## 关键实现

- **JNI 桥接**：`raw_bridge.cpp` 负责打开文件、读取元数据/内嵌缩略图、按半尺寸或全尺寸解码。native 侧缓存整幅 16bit 图像，Kotlin 通过 `nativeReadRows` 按行带读取，避免在 Kotlin 堆上再分配整幅数组。
- **16bit 管线**：曝光、高光、白色、黑色与曲线合成为一条 65536 项 LUT。阴影和对比度分别按亮度查表，最后逐像素调整自然饱和度和饱和度。对比度使用中灰固定的 S 曲线，三个通道使用相同偏移量，并保留至少一半的通道余量。
- **白平衡手感**：色温/色调使用同一条缓动曲线（中段约 45% 斜率，两端加速）。`EditParameters.temperatureKelvin()` 与 native 侧 `ColorTemperature.kelvinFor()` 使用相同映射，保证 UI 显示的开尔文值与实际解码一致；1.1.1 同时收窄了色温和色调幅度。
- **单调曲线**：Fritsch–Carlson 单调三次 Hermite 插值，端点固定，避免曲线过冲导致的色阶反转。
- **照片库索引**：`files/library/index.json` 原子写入，配合 Mutex 串行化，避免导入/删除并发写坏索引。
- **缩略图**：两级解码后规范化为长边 ≤512，按方向标记摆正，JPEG 85 重压，减少照片库滚动时的内存压力。
- **内存策略**：预览用半尺寸；导出时 native 全尺寸解码，再按行带转成 Bitmap；应用声明 `largeHeap`，但高像素图仍有 OOM 可能。
- **色彩与元数据**：固定 sRGB 工作流，不读取/嵌入自定义 ICC；支持选填 EXIF 拍摄字段。

## 为什么这样设计

- **为什么先复制文件**：LibRaw 需要文件路径，SAF 返回的是 content URI；复制到私有目录还能保证原图不被修改，并在照片库里稳定引用。
- **为什么预览半尺寸**：全尺寸 16bit 解码在手机上很重；半尺寸足以判断曝光和色彩，导出时再全尺寸处理。
- **为什么内部 16bit、输出 8bit**：16bit 中间数据能减少调整时的色阶断层；JPEG/PNG 8bit 兼顾兼容性和体积。16bit PNG/TIFF 尚未实现。
- **为什么静态链接 LibRaw**：APK 集成简单、运行时不需要额外 `.so`；代价是需要遵守 LGPL 的静态链接条款（见 [FAQ](FAQ.md) 与 [README](../README.md) 的许可说明）。

## 项目结构

```text
CanonRawEditor/
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── cpp/
│       │   ├── CMakeLists.txt              # NDK 构建入口，整合 LibRaw
│       │   ├── raw_bridge.cpp              # JNI：打开/信息/解码/行带读取
│       │   ├── LibRaw-0.21.3/              # LibRaw 源码（LGPL 2.1 / CDDL 1.0）
│       │   └── LibRaw-cmake-master/        # LibRaw 官方 CMake 脚本
│       ├── java/com/raweditor/app/
│       │   ├── MainActivity.kt
│       │   ├── data/                       # JNI 声明、解码器、导入、照片库、导出、设置
│       │   ├── model/                      # 编辑参数、裁剪、照片/分组模型
│       │   ├── processing/                 # 16bit 色调管线、色温、裁剪、直方图、PNG 编码
│       │   └── ui/                         # Compose：照片库 / 编辑器 / 设置 / 组件
│       └── res/                            # 主题、图标、文案
├── docs/
│   ├── BUILD.md                            # 构建、安装、签名
│   ├── USAGE.md                            # 使用与输入输出示例
│   ├── FORMATS.md                          # 格式支持与限制
│   ├── ARCHITECTURE.md                     # 本文
│   ├── FAQ.md                              # 常见问题与隐私
│   └── CHANGELOG.md                        # 版本历史
├── gradle/
│   ├── libs.versions.toml                  # 版本目录
│   └── wrapper/                            # Gradle wrapper（jar 为官方 v8.9.0）
├── build.gradle.kts
├── settings.gradle.kts
├── gradlew / gradlew.bat
├── LICENSE
└── README.md
```

说明：

- `local.properties`、`.gradle/`、`build/`、`.cxx/`、`.idea/` 都是本地产物，已在 `.gitignore` 中忽略。
- LibRaw 源码和 CMake 脚本体积较大，是首次构建时间的主要来源。

## 相关文档

- [构建、安装与签名](BUILD.md)
- [使用方法](USAGE.md)
- [格式支持与限制](FORMATS.md)
- [常见问题与隐私](FAQ.md)
- [版本历史](CHANGELOG.md)


## 编辑记录

PhotoEdits 按照片库 ID 保存最近一次调整，使用应用私有 SharedPreferences。EditCodec 将光效、色彩、曲线点、裁剪比例、矩形与方向编码为带版本号的字符串。解码失败时仅回退这张照片的默认值。移动分组保留 ID，删除照片同步清理记录。

打开照片时先从 LibRaw 读取相机模式的实际四通道增益。有白平衡偏移时再应用相对增益解码，其余调整直接作用于预览。预览和全尺寸导出共用 RowTone。
