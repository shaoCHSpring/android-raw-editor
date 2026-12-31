<p align="center">
  <img src="docs/media/icon.png" width="96" alt="蓝绿色光圈图标">
</p>
<h1 align="center">RAW 编辑器 · CanonRawEditor</h1>
<p align="center">在 Android 手机上导入多品牌 RAW，离线调色，随时接着修。</p>
<p align="center">
  <a href="https://github.com/shaoCHSpring/android-raw-editor/releases/download/v1.2.0/CanonRawEditor-v1.2.0-build31.apk">下载 v1.2.0 APK</a> ·
  <a href="docs/USAGE.md">使用指南</a> ·
  <a href="docs/FORMATS.md">相机与格式</a> ·
  <a href="docs/BUILD.md">从源码构建</a> ·
  <a href="docs/CHANGELOG.md">版本记录</a>
</p>

<p align="center">
  <img src="docs/media/cover.png" width="380" alt="从原片，到作品。白平衡、RGB 曲线与自由裁剪">
</p>

## 从相机到手机

1. **导入**　连接读卡器，在照片库点「导入照片」，可混选 CR2、CR3、NEF、ARW、RAF、DNG 等原片。应用复制原片并按拍摄日期分组。
2. **调整**　在「光效」调整曝光和阴影，在「色彩」调整白平衡。双击参数名可单独复位。还可以编辑 RGB 曲线、裁剪、旋转和翻转。
3. **继续编辑**　直接返回照片库即可。每张照片单独保存最后一组参数，切换照片、移动分组或重启应用后，打开同一条记录就能接着调。点「⋮ → 重置全部调整」会清除这张照片的调整。
4. **批量调色**　在编辑器点「⋮ → 复制参数」，回到照片库长按多选，再点「更多 → 粘贴参数」。默认保留每张照片各自的构图。

5. **导出**　选择 JPEG（质量 60–100）或无损 PNG。可指定长边像素、文件名和文字水印，批量导出会自动编号。Android 10 及以上可在相册的 `Pictures/CanonRawEditor` 目录找到成片。

> **v1.2.0 · Build 31** [查看发布说明](https://github.com/shaoCHSpring/android-raw-editor/releases/tag/v1.2.0) · [完整更新记录](docs/CHANGELOG.md)

## 主要功能

| 场景 | 功能 |
| --- | --- |
| 读卡器选片 | 直接浏览存储卡，上滑保留、下滑淘汰，按星级导入，识别连拍和重复照片 |
| 照片库 | 输入文件名、相机或镜头搜索，在「整理」中查重、恢复已删除照片 |
| 调色 | 自动曝光与调色、白平衡吸管、HSL、三向色轮、RGB 曲线、锐化与降噪 |
| 局部调整 | 线性渐变、径向渐变、画笔、颜色和亮度范围蒙版，支持相加、相减、相交 |
| 构图 | 自由裁剪、自动水平、透视与镜头畸变校正 |
| 编辑 | 长按对比、点数值输入、历史回溯、横屏布局、预设交换和批量套用 |
| 成片 | 全屏预览、摄影边框、五色色卡、拼图、签名水印、调色回放视频和后台批量导出 |

## 支持范围

| 项目 | 说明 |
| --- | --- |
| 系统 | Android 8.0 及以上，arm64-v8a 或 x86_64 |
| 解码 | LibRaw 0.22.3，机型支持情况见[兼容列表](docs/FORMATS.md)。CR3 中的 HDR / HEIF 变体暂不支持 |
| 调色 | 16 位 RGB 中间数据，半尺寸预览，直方图与拍摄信息可隐藏 |
| 输出 | 8 位 JPEG 或 PNG，可保留 EXIF 拍摄信息。高像素照片导出受设备可用内存限制 |
| 隐私 | 无联网权限，无广告和统计 SDK，原始文件保持不变 |

**照片与编辑记录仅保存在本机。** 移入回收站的照片可以恢复，永久删除会移除库内副本和调整记录。卸载或清除应用数据会移除整个照片库，请另行保管原片并导出重要成片。

## 本地构建

使用 JDK 17、Android SDK 35、NDK 27.0.12077973 和 CMake 3.22.1。在 Android Studio 打开项目，或配置好 SDK 后在项目根目录执行以下命令。Windows 下建议使用纯英文路径。

```powershell
.\gradlew.bat assembleDebug
```

产物位于 `app/build/outputs/apk/debug/app-debug.apk`。详见[构建指南](docs/BUILD.md)和[处理流程](docs/ARCHITECTURE.md)。

## 反馈与分享

遇到问题请先查看[常见问题](docs/FAQ.md)。提交 [Issue](https://github.com/shaoCHSpring/android-raw-editor/issues) 时请附应用版本、设备型号、相机型号和复现步骤，避免上传含个人信息的原片。

[透明图标](docs/media/icon.png) · [方形分享图](docs/media/share.png) · [光影海报](docs/media/cover.png) · [功能介绍图](docs/media/features.png)（界面示意）

## 许可

应用层代码采用 [MIT](LICENSE)。随源码包含的 LibRaw 及相关构建脚本保留上游许可（LGPL 2.1 / CDDL 1.0）。本项目静态链接 LibRaw，重新分发前请查阅相应许可和源码中的版权声明。
