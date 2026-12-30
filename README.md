# 清间 · CleanSpace

轻量 Android 存储清理工具，支持扫描临时文件、大文件、重复文件、残留与安装包，手动确认清理。

## 下载与安装

从本仓库的 [Releases](../../releases) 下载 APK。这是面向旧设备的测试构建，并非应用商店正式发布；实际兼容性可能因系统版本而异。

Android 8.0+；只清理获授权的位置，不强行清理其他应用的私有数据。

## 隐私与安全

发布内容不含个人云盘账号、密码、签名私钥、个人书籍或音乐。联网功能仅在你提供账户后使用你的云库。请仅访问有权访问的内容。

## 许可证

本项目公开供用户体验和查看源码；暂未指定额外的代码再分发许可证。第三方依赖遵循各自授权。

---

# 清间 / CleanSpace 1.0.0

Native Android 8+ (API 26), target 34. No internet permission, no external libraries, no background cleaning service. No files are deleted until the user selects items and explicitly confirms. Scans are scoped to a user-granted document tree or authorized shared storage; Android/data and Android/obb plus the companion apps are excluded, with configurable folder exclusions. Duplicates use SHA-256 over complete files, with a protected keeper; destructive operations recheck metadata and, for duplicates, both hashes. APK cleanup, large files, empty folders, suspected uninstalled-app residue, temporary/log files, custom suffixes, app storage stats and system app settings are available. Other apps' private cache cannot be deleted automatically on standard Android.

## Build
Android Gradle plugin 8.7.3 + Android SDK 35, or compile the native sources with Eclipse ECJ 3.38.0 and Android SDK build-tools 34.0.0; aapt2 link, d8 min-api 26, zipalign and apksigner. Use a persistent, private signing keystore for future updates. The signing key and Android SDK are intentionally excluded from this archive.

OfflineTest uses only synthetic temporary files and verifies safe selection, exact duplicate matching and protected paths. No real phone data is included.
