# 格式支持与已知限制

## 输入格式

| 输入 | 支持情况 |
| --- | --- |
| CR2（佳能单反） | ✅ 支持 |
| CR3 · RAW（无损） | ✅ 支持（机型需在 LibRaw 相机表中） |
| CR3 · C-RAW（压缩） | ✅ 支持（LibRaw 内置 CRX 小波解码；同样要求机型在表中） |
| CR3 · HDR / HEIF 变体 | ❌ 不支持（HEVC 编码，LibRaw 0.21.3 无法解包） |
| 其他相机 RAW（NEF / ARW / RAF / DNG 等） | ⚠️ LibRaw 本身支持，应用入口不限制格式，可自行尝试 |
| JPEG / HEIC / PNG 等普通图片 | ❌ 不是 RAW，无法作为 RAW 解析，不会进入照片库 |

> **C-RAW 不是 HEVC**：它是小波压缩，LibRaw 直接解码；画质略低于无损 RAW，但远好于 JPEG。
>
> **机型覆盖**：当前内置 LibRaw 0.21.3 的相机表覆盖 EOS R / RP / R3 / R5 / R6 / R7 / R10、M6 Mark II、M50 Mark II、1D X Mark III 及更早机型。
> **较新的机型**（如 R6 Mark II、R8、R50、R100、R5 Mark II、R1 等）不在表中，导入或打开会失败并提示不支持；升级 LibRaw 到更新版本才可能解决。
>
> **HDR/HEIF**：部分新机型录制的 CR3 HDR 变体使用 HEVC 编码，LibRaw 0.21.3 不支持；需要先在电脑上转换或导出普通 RAW/JPEG。

## 输出格式

| 格式 | 位深 | 特点 |
| --- | --- | --- |
| JPEG | 8bit | 质量 60–100，默认 95；体积小 |
| PNG | 8bit RGB | 无损压缩；体积通常更大；无 alpha 通道 |

**目前不支持 16bit PNG/TIFF 输出**。虽然内部按 16bit 处理，但最终编码器输出 8bit；这是当前实现的明确限制。

## 其他限制

- **不保留 EXIF**：输出没有拍摄时间、GPS、镜头、相机型号等元数据。
- **固定 sRGB 工作流**：不提供 ICC 色彩管理、软打样或自定义输出色彩空间。
- **编辑记录**仅保存在本机，按照片库条目恢复，不嵌入 RAW，也不生成 XMP。
- **全尺寸导出受内存限制**：高像素照片可能 OOM；可改用 JPEG 或先裁剪。
- **仅 64 位**：APK 只包含 `arm64-v8a` 和 `x86_64`，不支持 32 位 `armeabi-v7a` 手机。
- **Android 8.0–9 的导出目录是应用专属目录**：不在系统相册里，卸载应用会删除，需要用文件管理器或 ADB 取出。
- **不是 Lightroom 替代品**：没有图层、蒙版、局部调整、修复画笔、镜头校正、降噪、锐化、HDR 合成，也没有批量导出。
- **不是无损编辑器**：调整不会写回 RAW，也不会生成 XMP sidecar；只有导出的 JPEG/PNG 才是成片。
- **不是云相册**：照片库是应用私有副本，不会自动同步，也不会出现在系统相册里（只有导出的成片会）。

## 支持的相机（LibRaw 0.21.3 相机表节选）

已确认包含：

- Canon EOS R、RP、R3、R5、R6、R7、R10
- Canon EOS M6 Mark II、M50 / Kiss M、M50 Mark II、M200
- Canon EOS 5D Mark IV、6D Mark II、90D、250D / 200D II、850D
- Canon EOS 1D X Mark III 及更早机型

不包含或未验证：

- Canon EOS R6 Mark II、R8、R50、R100、R5 Mark II、R1
- 其他 2022 年以后发布、尚未进入 LibRaw 0.21.3 相机表的机型

> 相机表随 LibRaw 版本变化；判断某台机器是否支持，最终以实际导入结果和错误提示为准。

## 相关文档

- [使用方法](USAGE.md)
- [常见问题与隐私](FAQ.md)
- [构建、安装与签名](BUILD.md)
