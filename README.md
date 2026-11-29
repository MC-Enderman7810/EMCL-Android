# EMCL Android

EMCL Android 是 EMCL 的 Android 启动器工程：保留 EMCL 的 Jetpack Compose 界面，并借用 PojavLauncher 的 Android Java 运行与 Minecraft 启动内核。

## 当前状态

- EMCL Compose 界面：首页、资源、版本、设置、关于
- Modrinth 模组搜索与下载
- Mojang / BMCLAPI 版本清单
- 客户端 jar、libraries、assets 索引安装
- PojavLauncher 内核已集成到同一 APK
- 点击“启动游戏”进入 Pojav 内核首页

尚未完成：

- EMCL 版本目录与 Pojav profile 的自动映射
- EMCL 账户与 Pojav 账户的自动映射
- 从 EMCL 首页直接调用 Pojav 启动引擎

## 构建

环境：

```text
Android Studio
Android SDK 35
NDK 25.2.9519653
JDK 17+
```

构建：

```text
gradlew.bat :app_pojavlauncher:assembleDebug
```

输出：

```text
app_pojavlauncher/build/outputs/apk/debug/app_pojavlauncher-debug.apk
```

本仓库只包含源码，不包含 APK、构建缓存和本地签名文件。

## 目录

```text
app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/emcl   EMCL Compose 界面与网络层
app_pojavlauncher/src/main/java/net/kdt/pojavlaunch        PojavLauncher 内核
app_pojavlauncher/src/main/cpp                             原 Pojav 原生代码入口（jnI）
jre_lwjgl3glfw                                             Pojav LWJGL 兼容层
forge_installer                                            Forge 安装器
arc_dns_injector                                           DNS 注入
```

## 开源与署名

本项目包含并修改了 PojavLauncher：

- 上游：https://github.com/PojavLauncherTeam/PojavLauncher
- 上游许可证：GNU General Public License v3.0，见根目录 `LICENSE`

由于包含 GPLv3 代码，本仓库整体按 GPLv3 发布。分发 APK 时需要同时提供本仓库对应源码。

EMCL 界面与业务代码：

- DeepSeek Harness
- MC_Enderman7810
- szy

## 链接

- 官网：https://www.emcl.life
- 鸿蒙版下载：https://www.emcl.life/harmony.html
