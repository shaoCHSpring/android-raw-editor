# RAW 编辑器（CanonRawEditor）

一个在 Android 手机上离线处理佳能 RAW 的应用：用 **LibRaw** 真正解码 CR2 / CR3，按 16bit 管线调色，再导出全尺寸 JPEG/PNG。基于 Kotlin、Jetpack Compose 和 NDK 构建。

- 当前源码：**1.1.1**
- 预编译 APK：**1.1.0**（GitHub Release）
- 系统要求：Android 8.0（API 26）及以上，arm64-v8a / x86_64
- 许可：MIT（应用层代码）+ LibRaw LGPL 2.1 / CDDL 1.0

[下载 APK](https://github.com/shaoCHSpring/android-raw-editor/releases/download/v1.1.0/CanonRawEditor-v1.1.0.apk) · [Release 页面](https://github.com/shaoCHSpring/android-raw-editor/releases/tag/v1.1.0) · [使用文档](docs/USAGE.md) · [构建文档](docs/BUILD.md)

## 这个项目解决什么问题

手机相册和多数修图 App 只能处理 JPEG：RAW 里保留的高光、阴影和色彩信息在导入时就被丢掉了。桌面版 Lightroom/Capture One 能解 RAW，但需要把照片从相机/存储卡拷到电脑，处理完再传回手机，流程重。

这个项目把 RAW 解码放回手机本地：

- **不转存到云**：没有网络权限，解码、调色、导出都在设备上完成。
- **不先转 JPEG**：LibRaw 直接读取传感器数据，内部按 16bit 处理，尽量保留动态范围。
- **不依赖桌面**：从 SD 卡/读卡器导入，手机上完成调整并导出成片。
- **不修改原片**：导入只是复制一份到应用私有目录，原始 RAW 保持不动。

它**不是** Lightroom 替代品：没有图层、蒙版、局部调整、镜头校正、降噪、HDR 合成或批量导出；它专注“单张 RAW 的快速调整与成片导出”。

## 主要功能

- **真 RAW 解码**：LibRaw 0.21.3 静态链接；CR2、CR3 无损、CR3 C-RAW；输出 sRGB、16bit 中间数据。
- **照片库**：一次导入多张；按拍摄日期自动分组；支持自定义分组、批量移动/删除；缩略图自动摆正。
- **调整**：曝光（−4 ~ +4 EV）、对比度、高光、阴影、白色、黑色、色温、色调、自然饱和度、饱和度；双击滑条恢复默认。
- **白平衡手感**：1.1.1 起色温/色调前段更平缓、两端加速，范围约 3300–8800K，并归入「白平衡」区块。
- **RGB 曲线**：点按添加、拖动调整、长按删除；单调三次插值，避免过冲和色阶反转。
- **裁剪与方向**：自由/1:1/4:3/3:2/16:9/3:4/2:3；旋转 90°、水平/垂直翻转；导出时应用真实像素裁剪。
- **实时预览**：半尺寸解码，参数变化约 30ms 合并刷新；RGB 直方图、拍摄信息浮层、解码进度提示。
- **全尺寸导出**：JPEG（质量 60–100，默认 95）或 PNG（8bit RGB 无损）；逐行带处理，降低大图内存峰值。
- **本地设置**：浅色/深色/跟随系统；默认导出格式与质量；照片库统计；完全离线。

## 下载与安装

### 直接安装 APK

1. 从 [v1.1.0 Release](https://github.com/shaoCHSpring/android-raw-editor/releases/tag/v1.1.0) 下载 `CanonRawEditor-v1.1.0.apk`。
2. 在手机上允许“安装未知应用”（仅首次需要）。
3. 打开 APK 安装。已签名，可直接覆盖同签名的旧版本；不同签名需先卸载。

文件信息：

| 项目 | 值 |
| --- | --- |
| 版本 | 1.1.0（versionCode 14） |
| 大小 | 10,132,642 bytes |
| SHA-256 | `a28413a73c949da6d506e5fcc88ed5cf08830a1d4f3c9ad8ec3cde59fda050b2` |
| ABI | arm64-v8a、x86_64 |
| 最低系统 | Android 8.0（API 26） |

ADB 安装：

```bash
adb install CanonRawEditor-v1.1.0.apk
```

> Release 里的 APK 是 **1.1.0**；仓库源码已经是 **1.1.1**（白平衡手感改进）。1.1.1 的 APK 尚未构建/发布，需要时请从源码构建，见 [BUILD.md](docs/BUILD.md)。

## 快速上手

1. 打开应用，进入「照片库」，点右下角 **+**。
2. 选择一张或多张 CR2/CR3；应用复制文件并生成缩略图，按拍摄日期自动分组。
3. 点缩略图进入编辑器，在「调整 / 曲线 / 裁剪」三个标签中修改。
4. 点右上角「导出」，选 JPEG 或 PNG，按全尺寸生成成片。
5. Android 10+ 的成片在系统相册 `Pictures/CanonRawEditor/`；Android 8–9 在应用专属目录（见 [USAGE.md](docs/USAGE.md)）。

注意：

- 照片库保存的是应用内副本；卸载/清除数据会丢失，重要照片请先导出。
- 在照片库删除照片只删应用内副本，不会动你 SD 卡/相册里的原始 RAW。
- 调整参数不会自动保存；返回照片库再打开会恢复默认，需要成片请先导出。

## 输入输出示例

以 EOS R10 拍摄的 `IMG_1234.CR3`（6000×4000）为例：

```text
输入：DCIM/100CANON/IMG_1234.CR3（约 28MB，CR3 无损）
操作：曝光 +0.70EV、高光 −0.30、阴影 +0.20、4:3 裁剪
输出：Pictures/CanonRawEditor/IMG_1234_edited.jpg
      sRGB、8bit JPEG、质量 95、无 EXIF
```

竖拍照片会按相机方向标记自动摆正，输出时宽高互换；Android 8–9 的成片在应用专属目录，路径见 [USAGE.md](docs/USAGE.md)。

## 格式支持

| 输入 | 支持情况 |
| --- | --- |
| CR2 | ✅ |
| CR3（无损） | ✅（机型需在 LibRaw 相机表中） |
| CR3 C-RAW | ✅（CRX 小波，不是 HEVC） |
| CR3 HDR / HEIF | ❌（HEVC，0.21.3 不支持） |
| 其他 RAW（NEF/ARW/DNG 等） | ⚠️ 可尝试，非主要支持范围 |
| JPEG/HEIC/PNG | ❌ 不是 RAW，不会进入照片库 |

相机表覆盖 EOS R / RP / R3 / R5 / R6 / R7 / R10、M6 Mark II、M50 Mark II、1D X Mark III 及更早机型；**不含** R6 Mark II、R8、R50、R100、R5 Mark II、R1 等新机型。完整说明见 [FORMATS.md](docs/FORMATS.md)。

输出为 8bit JPEG 或 8bit PNG，**不支持 16bit PNG/TIFF**，**不写 EXIF**。

### 已知限制

- CR3 的 HDR/HEIF 变体（HEVC）无法解包；2022 年以后的新机型可能不在 LibRaw 0.21.3 相机表中。
- 编辑参数不持久化；返回照片库再打开会恢复默认，请先导出。
- 只提供 8bit 输出；高像素照片全尺寸导出可能内存不足，可改用 JPEG 或先裁剪。
- APK 仅含 64 位 ABI，不支持 32 位手机。

## 从源码构建

需要 JDK 17、Android SDK 35、NDK `27.0.12077973`、CMake 3.22.1：

```bash
./gradlew assembleDebug
# Windows: gradlew.bat assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`。首次构建会编译 LibRaw 的约 91 个 C++ 源文件，耗时取决于机器。

release 构建默认未配置签名；签名、安装和常见构建错误见 [BUILD.md](docs/BUILD.md)。

## 文档

| 文档 | 内容 |
| --- | --- |
| [BUILD.md](docs/BUILD.md) | 环境、Android Studio/命令行构建、release 签名、国内镜像、构建排查 |
| [USAGE.md](docs/USAGE.md) | 导入、照片库、三个编辑标签、导出、设置、输入输出示例 |
| [FORMATS.md](docs/FORMATS.md) | 输入/输出格式、机型覆盖、CR3 HDR/HEIF、其他限制 |
| [ARCHITECTURE.md](docs/ARCHITECTURE.md) | RAW 处理链路、关键实现、设计理由、项目结构 |
| [FAQ.md](docs/FAQ.md) | 兼容性、导入/导出、内存、隐私与数据位置 |
| [CHANGELOG.md](docs/CHANGELOG.md) | 1.1.1 到 1.0.1 的完整版本历史 |

## 隐私

- 应用**没有声明 `INTERNET` 权限**，没有广告/统计/云同步 SDK；RAW 解码与导出全部本地完成。
- `android:allowBackup` 为 `false`，避免系统把照片库纳入云备份。
- 导入的 RAW 副本、缩略图、索引、设置都在应用私有目录；卸载即删除。
- 原始 RAW 不被修改；删除照片库照片只删应用内副本。

## 参与贡献

欢迎 Issue 和 PR。提交前请：

- 说明机型、Android 版本、RAW 文件来源（不要上传包含隐私的原始照片）；
- 构建/运行问题先看 [BUILD.md](docs/BUILD.md) 和 [FAQ.md](docs/FAQ.md)；
- 不要提交 `local.properties`、`.idea/`、签名文件或包含个人路径的日志。

## 开源许可

- 应用层代码（Kotlin / Jetpack Compose、JNI 桥接、CMake 构建脚本等）采用 **MIT License**，完整文本见 [LICENSE](LICENSE)。
- `app/src/main/cpp/LibRaw-0.21.3/` 与 `LibRaw-cmake-master/` 遵循 LibRaw 原始许可：**LGPL 2.1 / CDDL 1.0**。
- 本项目静态链接 LibRaw。再分发 APK 时请遵守 LGPL 关于静态链接的条款（提供可重链接的目标文件/源码，或改为动态链接）。以上不构成法律意见。

---

如果这个项目对你有帮助，欢迎 Star；有问题请提 [Issue](https://github.com/shaoCHSpring/android-raw-editor/issues)。
