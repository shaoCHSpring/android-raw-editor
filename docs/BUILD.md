# 构建、安装与签名

本文是 [README](../README.md) 的详细补充：先说明普通用户如何安装，再说明如何从源码构建、签名和排查构建问题。

## 直接下载 APK

如果只是想安装使用，不需要编译。当前 GitHub Release 提供 **v1.2.0** 的已签名 APK：

- [下载 CanonRawEditor-v1.2.0-build31.apk](https://github.com/shaoCHSpring/android-raw-editor/releases/download/v1.2.0/CanonRawEditor-v1.2.0-build31.apk)
- [Release 页面](https://github.com/shaoCHSpring/android-raw-editor/releases/tag/v1.2.0)

| 项目 | 值 |
| --- | --- |
| 版本 | 1.2.0（versionCode 31） |
| 大小 | 10,608,395 字节（约 10.1 MiB） |
| 系统 | Android 8.0（API 26）及以上 |
| ABI | `arm64-v8a` 真机、`x86_64` 模拟器；不含 32 位 |
| 签名 | APK Signature Scheme v2/v3 |
| APK SHA-256 | `42d0a5358f350bc7461d67b8ab69ad556c1e83365788fb588fd1fde4a643f2a6` |
| 证书 SHA-256 | `F3:54:C4:7D:0B:A8:B9:14:27:C1:D4:B6:74:50:9D:91:40:80:EE:D1:ED:E1:97:17:47:B1:27:BC:57:26:CD:0B` |

> 正式版与 1.1.1 签名一致，可直接覆盖安装。预览版使用独立包名，照片与编辑记录不会自动迁移。

安装：下载后把文件传到手机，用文件管理器打开；首次安装需允许“安装未知应用”。也可以用 ADB：

```bash
adb install -r CanonRawEditor-v1.2.0-build31.apk
```

Windows 上可校验下载：

```powershell
certutil -hashfile CanonRawEditor-v1.2.0-build31.apk SHA256
```

> 后续版本升级必须使用同一签名证书；keystore 不随仓库分发，请自行备份。

## 环境要求

| 项目 | 要求 |
| --- | --- |
| 操作系统 | Windows 10/11、macOS 或 Linux |
| Android Studio | Koala Feature Drop（2024.2.1）或更新（需支持 AGP 8.6.1） |
| JDK | 17 或更高（Android Studio 自带 JBR 即可） |
| Android SDK | Platform 35（compileSdk / targetSdk 35） |
| Android Build Tools | 35.x（由 Android Studio 安装） |
| NDK | `27.0.12077973` |
| CMake | `3.22.1` |
| 设备 | Android 8.0（API 26）及以上，arm64-v8a 真机；x86_64 模拟器也可 |
| 磁盘与网络 | 首次构建约需下载 1–2GB（Gradle、依赖、NDK）；首次编译 5–15 分钟，视机器而定 |

> 仓库不保存签名密钥。若要从源码构建 release 包，请在 `app/build.gradle.kts` 中配置自己的 `signingConfig`；debug 构建可直接安装。

## 从源码构建（Android Studio）

1. **获取源码**：在 GitHub 页面点 **Code → Download ZIP**，或使用 `git clone` 克隆本仓库，然后解压，进入解压后的项目根目录（能看到 `settings.gradle.kts` 的那一层）。
2. **打开项目**：Android Studio → `File → Open` → 选择该根目录。不要打开 `app` 子目录，否则 Gradle 找不到根项目。
3. **等待同步**：首次同步会下载 Gradle 8.9、AGP 8.6.1、依赖和 NDK。若提示安装 **NDK 27.0.12077973** 或 **CMake 3.22.1**，点击安装/接受。
4. **连接手机**：手机开启“开发者选项 → USB 调试”，用数据线连接电脑，并在手机上允许调试授权。
5. **运行**：选择设备，点击工具栏的 ▶ Run。首次构建需要编译 LibRaw（约 91 个 C++ 源文件），请耐心等待；之后的增量构建会快很多。
6. **模拟器**：项目包含 `x86_64` ABI，可以在模拟器运行；但 RAW 解码明显慢于真机，仅建议用来看界面。

## 命令行构建

前置条件：

- 已安装 JDK 17+，`JAVA_HOME` 指向它（或 `java` 在 `PATH` 中）。
- 已安装 Android SDK Platform 35、NDK `27.0.12077973`、CMake `3.22.1`。
- 根目录有 `local.properties`，指向 SDK：

```properties
# Windows 示例
sdk.dir=C:/Users/yourname/AppData/Local/Android/Sdk

# macOS 示例
# sdk.dir=/Users/yourname/Library/Android/sdk
```

`local.properties` 已被 `.gitignore` 忽略，不要提交。

构建 debug APK：

```bat
:: Windows
gradlew.bat assembleDebug
```

```bash
# macOS / Linux
chmod +x gradlew
./gradlew assembleDebug
```

产物：

```text
app/build/outputs/apk/debug/app-debug.apk
```

首次构建会编译 LibRaw 的全部 C++ 源码，通常需要 5–15 分钟；之后只改 Kotlin 代码会快很多。

## 安装构建产物

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

也可以把 `app-debug.apk` 传到手机，用文件管理器点击安装（需要允许“安装未知应用”）。debug APK 使用调试签名，适合个人测试。

## Release 构建与签名

仓库默认没有配置 release 签名，`assembleRelease` 会生成未签名 APK，不能直接安装。自行发布时：

1. 生成 keystore，并在 `app/build.gradle.kts` 中配置 `signingConfig`（不要把 keystore 和密码提交到仓库）。
2. 执行 `gradlew.bat assembleRelease`。
3. 用 `zipalign` 对齐，再用 `apksigner` 签名。
4. 用 `apksigner verify --verbose --print-certs` 校验签名和证书指纹。

> 后续升级必须使用同一签名证书；丢失 keystore 后无法覆盖安装旧版本。

## 国内网络与镜像

仓库默认配置了国内镜像，减少首次同步等待：

- **Gradle 发行包**：`gradle/wrapper/gradle-wrapper.properties` 使用腾讯云镜像。
- **Maven 依赖**：`settings.gradle.kts` 优先使用阿里云镜像。

如果身处海外或镜像不可用，可以按这两个文件里的注释切回 Gradle 官方源和 Google / Maven Central。首次同步下载 NDK 与 CMake 可能较慢，属于正常现象。

## 构建失败排查

### 提示找不到 JDK / SDK / NDK / CMake

- 确认 JDK 17+，`JAVA_HOME` 正确；Android Studio 自带的 JBR 也可以。
- 确认 SDK Platform 35、NDK `27.0.12077973`、CMake `3.22.1` 已安装。
- 确认根目录 `local.properties` 的 `sdk.dir` 指向正确的 Android SDK。
- 先执行 `Build → Clean Project` 再重建；仍失败时附上 `gradlew.bat assembleDebug --stacktrace` 的完整日志。

### CMake 在配置阶段异常退出

先确认项目路径没有特殊字符，清理 `app/.cxx/` 与 `app/build/` 后重试，并查看 `app/.cxx/` 下的 CMake 日志。若使用 Windows，可尝试把项目放到较短的纯 ASCII 路径。

### 首次构建很慢 / 占用大量磁盘

首次构建需要编译 LibRaw 约 91 个 C++ 源文件，并下载 Gradle、AGP、NDK 和 CMake，属于正常现象。后续增量构建会明显加快。

## 相关文档

- [使用方法与输入输出示例](USAGE.md)
- [格式支持与限制](FORMATS.md)
- [常见问题与隐私](FAQ.md)
- [版本历史](CHANGELOG.md)
