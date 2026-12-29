<div align="center">

# BiliTV Native

**面向 Android TV 与 Android 平板的原生哔哩哔哩客户端（非官方）**

基于 Kotlin、Jetpack Compose、Compose for TV 与 Media3 打造的大屏观影体验：播放稳定、遥控器焦点可控、弹幕流畅、平板触控顺手。

[![Latest Release](https://img.shields.io/github/v/release/mmyy1793890844/bilitv-native?style=flat-square&label=release)](https://github.com/mmyy1793890844/bilitv-native/releases/latest)
[![License](https://img.shields.io/github/license/mmyy1793890844/bilitv-native?style=flat-square)](LICENSE)
![Platform](https://img.shields.io/badge/platform-Android%20TV%20%7C%20Tablet-3DDC84?style=flat-square&logo=android&logoColor=white)
![Android](https://img.shields.io/badge/Android-6.0%2B%20(API%2023)-3DDC84?style=flat-square&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.3-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)
![Media3](https://img.shields.io/badge/Media3-1.10-000000?style=flat-square)

[下载最新版本](https://github.com/mmyy1793890844/bilitv-native/releases/latest) · [查看源码分支](https://github.com/mmyy1793890844/bilitv-native/tree/source) · [问题反馈](https://github.com/mmyy1793890844/bilitv-native/issues)

</div>

---

## 项目简介

**BiliTV Native** 是一个面向 Android TV 与 Android 平板的原生哔哩哔哩客户端（非官方），采用 **Kotlin + Jetpack Compose + Compose for TV + Media3 ExoPlayer** 构建，包名 `com.kirin.bilitv`。

项目最初以电视遥控器交互为核心，随后扩展了完整的平板触控界面，并完成渐进式 MVVM 重构。TV 与平板共享 Repository、ViewModel、播放器与业务模型，导航外壳、视频网格、搜索入口和播放器控制层则根据设备形态与输入方式分别适配，两端互不干扰。

我们关注的不是做一个简单套壳，而是在大屏设备上平衡几件真正影响体验的事：

- **播放稳定**：Media3 硬解优先、DASH 流媒体、清晰度与解码器偏好、断点续播。
- **遥控器焦点可控**：确定性的 D-pad 焦点路径、跨行滚动、返回来源卡片的焦点恢复。
- **弹幕性能**：使用字节跳动 DanmakuRenderEngine 原生渲染，不把高频弹幕做成 Compose 节点。
- **平板触控效率**：独立顶部导航、2/3/4 列自适应网格、下拉刷新与完整手势控制。
- **大屏视觉质感**：4 套主题、3 档视觉性能模式、Android 13+ 液态玻璃控件。
- **安全与可维护**：Keystore AES-256-GCM 凭据加密、统一日志、JVM 单元测试、应用内签名校验更新。

> 当前 Release 版本：**v1.3.33**（versionCode 251）。完整历史版本与更新说明见 [Releases](https://github.com/mmyy1793890844/bilitv-native/releases)。

## 界面预览

> 以下截图主要展示 TV / 遥控器界面。平板会自动切换为顶部导航、Touch 网格、系统搜索输入框和触控播放器控制层。

<table>
  <tr>
    <td align="center"><img src="https://github.com/user-attachments/assets/dd043188-5cb2-422b-8905-320ddac69473" alt="BiliTV Native 界面截图 1" width="100%" /></td>
    <td align="center"><img src="https://github.com/user-attachments/assets/9ecc0460-011f-4618-880c-46b7ecb368c8" alt="BiliTV Native 界面截图 2" width="100%" /></td>
  </tr>
  <tr>
    <td align="center"><img src="https://github.com/user-attachments/assets/8bc33ebd-013f-4041-b64b-2e377ee685ee" alt="BiliTV Native 界面截图 3" width="100%" /></td>
    <td align="center"><img src="https://github.com/user-attachments/assets/e2af9862-f306-413b-bf07-0b8a5e8686c8" alt="BiliTV Native 界面截图 4" width="100%" /></td>
  </tr>
  <tr>
    <td align="center"><img src="https://github.com/user-attachments/assets/758dd11d-4c6f-485a-ac15-a3b0811ee122" alt="BiliTV Native 界面截图 5" width="100%" /></td>
    <td align="center"><img src="https://github.com/user-attachments/assets/2b9832f6-948b-4bbf-a14e-bddd7679b388" alt="BiliTV Native 界面截图 6" width="100%" /></td>
  </tr>
  <tr>
    <td align="center" colspan="2"><img src="https://github.com/user-attachments/assets/1589bc8c-6427-43b7-9f56-3e963f6486fb" alt="BiliTV Native 界面截图 7" width="85%" /></td>
  </tr>
</table>

## 功能特性

### 内容浏览与账号

- **首页推荐**：推荐、热门与分区内容流；首页分区可自由显示/隐藏（至少保留一个）。
- **精选**：沉浸式内嵌播放的信息流，上下切换视频、长按菜单换一批、久置自动换一批；支持「重播本条 / 自动播下一条 / 手动确认播下一条」。
- **频道分区**：动画、番剧、国创、音乐、舞蹈、游戏、知识、科技、运动、汽车、生活、美食、动物、鬼畜、时尚、娱乐、影视、电影、电视剧、纪录片、综艺等分区内容。
- **PGC 影视**：番剧、国创、漫剧、短剧、电影、电视剧、纪录片、综艺专区；支持多版本影片选择、多季与分集切换；大会员影片支持高画质（最高 4K），未购买影片支持试看与提示。
- **搜索**：TV 软键盘与平板系统输入框双路径；搜索建议、搜索历史、结果排序（综合 / 最多播放 / 最新发布 / 最多弹幕）与流式分页。
- **动态与历史**：关注 UP 主动态、观看历史、默认收藏夹合并展示；播放进度自动保存并支持续播。
- **直播**：直播首页（关注主播 / 推荐主播 / 分区）、房间号直输、直播播放、清晰度切换与直播弹幕。
- **账号**：TV 二维码扫码登录，账号资料卡、大会员标识与退出登录；敏感会话字段本地加密存储。

### 播放器与弹幕

- **Media3 ExoPlayer**：系统硬解优先，保留 SurfaceView 路径；依赖 HLS / DASH，支持在线点播与直播。
- **画质与解码**：默认画质可选 最高 / 1080P / 720P / 480P；解码器自动按 **AV1 → H.265 → H.264** 优先，也可手动指定当前设备支持的编码。
- **播放控制**：倍速 0.5× / 0.75× / 1.0× / 1.25× / 1.5× / 2.0×；快进预览雪碧图；退出播放二次确认。
- **原生弹幕**：DanmakuRenderEngine 原生渲染，弹幕 XML 后台解码解析；支持弹幕开关、透明度、字号、占屏比（满屏 / 3/4 / 半屏 / 1/6 / 1/4）、速度、顶部与底部弹幕。
- **空降助手**：自动跳过视频中的广告与赞助片段，并在进度条上标出跳过范围。
- **智能连播**：智能连播 / 列表循环 / 单集循环 / 播完停止；可选「片尾自动播放提示」倒计时（可取消或立即播放）；支持自动播放下一 P、自动播放相关推荐、播完自动退出播放。
- **播放面板**：右侧设置、选集、UP 主更多视频、相关推荐、评论面板；支持 UP 主关注与取关确认。
- **视频互动**：点赞、投币、收藏与一键三连，支持取消/撤销，取消收藏自动定位稿件所在收藏夹。
- **其他细节**：播放界面右上角时钟、底部迷你进度条可单独开关；进入/退出播放与来源卡片之间的共享元素过渡动画。

### 大屏交互：TV 与平板双端

应用综合设备形态、TV `uiMode`、触摸屏与输入方式生成 `InteractionProfile`，自动选择 Remote 或 Touch 交互路径。

**TV / 遥控器**

- 左侧电视导航栏、D-pad 确定性焦点移动、跨行滚动与焦点记忆。
- 从侧栏进入内容区、从播放器返回来源卡片等焦点恢复。
- TV 专用播放器控制栏、遥控器面板与退出确认。

**平板 / 触控**

- 独立顶部导航栏，不渲染 TV 左侧栏；视频网格按宽度自适应 2 / 3 / 4 列。
- 触底分页、下拉刷新、系统搜索输入框与可触摸的历史 / 建议 / 排序界面。
- 播放器单击显隐控制、双击播放/暂停、长按临时 2× 速、横滑快进/后退、左右区域亮度/音量调节、可拖动进度条与触摸侧栏面板。

### 界面与视觉

- **4 套主页主题**：默认粉、深黑、高级灰、蓝灰。
- **3 档视觉性能模式**：
  - **流畅**：面向低配电视与平板，关闭重动画、流光、阴影、封面预取与图片内存缓存，缩略图使用较低尺寸与 RGB_565。
  - **标准**：默认推荐档，保留主题色、仿玻璃表面、轻缩放、边框、文字过渡、封面轻提亮和平滑滚动。
  - **高级**：手动开启的高视觉档，提供更强玻璃氛围、环境高光、高质量缩略图、流光、液态玻璃感边缘与卡片上浮。
- **液态玻璃控件**：Android 13 及以上 + 高级档可开启实验性液态玻璃控件；不支持时自动回落到自绘半透明玻璃、边框与高光。
- **播放器独立配色**：播放器不跟随主页主题，避免主题化影响播放性能与兼容性。
- 主页、搜索、动态、历史、设置、侧边栏与标签栏统一主题化；支持共享元素过渡、封面预取与焦点恢复。

### 应用内更新与安全

- **三级更新源**：NAS 主源 → gh-proxy 国内加速 → GitHub Release 备用源；每个源独立短超时并显示失败原因。
- **严格校验**：安装前校验 `SHA-256`、包名、版本号、`minSdk` 与签名一致，校验不通过绝不安装；覆盖安装保留登录、历史、进度与设置。
- **凭据加密**：`SessionStore` 的 SESSDATA / bili_jct / buvid3 / buvid4 使用 Android Keystore AES-256-GCM 加密落盘（`enc:v1:` 前缀），旧明文 key 自动迁移；Keystore 异常时平滑回退，不丢登录态。
- **日志规范**：业务日志统一走 `BiliLog`，Release 包静默；`NoTemporaryDiagnosticsTest` 防止临时诊断开关与直接 `android.util.Log` 回流生产源码。
- **JVM 回归测试**：19 个测试类、69 条单元测试，覆盖搜索分页、焦点恢复、控件自动隐藏、凭据编解码与日志卫生等关键路径。
- **Android TV 启动器支持**：提供 TV launcher 图标与 TV 横幅。

## 下载与安装

### 系统要求

| 项目 | 要求 |
| --- | --- |
| 系统版本 | Android 6.0（API 23）及以上 |
| 设备形态 | Android TV / 电视盒子、Android 平板 |
| 安装包 ABI | `armeabi-v7a`（当前发布版仅启用 32 位 ABI） |
| 应用包名 | `com.kirin.bilitv` |
| 最新版本 | v1.3.33（versionCode 251） |

### 获取安装包

前往 [**Releases**](https://github.com/mmyy1793890844/bilitv-native/releases/latest) 下载最新 APK。每个版本同时提供：

- `bilitv-native-<version>.apk`：可安装的 Release 签名包（已开启 R8、资源裁剪与语言资源过滤）。
- `update.json`：应用内更新元数据，格式见下方「应用内更新」。

### 安装方式

**U 盘 / 电视文件管理器安装**

1. 将 APK 复制到 U 盘并接入电视或平板。
2. 在文件管理器中打开 APK；首次安装需按系统提示允许「安装未知来源应用」。
3. 若已安装旧版本，直接覆盖安装即可保留登录、历史、进度与设置（前提：使用同一签名证书，且 `versionCode` 更高）。

**ADB 安装（可选）**

```bash
adb install -r bilitv-native-1.3.33.apk
```

### 首次使用

1. 启动应用后进入「我的」或登录入口，使用哔哩哔哩手机客户端扫码登录。
2. 登录成功后即可使用动态、历史、收藏、点赞 / 投币 / 收藏 / 一键三连、直播关注等账号功能。
3. 未登录也可浏览推荐、热门、分区、搜索、精选与直播公开内容。

## 应用内更新

应用内「检查更新」按 **NAS 主源 → gh-proxy 加速 → GitHub 原站** 的顺序获取 `update.json`，并在下载后校验安装包。

- 更新入口：`https://github.com/mmyy1793890844/bilitv-native/releases/latest/download/update.json`
- 更新文件需与 APK 一起上传到同一个 GitHub Release，且 `update.json` 为 **UTF-8（无 BOM）**。

`update.json` 字段说明（以下为 v1.3.33 实际内容）：

```json
{
  "schema": 1,
  "packageName": "com.kirin.bilitv",
  "versionCode": 251,
  "versionName": "1.3.33",
  "minSdk": 23,
  "tag": "v1.3.33",
  "notes": "更新说明文字",
  "apk": {
    "name": "bilitv-native-1.3.33.apk",
    "size": 3893823,
    "sha256": "436a812cc1af07c56e81ef668b771dacb04c5fa2822c8510c344489ab9d7402e"
  }
}
```

| 字段 | 说明 |
| --- | --- |
| `schema` | 更新协议版本，当前固定为 `1` |
| `packageName` | 必须为 `com.kirin.bilitv` |
| `versionCode` / `versionName` | 新版本版本号；`versionCode` 必须大于当前安装版本 |
| `minSdk` | 新版本最低 Android API；高于当前系统时停止更新并提示 |
| `tag` | GitHub Release 的 tag（通常为 `v<versionName>`） |
| `notes` | 更新说明，展示在更新弹窗内 |
| `apk.name` | Release 中 APK 资产文件名 |
| `apk.size` | APK 字节数 |
| `apk.sha256` | APK 的 SHA-256（小写十六进制 64 位） |

校验规则：下载完成后依次校验文件大小、SHA-256、APK 包名、`versionCode`、`minSdk` 与签名证书；全部通过才拉起系统安装器，否则拒绝安装并提示原因。

## 技术架构

### 整体设计

项目采用**渐进式 MVVM**，不为形式强行把所有状态塞入 ViewModel：

- `RecommendViewModel`、`SearchViewModel`、`DynamicFeedViewModel`、`HistoryFeedViewModel` 负责页面加载、刷新、分页、筛选与可恢复业务状态。
- `PlaybackSessionViewModel` 通过 `SavedStateHandle` 保存 `PlaybackRequest`，Activity 重建后可恢复播放会话。
- `AppShellNavigationViewModel` 管理应用级目的地、访问状态与播放来源卡片信息。
- Repository 负责网络、播放信息、进度、评论与账号数据；DataStore 负责设置、会话、搜索历史与本地播放进度。
- TV 焦点请求、LazyGrid/LazyColumn 滚动、Touch 手势、`ExoPlayer`、`PlayerView`、`SurfaceView`、WakeLock 与高频播放位置保留在 UI runtime。

播放器与搜索 UI 按职责拆分：

- **播放器**：`PlayerScreen.kt`（入口与播放会话）、`PlayerOverlay.kt`（TV / 共享控制浮层）、`PlayerTouchOverlay.kt`（触摸控制层）、`PlayerPanelsOverlay.kt`（选集 / UP 主 / 相关 / 评论 / 设置侧栏）、`PlayerTouchControls.kt`（手势与亮度反馈）、`PlayerCompletionOverlay.kt`（片尾提示）、`PlayerDashMediaItem.kt`（DASH 清单构建）、`PlayerControlsAutoHidePolicy.kt`（控件自动隐藏策略）。
- **搜索**：`SearchScreen.kt`、`V3SearchScreen.kt`（TV 首页、键盘弹层与结果页）、`SearchFocusPolicy.kt`、`SearchPaginationPolicy.kt`、`core/network/SearchPagePolicy.kt`。
- **工程约束**：未引入 Room、Koin 或 Compose Navigation，使用显式 `AppContainer`、Repository、Flow、DataStore 与轻量 ViewModel，避免不必要的框架复杂度。

### 技术栈

| 名称 | 用途 |
| --- | --- |
| [Kotlin](https://kotlinlang.org/) 2.3 | 主要开发语言 |
| [Gradle](https://gradle.org/) / AGP 9.2 | 构建系统 |
| [AndroidX / Jetpack](https://developer.android.com/jetpack/androidx) | Activity、Lifecycle、ViewModel、SavedStateHandle、DataStore |
| [Jetpack Compose](https://developer.android.com/develop/ui/compose) BOM 2026.05 | 声明式 UI |
| [Compose for TV](https://developer.android.com/develop/ui/compose/tv) | TV UI 与遥控器焦点基础能力 |
| [Media3](https://developer.android.com/media/media3) 1.10 | ExoPlayer 播放器与 DASH / HLS 播放 |
| [OkHttp](https://square.github.io/okhttp/) 4.12 | HTTP、WebSocket、Brotli 与播放数据源 |
| [Coil](https://coil-kt.github.io/coil/) 2.7 | 图片加载与缓存 |
| [Kotlin Coroutines](https://github.com/Kotlin/kotlinx.coroutines) / [Serialization](https://github.com/Kotlin/kotlinx.serialization) | 异步任务与 JSON 解析 |
| [DanmakuRenderEngine](https://github.com/bytedance/DanmakuRenderEngine) | 原生高性能弹幕渲染 |
| [AndroidLiquidGlass / Backdrop](https://github.com/Kyant0/AndroidLiquidGlass) | Android 13+ 实验液态玻璃控件 |
| [ZXing](https://github.com/zxing/zxing) | 二维码生成（登录 / 项目地址） |

第三方库遵循各自许可证。

### 源码目录

| 路径 | 说明 |
| --- | --- |
| `app/` | Android 应用模块；`java/com/kirin/bilitv/` 为业务源码，`src/test/` 为 JVM 单元测试 |
| `core/` | 应用内共享层：`network`、`player`、`pgc`、`live`、`social`、`auth`、`settings`、`update` 等 Repository 与业务模块 |
| `ui/` | 纯 Compose 界面层：`shell`、`home`、`search`、`featured`、`feed`、`history`、`live`、`settings`、`player`、`theme`、`glass`、`transition` 等 |
| `docs` / 根目录文档 | `AGENTS.md`、`DEVELOPMENT_PLAN.md`、`DEVELOPMENT_PROGRESS.md` 等开发约束与阶段记录 |

> 源码位于 [`source` 分支](https://github.com/mmyy1793890844/bilitv-native/tree/source)，`main` 分支用于项目主页与更新说明。

## 构建指南

### 构建环境

- JDK 17
- Android SDK 36（`compileSdk = 36`，`targetSdk = 36`，`minSdk = 23`）
- Gradle Wrapper（随源码提供）

### Debug 构建

```powershell
.\gradlew.bat :app:assembleDebug
```

### Release 构建

```powershell
.\build-release.bat
```

默认构建当前发布 ABI `armeabi-v7a`，APK 输出路径：

```text
%USERPROFILE%\.gradle\bilitv-native-build\release-apks\BiliTVNative-armeabi-v7a-release.apk
```

> 当前发布只启用 `armeabi-v7a`；如需 `arm64-v8a`，需要先把 `arm64-v8a` 加入 `app/build.gradle.kts` 的 `releaseAbis`，并确认全部原生 so 具备 64 位产物。显式传入未启用的 ABI 会直接给出提示并退出。
>
> Release 已启用 R8、资源裁剪、语言资源过滤与保守 Baseline Profile。

### 发布签名

发布签名从仓库外的 `签名密钥/keystore.properties` 读取，也可用环境变量 `BILITV_KEYSTORE_PROPERTIES` 指定其他位置。当前发布证书 SHA-256 指纹为：

```text
4D:3B:EF:FB:42:85:64:87:0E:A8:DC:DD:41:C1:A2:B6:42:2F:18:D1:48:8E:9B:20:D1:D4:7C:5D:01:3B:CF:E5
```

该证书与 1.3.33 及更早安装包一致，因此后续版本可以继续覆盖安装并保留登录、历史、进度与设置。**发布密钥与证书不可重新生成**：一旦更换，已安装用户将无法通过应用内更新覆盖安装，只能卸载重装并丢失本地数据。

### 测试

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

## 版本说明

### 最新版本 v1.3.33（versionCode 251）

- 移除「焦点自动确认」「切换时自动刷新」「简繁转换」设置项并只保留简体中文。
- 顶部标签焦点移动不再自动切页，按确认键才切换。
- 修复搜索关键词（如 `AI`）误判提前到底只显示少量结果。
- 修复搜索、片单、收藏点击「加载更多」后焦点丢失。
- 保留 TV / 平板双端、直播与弹幕等功能。

### 近期版本

| 版本 | 主要内容 |
| --- | --- |
| [v1.3.33](https://github.com/mmyy1793890844/bilitv-native/releases/tag/v1.3.33) | 交互精简与搜索 / 焦点问题修复 |
| [v1.2.3](https://github.com/mmyy1793890844/bilitv-native/releases/tag/v1.2.3) | 修复影视 / 番剧 PGC 播放 -404；大会员影片最高 4K；未购影片试看提示 |
| [v1.2.2](https://github.com/mmyy1793890844/bilitv-native/releases/tag/v1.2.2) | 搜索与观看历史兼容电影 / 番剧（PGC）媒体库条目 |
| [v1.1.6](https://github.com/mmyy1793890844/bilitv-native/releases/tag/v1.1.6) | 直播弹幕消息格式修复；弹幕上限提升至 6 万条并分时间窗投喂；精选自动/手动换一批 |
| [v1.1.0](https://github.com/mmyy1793890844/bilitv-native/releases/tag/v1.1.0) | 大屏双端交互、主题与性能档位、搜索与播放器重构 |

更多版本请查看 [Releases](https://github.com/mmyy1793890844/bilitv-native/releases)。

## 常见问题

<details>
<summary><b>安装时提示「解析包错误」或无法安装？</b></summary>

请确认设备为 Android 6.0 及以上，且下载的 APK 完整（可校验 `update.json` 中的 SHA-256）。当前发布包为 `armeabi-v7a`，极少数仅支持 64 位 ABI 的设备可能无法安装；可尝试使用同版本 `arm64-v8a` 构建（需自行编译）。
</details>

<details>
<summary><b>登录二维码在哪里扫描？</b></summary>

在电视上打开登录页会显示二维码，使用手机哔哩哔哩客户端扫码确认即可。登录后如更换设备或清理应用数据，需要重新扫码。
</details>

<details>
<summary><b>应用内更新提示「安装包校验未通过」？</b></summary>

请检查网络是否被劫持或更新源是否返回了错误页面。应用会校验文件大小、SHA-256、包名、版本号、`minSdk` 与签名，任意一项不一致即拒绝安装；也可前往 GitHub Releases 手动下载覆盖安装。
</details>

<details>
<summary><b>为什么播放器配色与主页主题不一致？</b></summary>

播放器使用独立稳定配色，避免主题化带来额外性能开销和兼容性问题；主页主题仅作用于主页、搜索、动态、历史、设置、侧边栏与标签栏。
</details>

<details>
<summary><b>如何清理缓存？会删除登录和观看进度吗？</b></summary>

在「设置 → 清除缓存」中可清理封面图片与临时文件，不会删除登录状态、应用设置和播放进度。
</details>

## 免责声明

本项目不是哔哩哔哩官方项目，也不与哔哩哔哩或相关公司存在任何官方关联。「哔哩哔哩」「Bilibili」等名称、商标与内容版权归其权利人所有。

本项目仅作为个人学习、研究和自用大屏客户端的技术实现参考，不提供、不存储、不分发任何音视频内容。使用者应遵守所在地法律法规与平台服务条款，并自行承担账号、接口、播放兼容性与后续维护风险。

## License

本项目代码使用 **MIT License**，详见 [LICENSE](LICENSE)。源码位于 [`source` 分支](https://github.com/mmyy1793890844/bilitv-native/tree/source)。

---

<div align="center">
  <sub>Built with Kotlin · Jetpack Compose · Compose for TV · Media3</sub>
</div>