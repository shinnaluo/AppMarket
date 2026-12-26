# AppMarket

基于 **Kotlin Multiplatform** 的现代化跨平台应用商店，支持 **Android** 与 **Desktop (JVM)**。采用 **miuix** 设计语言，拥有流畅优雅的视觉交互，聚合多家主流应用源。

[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.10-blue.svg?logo=kotlin)](https://kotlinlang.org)
[![Compose Multiplatform](https://img.shields.io/badge/Compose%20Multiplatform-1.12.0-blue?logo=jetpackcompose)](https://github.com/JetBrains/compose-multiplatform)
[![miuix](https://img.shields.io/badge/UI-miuix-FF6900.svg)](https://github.com/compose-miuix-ui/miuix)
[![Platform](https://img.shields.io/badge/Platform-Android%20%7C%20Desktop-green.svg)](https://github.com/YuKongA/AppMarket)
[![Android Min SDK](<https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-brightgreen.svg?logo=android>)](https://android.com)
[![JDK](https://img.shields.io/badge/JDK-21-orange.svg?logo=openjdk)](https://openjdk.org)

---

> [!IMPORTANT]
>
> ### 免责与分发来源声明
>
> 1. **零中转服务器**：本应用是一个**纯客户端工具**，本项目**不设立、不运营、不持有任何用于存储、托管或分发第三方应用安装包的服务器**。
> 2. **数据源直连**：应用内展示的所有应用信息、元数据、图标截图、评论以及 APK 安装包 / 增量差分补丁，**全部直接源自对应应用源**。
> 3. **原包与安全**：客户端不对提供的任何应用进行二次打包、注入或篡改；增量更新（差分补丁）均在用户本地与已安装的原版 APK 完成合成。
> 4. **版权与合规**：所有应用、图标、商标等的版权均归各自原厂商/开发者所有。用户需自行判断应用的合法性，并遵守应用源的服务条款与版权规范。

---

## 目录

- [AppMarket](#appmarket)
  - [目录](#目录)
  - [特性概览](#特性概览)
  - [支持的应用源](#支持的应用源)
  - [安装方式与安装器](#安装方式与安装器)
  - [编译与开发](#编译与开发)
    - [环境要求](#环境要求)
    - [常用命令](#常用命令)
      - [Desktop 端](#desktop-端)
      - [Android 端](#android-端)
  - [运行要求](#运行要求)
  - [更新说明](#更新说明)
  - [开源引用](#开源引用)
  - [免责声明]

---

## 特性概览

- **多源聚合与自由定制**：支持独立为「搜索来源」、「更新来源」以及「今日来源」指定不同的商店源，各取所长。
- **纯客户端增量更新**：内置多套差分算法还原引擎，可用时下载补丁包并于本地合成为完整 APK，节省 70%~90% 流量。
- **全场景安装器支持**：支持系统标准 PackageInstaller、Shizuku 免 Root 静默安装、Root 极速静默安装以及第三方安装器交接。
- **纯净体验与结果净化**：
  - **去除推广应用**：自动隐藏搜索结果中的广告推广。
  - **过滤快应用**：一键隐藏免安装快应用结果。
  - **过滤预约应用**：过滤尚未上线的预注册应用。
  - **优化应用名称**：智能裁剪应用名称后携带的营销副标题与推广宣传语。
- **历史版本回退**：接入海量应用历史库，支持按版本追溯并下载历史版本 APK。
- **配置一键迁移**：来源顺序、筛选开关、语言、主题、忽略清单、搜索与更新历史、GitHub 跟踪仓库等设置可整体导出为一份备份文件，换机或重装后整批导入还原（可自选是否带上 GitHub 令牌）。
- **安装包库与下载中心**：已下载的安装包集中管理，可直接安装或批量删除；多任务下载在下载中心统一查看进度，支持暂停、继续、重试与清理。
- **设备指纹与机型模拟**：内置预设及自定义 `MarketProfile`（机型、Android 版本、SDK、分辨率、区域等），解决特定厂商或生态专属应用不可见问题。
- **GitHub 版本追踪**：把 GitHub 仓库当作应用源，可从自己的 Star、他人 Star / 仓库列表或单条链接导入；自动判定 APK / 面具模块 / HA 集成，跟进 Release 资产与版本号，支持忽略某个版本。
- **Fork 跟进与手动打包**：逐仓库比对 fork 与上游的领先 / 落后提交，可一键快进；按仓库类型自动挑选对应的 Actions 工作流手动派发打包，只认本应用派发的那次运行，状态直接回写到列表卡片。
- **一键三路刷新**：软件页右上角刷新图标一次点击并发触发应用更新检测、GitHub 跟踪仓库更新与 Fork 跟进三路检查；各路状态独立、重复点击幂等，子页内下拉刷新入口保持不变。
- **系统生态深度优化**：支持小米 HyperOS 超级岛优化、焦点通知优化等。
- **下载线路与镜像兜底**：GitHub 附件按连通性自动择路，内置镜像探测与失败换线，某条线路死掉不会卡住整次更新。
- **失败原因可读**：网络、鉴权、限流、未找到、校验失败等错误码统一翻译成中文说明；设置内提供崩溃记录与运行日志，便于自查与反馈。
- **多源包名归一**：各第三方源的更新检测与搜索结果统一按小写包名对齐、去重，服务端返回的包名大小写或首尾空格差异不会造成漏报更新、取错版本或重复条目。
- **跨平台一致体验**：基于 Compose Multiplatform 打造，同时支持 Android 移动端与桌面端（Windows / macOS / Linux）。

---

## 支持的应用源

| 应用源                     |    标识     | 搜索 / 详情 | 更新检查 | 增量更新 | 历史版本 |  今日精选   | 真实评论 | 区域切换 | 过滤净化 |
| :------------------------- | :---------: | :---------: | :------: | :------: | :------: | :---------: | :------: | :------: | :------: |
| **小米应用商店** (Xiaomi)  |  `xiaomi`   |     ✅      |    ✅    |    ✅    |    ❌    | ✅ (金米奖) |    ✅    |    —     |    ✅    |
| **vivo 应用商店** (vivo)   |   `vivo`    |     ✅      |    ✅    |    ✅    |    ❌    | ✅ (极光奖) |    ❌    |    —     |    ✅    |
| **OPPO 软件商店** (OPPO)   |   `oppo`    |     ✅      |    ✅    |    ✅    |    ❌    | ✅ (至美奖) |    ✅    |    ✅    |    ✅    |
| **TapTap**                 |  `taptap`   |     ✅      |    ✅    |    ✅    |    ❌    | ✅ (推荐流) |    ❌    |    —     |    —     |
| **华为应用市场** (Huawei)  |  `huawei`   |     ✅      |    ✅    |    ❌    |    ❌    |     ❌      |    ❌    |    —     |    ✅    |
| **荣耀应用市场** (Honor)   |   `honor`   |     ✅      |    ✅    |    ✅    |    ❌    |     ❌      |    ❌    |    —     |    ✅    |
| **三星应用商店** (Samsung) |  `samsung`  |     ✅      |    ✅    |    ❌    |    ❌    |     ❌      |    ❌    |    ✅    |    —     |
| **豌豆荚** (Wandoujia)     | `wandoujia` |     ✅      |   ✅\*   |    ❌    |    ✅    |     ❌      |    ❌    |    —     |    —     |

> _\* 注：豌豆荚无原生批量更新元数据协议，更新检查时目前转发到小米源处理。_

---

## 安装方式与安装器

1. **标准安装 (Standard)**：
   - 调用系统原生 `PackageInstaller` 确认界面。
   - 兼容性最佳，无需任何特殊权限，开箱即用。
2. **Shizuku 静默安装 (Shizuku)**：
   - 借助 [Shizuku](https://shizuku.rikka.app/) 服务在免 Root 情况下获取系统级安装权限。
   - 无需手动点击系统安装弹窗，后台静默无感完成更新与安装。
3. **Root 静默安装 (Root)**：
   - 适用于已获取 Root 权限（KernelSU / Magisk / APatch）的设备。
   - 直接通过底层特权指令高速完成静默安装。
4. **第三方包安装器 (Third-party)**：
   - 支持自定义交接给系统内其他第三方安装器或分发应用处理。

---

## 编译与开发

### 环境要求

- **JDK 21** 或更高版本
- **Android SDK**（编译 Android 客户端需要，`compileSdk = 37`, `minSdk = 26`）
- **Gradle**（推荐使用项目自带的 Gradle Wrapper）

### 常用命令

#### Desktop 端

```bash
# 快速编译检查桌面端与公共共享模块
./gradlew :app:shared:compileKotlinDesktop

# 本地直接运行桌面端客户端
./gradlew :app:desktop:run

# 打包当前操作系统格式的桌面安装包（dmg / deb / msi）
./gradlew :app:desktop:packageDistributionForCurrentOS
```

#### Android 端

```bash
# 编译 Android 共享模块
./gradlew :app:shared:compileAndroidMain

# 构建 Android Debug APK
./gradlew :app:android:assembleDebug

# 构建 Android Release APK
./gradlew :app:android:assembleRelease
```

---

## 运行要求

| 平台        | 最低要求                                   | 推荐配置                                     |
| :---------- | :----------------------------------------- | :------------------------------------------- |
| **Android** | Android 8.0 (API 26) 以上                  | Android 10+，已授权 Shizuku 或具备 Root 权限 |
| **Windows** | Windows 10 x64 / ARM64                     | 安装 JRE/JDK 21+                             |
| **macOS**   | macOS 12 Monterey 以上                     | Apple Silicon (M系列) 或 Intel x86_64        |
| **Linux**   | 主流现代发行版（Ubuntu 20.04+、Fedora 等） | 带有 X11 或 Wayland 环境                     |

---

## 更新说明

**2.10.98（versionCode 355）** —— 手势与检测通知行为修正：

- **上滑不再误切页**：主页签的横向翻页只认「实打实横拖过半页」。列表里上滑本来带一点斜向分量，之前默认策略会照着这点横向速度直接甩到隔壁页，于是在「更新」页上滑偶尔落到「搜索」页还带出键盘；现在甩动本身不再翻页。
- **停稳才切页**：底栏高亮、子页门控、跑马灯改为跟随停稳后的页，半程拖动不会再让界面先跳到隔壁页再跳回来。
- **检测卡片不留残影**：检测结束先撤掉这一轮的进度卡再贴结果卡；结果卡除自动收起外再加一条兜底收起，任何后续进度上报都不会再让「检测完成」永久挂在通知栏里。
- **前台服务会话纠偏**：前台服务启动被系统拦下时不再留下幽灵会话，避免后续检测因「还有别的检测在跑」而不撤通知、不停服务。
- **快进后不再自动复查**：Fork 单条快进 / 一键快进成功后不再延迟 8 秒自动重跑一轮全量检测，结论直接以本地写回为准。

**2.10.97（versionCode 354）** —— 顶部刷新入口统一为三路并发检测：

- **统一刷新图标**：软件页右上角原先按子页切换的「检查更新 / 刷新 / 取消检查」文字按钮，统一为灰色刷新图标；点击一次并发执行应用更新检测、GitHub 跟踪仓库更新、Fork 跟进三路检查，各路状态互不干扰。
- **并发与幂等**：三路 ViewModel 重入安全——更新检测先取消在途任务再重启，GitHub 与 Fork 检测在忙态直接返回；重复点击不会产生重复并发。
- **图标资源**：刷新矢量取自 miuix 内置图标库，不依赖额外自定义 drawable。

**2.10.96（versionCode 353）** —— 备份覆盖与镜像导入增强：

- **完整配置备份**：备份覆盖身份标识等设置项，导入按键存在性容错，旧备份不会把新设置清空。
- **镜像批量导入**：支持批量导入下载镜像线路；应用详情页 Toast 标签与操作结果对应。

**2.10.95（versionCode 352）** —— 安装链路状态与错误文案收口：

- **安装失败状态双写**：安装失败状态在仓储层与界面层保持一致镜像，不会两侧分叉。
- **友好错误文案**：检查 / 安装失败走统一错误码翻译，界面不再直接暴露机器码。
- **安装器设置状态合并**：安装器设置 ViewModel 状态合并，避免多来源状态不一致。

**2.10.94（versionCode 351）** —— 搜索来源排序独立成页：

- **来源排序独立页**：搜索来源顺序调整从设置内嵌项改为独立跳转页面，与其他来源配置分区展示。

**2.10.93（versionCode 350）** —— 以一致性收口为主，集中在「本地包名 ↔ 商店返回包名」的关联口径与错误提示可读性：

- **更新检测包名归一**：OPPO、vivo、豌豆荚三条更新链路不再用原值做大小写敏感匹配。服务端返回 `COM.Example.App`、带首尾空格等写法时，会与本机已装包正确关联，不再静默漏报更新；同包名多写法分列时也能取到全局最高版本，并合并为一条展示。
- **搜索结果去重**：豌豆荚搜索流按小写包名去重，同包名在广告位与自然位重复出现时只保留首条，对齐华为 / OPPO / vivo / TapTap 的既有口径。
- **错误提示可读**：设置页「检查更新」失败不再直接显示 `net_dns|api.github.com` 之类的机器码，统一走错误码翻译；GitHub 各列表页沿用同一套文案。
- **GitHub 跟踪回显**：搜索页对已跟踪仓库正确显示「已加入更新跟踪」，冷启动或重进页面不再显示成未跟踪并误报「加入跟踪失败」。
- **并发与取消**：备份导入补齐 busy 互斥，两次导入不会互相覆盖；搜索跨源探测在切源 / 清空时取消在途探测，并校验回写来源，旧结果不会串到新来源。

---

## 开源引用

- [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform) - JetBrains 推出的声明式跨平台 UI 框架
- [miuix](https://github.com/compose-miuix-ui/miuix) - 遵循 MIUI / HyperOS 设计风格的 Compose Multiplatform UI 库
- [Ktor](https://github.com/ktorio/ktor) - 现代化异步多平台 HTTP 客户端
- [Koin](https://github.com/InsertKoinIO/koin) - 轻量级依赖注入框架
- [Coil](https://github.com/coil-kt/coil) - Kotlin Multiplatform 异步图片加载库
- [Shizuku](https://github.com/RikkaApps/Shizuku) - Android 系统级 API 免 Root 调用框架
- [HiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass) - Android 非公开 API 限制绕过方案
- [HDiffPatch](https://github.com/sisong/HDiffPatch) - 高性能差分与补丁还原库
- [HyperNotification](https://github.com/xzakota/HyperNotification) - 小米澎湃焦点通知与超级岛适配支持

---

## 免责声明

1. **用途限制**：本项目仅供技术研究学习及交流使用，严禁用于任何商业用途或非法牟利行为。
2. **商标与版权**：文中提及的 Xiaomi、vivo、OPPO、Honor、Huawei、Samsung、TapTap、豌豆荚等商标及产品名称，其商标权与著作权均归其合法所有者所有。
