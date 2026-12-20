# Kusic Android 音乐播放器（v1.0）架构与详细开发设计文档

> **目标平台**：Android 8.0+（`minSdk = 26`, `targetSdk = 35`, `compileSdk = 35`）
> **技术栈**：Kotlin 2.0 + Jetpack Compose（Material 3）+ AndroidX Media3（ExoPlayer + MediaSessionService）+ OkHttp + Kotlinx Serialization
> **音源范围**：仅支持网易云音乐后端（参考 `PureTune-main/CloudLitePlayer` 的网易云协议与业务编排）
> **研发与构建环境**：阿里云 Ubuntu 22.04 编写与校验代码（LLM 协作） + GitHub Actions 自动编译 APK

---

## 1. 项目目标与 v1.0 范围边界

### 1.1 v1.0 必须实现的功能（MVP 闭环）

| 模块 | v1.0 核心能力 | 参考来源（PureTune） |
|---|---|---|
| **登录与账号** | 网易云二维码扫码登录（支持轮询状态提示与保存二维码图片）、备选手动粘贴 `MUSIC_U` Cookie 登录（方便单机自用）、匿名访客 Cookie 兜底、退出登录 | `NeteaseApiClient` 登录与 `EnsureGuestCookieAsync` |
| **歌单与曲库** | 我的歌单（含“我喜欢”）、歌单详情页（支持大歌单 500 首并发分批拉取）、发现推荐歌单、基础歌曲搜索（三级兜底）、歌单内关键词过滤、喜欢红心状态展示与切换 | `GetUserPlaylistsAsync` / `GetPlaylistTracksAsync` / `SearchSongsAsync` |
| **音频播放** | 后台持续播放、通知栏与锁屏控制、耳机线控、音频焦点管理、四级音质 URL 降级解析、URL 12 分钟缓存、剩余 ≤ 15 秒预取下一首 URL、启动恢复上次播放曲目与队列（只恢复不自动播放）、听歌记录上报 | `GetSongUrlAsync` / `AudioPlayerService` / `ScrobbleTrackAsync` |
| **播放模式** | 顺序循环（`SEQUENTIAL`）、单曲循环（`SINGLE_LOOP`）、随机播放（`SHUFFLE`，修复原版随机预取与上一首不一致的问题） | `AudioPlayerService`（改进版） |
| **歌词系统** | LRC 原文与翻译双指针合并解析（400ms 容差）、全屏播放页滚动高亮（120ms 提前量）、点击歌词行跳转进度、译文显示开关 | `LrcParser` / 歌词同步逻辑 |

### 1.2 v1.0 明确不做的功能（严禁编码阶段擅自扩充）

以下功能属于 PureTune 桌面端或高阶扩展，**v1.0 阶段禁止实现**，防止复杂度膨胀和编译错误：

- QQ 音乐音源、双音源切换、QQ 跨源兜底匹配
- 悬浮桌面歌词窗口（`SYSTEM_ALERT_WINDOW` 权限适配）
- 实时音频峰值采样 / 律动动效 / 封面氛围色提取（v1.1 再加）
- 私人漫游（FM）、听歌统计排行页、歌手详情页、专辑详情页
- 离线下载管理与本地音频文件扫描
- 桌面低功耗窗口遮挡检测、手动 GC 工作集裁剪

---

## 2. 面向 LLM 协作与 CI 编译的工程红线

本设计专门针对“无 Android Studio、在阿里云 Ubuntu 22.04 上通过命令行 + LLM 编码 + GitHub Actions 编译 APK”的工作流做了工程降噪，编码 LLM **必须严格遵守**：

1. **零注解处理器（Zero KSP / Zero kapt）**：
   - **禁止**引入 Hilt、Dagger、Room、Moshi Codegen。注解处理器极易因 Kotlin/AGP 版本微调导致 CI 编译失败。
   - 依赖注入统一使用手写单例容器 `AppContainer`（在 `KusicApp` 中初始化）。
   - 序列化统一使用官方编译器插件 `org.jetbrains.kotlin.plugin.serialization`。
   - 本地持久化使用 JSON 文件原子写入（完全对标 PureTune 的 `LocalCacheService`），存放在 `context.filesDir`。
2. **禁止发明未声明的依赖或资源**：
   - 所有依赖必须来自 `gradle/libs.versions.toml`。
   - 图标统一使用 `androidx.compose.material.icons.Icons.Rounded.*`（来自 `material-icons-extended`），避免手写复杂 Vector XML 出错。
3. **彻底解耦 UI 与业务**：
   - 严禁像 PureTune 的 `MainWindow.xaml.cs` 那样把网络解析、预取、听歌上报塞进 UI 层。
   - 数据模型（`Track`、`Playlist`、`LyricLine`）必须为纯不可变 Kotlin `data class`，不包含 `isPlaying`、`blurRadius` 等 UI 状态字段。
4. **线程安全与协程规范**：
   - 所有网络请求、加密运算、文件读写必须在 `Dispatchers.IO` 执行。
   - ExoPlayer / MediaController 调用必须在主线程（`Dispatchers.Main`）执行。
5. **严禁污染仓库换源配置（双环境隔离原则）**：
   - **禁止**在项目内的 `settings.gradle.kts` 或 `gradle/wrapper/gradle-wrapper.properties` 中硬编码国内镜像源（否则推送到海外 GitHub Actions 时可能因回源慢或 TLS 异常失败）。
   - 国内换源全部通过阿里云本机的 `~/.gradle/init.d/mirrors.gradle.kts` 与本地预装 `gradle` 实现（见第 12 节）。
   - 在阿里云本地编译校验时统一使用 `gradle` 命令（不调用 `./gradlew`，避免触发下载国外 Gradle zip）；GitHub Actions 中统一使用 `./gradlew`。
6. **渐进编译验证**：
   - 每完成一个 Phase，必须通过 `gradle testDebugUnitTest` 或 `gradle compileDebugKotlin` 验证后再进入下一阶段。

---

## 3. 技术栈与锁定版本矩阵

所有版本经兼容性匹配，支持 JDK 17（Temurin）在 Ubuntu 22.04 与 GitHub Actions 上直接编译。

| 组件 | 锁定版本 | 用途 |
|---|---|---|
| JDK | `17` | Gradle 与 Kotlin 编译运行环境 |
| Gradle | `8.9` | 构建工具（本地预装 + Wrapper 一致） |
| Android Gradle Plugin (AGP) | `8.7.2` | Android 应用打包插件 |
| Kotlin | `2.0.21` | 主语言、Compose 编译器插件、序列化插件 |
| `compileSdk` / `targetSdk` / `minSdk` | `35` / `35` / `26` | 覆盖 Android 8.0 ~ 15，原生支持 `java.time` 与通知渠道 |
| Compose BOM | `2024.10.01` | Material 3、UI、Foundation、Icons Extended |
| Activity Compose | `1.9.3` | `ComponentActivity` 与 Edge-to-Edge |
| Navigation Compose | `2.8.3` | 页面路由管理 |
| Lifecycle Runtime / ViewModel Compose | `2.8.7` | `ViewModel` 与 `collectAsStateWithLifecycle` |
| AndroidX Media3 | `1.4.1` | `media3-exoplayer`、`media3-session`、`media3-common` |
| OkHttp | `4.12.0` | HTTP 客户端、连接池、自定义 CookieJar |
| Kotlinx Serialization JSON | `1.7.3` | JSON 解析与本地缓存序列化 |
| Kotlinx Coroutines Android | `1.9.0` | 协程与 `StateFlow` |
| Coil Compose | `2.7.0` | 封面异步加载、内存与磁盘 LRU 缓存 |
| ZXing Core | `3.5.3` | 纯 Java 二维码矩阵生成（将登录 URL 转为 `Bitmap`） |
| JUnit 4 | `4.13.2` | 加密、歌词解析、队列状态机单元测试 |

---

## 4. 总体架构与目录结构

### 4.1 分层架构与数据流

```text
UI Layer (Jetpack Compose + ViewModels)
  ├─ HomeScreen / PlaylistDetailScreen / SearchScreen / PlayerScreen / LoginScreen
  └─ 仅观察 StateFlow<UiState>，通过方法调用触发事件

Domain & Playback Coordination Layer
  ├─ PlaybackController  ──► QueueManager (纯 Kotlin 队列/洗牌状态机)
  │                      ──► PlaybackService (Media3 MediaSessionService + ExoPlayer)
  │                      ──► MusicRepository (按需解析播放 URL、预取、听歌上报)
  ├─ AuthRepository      ──► NeteaseApiClient + LocalStorage (session.json)
  └─ MusicRepository     ──► NeteaseApiClient + LocalStorage (startup_cache / playlists)

Core Infrastructure Layer
  ├─ NeteaseApiClient    ──► NeteaseCrypto (weapi / eapi 纯 Kotlin 加密)
  │                      ──► PersistentCookieJar (OkHttp Cookie 持久化)
  ├─ LrcParser           ──► 纯 Kotlin LRC + 翻译双指针合并器
  └─ LocalStorage        ──► 原子文件读写 (%filesDir%/kusic/)
```

### 4.2 完整项目目录树

```text
kusic/
├─ .gitignore
├─ .github/
│  └─ workflows/
│     └─ build-apk.yml
├─ gradle/
│  ├─ libs.versions.toml
│  └─ wrapper/
│     ├─ gradle-wrapper.jar
│     └─ gradle-wrapper.properties
├─ build.gradle.kts
├─ settings.gradle.kts
├─ gradle.properties
└─ app/
   ├─ build.gradle.kts
   ├─ proguard-rules.pro
   └─ src/
      ├─ main/
      │  ├─ AndroidManifest.xml
      │  ├─ res/
      │  │  ├─ values/
      │  │  │  ├─ strings.xml
      │  │  │  └─ themes.xml
      │  │  └─ drawable/
      │  │     └─ ic_launcher_foreground.xml
      │  └─ java/com/kusic/app/
      │     ├─ KusicApp.kt
      │     ├─ AppContainer.kt
      │     ├─ MainActivity.kt
      │     ├─ model/
      │     │  ├─ AudioQuality.kt
      │     │  ├─ PlayMode.kt
      │     │  ├─ Track.kt
      │     │  ├─ Playlist.kt
      │     │  ├─ UserProfile.kt
      │     │  ├─ LyricLine.kt
      │     │  ├─ AppSettings.kt
      │     │  └─ StartupCache.kt
      │     ├─ core/
      │     │  ├─ crypto/
      │     │  │  └─ NeteaseCrypto.kt
      │     │  ├─ network/
      │     │  │  ├─ PersistentCookieJar.kt
      │     │  │  └─ NeteaseApiClient.kt
      │     │  ├─ lyric/
      │     │  │  └─ LrcParser.kt
      │     │  ├─ qr/
      │     │  │  └─ QrBitmapGenerator.kt
      │     │  └─ storage/
      │     │     └─ LocalStorage.kt
      │     ├─ data/
      │     │  ├─ AuthRepository.kt
      │     │  └─ MusicRepository.kt
      │     ├─ player/
      │     │  ├─ QueueManager.kt
      │     │  ├─ PlaybackService.kt
      │     │  ├─ PlaybackState.kt
      │     │  └─ PlaybackController.kt
      │     └─ ui/
      │        ├─ theme/
      │        │  └─ KusicTheme.kt
      │        ├─ navigation/
      │        │  └─ KusicNavHost.kt
      │        ├─ components/
      │        │  ├─ MiniPlayerBar.kt
      │        │  ├─ TrackRow.kt
      │        │  ├─ PlaylistCard.kt
      │        │  ├─ QueueBottomSheet.kt
      │        │  └─ QualityPickerSheet.kt
      │        └─ screens/
      │           ├─ home/
      │           │  ├─ HomeViewModel.kt
      │           │  └─ HomeScreen.kt
      │           ├─ playlist/
      │           │  ├─ PlaylistDetailViewModel.kt
      │           │  └─ PlaylistDetailScreen.kt
      │           ├─ search/
      │           │  ├─ SearchViewModel.kt
      │           │  └─ SearchScreen.kt
      │           ├─ player/
      │           │  ├─ PlayerViewModel.kt
      │           │  ├─ PlayerScreen.kt
      │           │  └─ LyricView.kt
      │           └─ login/
      │              ├─ LoginViewModel.kt
      │              └─ LoginScreen.kt
      └─ test/java/com/kusic/app/
         ├─ core/crypto/NeteaseCryptoTest.kt
         ├─ core/lyric/LrcParserTest.kt
         └─ player/QueueManagerTest.kt
```

---

## 5. 工程配置文件精确规范

### 5.1 `.gitignore`

```gitignore
*.iml
.gradle
/local.properties
/.idea
.DS_Store
/build
/app/build
/captures
.externalNativeBuild
.cxx
*.apk
*.aab
*.keystore
*.jks
```

### 5.2 `gradle.properties`

```properties
org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
android.useAndroidX=true
kotlin.code.style=official
android.nonTransitiveRClass=true
```

> 说明：项目内的 `gradle.properties` 供 GitHub Actions 使用；阿里云低配服务器（如 2G/4G 内存）会在 `~/.gradle/gradle.properties` 中进行本地覆盖（见第 12.1 节），无需改动此文件。

### 5.3 `settings.gradle.kts`

保持纯官方源，严禁在项目内写入国内镜像地址（国内加速由本机 `~/.gradle/init.d/mirrors.gradle.kts` 自动注入）：

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "Kusic"
include(":app")
```

### 5.4 `gradle/libs.versions.toml`

```toml
[versions]
agp = "8.7.2"
kotlin = "2.0.21"
coreKtx = "1.15.0"
activityCompose = "1.9.3"
composeBom = "2024.10.01"
navigationCompose = "2.8.3"
lifecycle = "2.8.7"
media3 = "1.4.1"
okhttp = "4.12.0"
serializationJson = "1.7.3"
coroutines = "1.9.0"
coil = "2.7.0"
zxing = "3.5.3"
junit = "4.13.2"

[libraries]
androidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "coreKtx" }
androidx-activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
androidx-ui = { group = "androidx.compose.ui", name = "ui" }
androidx-ui-graphics = { group = "androidx.compose.ui", name = "ui-graphics" }
androidx-ui-tooling-preview = { group = "androidx.compose.ui", name = "ui-tooling-preview" }
androidx-material3 = { group = "androidx.compose.material3", name = "material3" }
androidx-material-icons-extended = { group = "androidx.compose.material", name = "material-icons-extended" }
androidx-navigation-compose = { group = "androidx.navigation", name = "navigation-compose", version.ref = "navigationCompose" }
androidx-lifecycle-runtime-ktx = { group = "androidx.lifecycle", name = "lifecycle-runtime-ktx", version.ref = "lifecycle" }
androidx-lifecycle-runtime-compose = { group = "androidx.lifecycle", name = "lifecycle-runtime-compose", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-compose = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-compose", version.ref = "lifecycle" }
androidx-media3-exoplayer = { group = "androidx.media3", name = "media3-exoplayer", version.ref = "media3" }
androidx-media3-session = { group = "androidx.media3", name = "media3-session", version.ref = "media3" }
androidx-media3-common = { group = "androidx.media3", name = "media3-common", version.ref = "media3" }
okhttp = { group = "com.squareup.okhttp3", name = "okhttp", version.ref = "okhttp" }
kotlinx-serialization-json = { group = "org.jetbrains.kotlinx", name = "kotlinx-serialization-json", version.ref = "serializationJson" }
kotlinx-coroutines-android = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-android", version.ref = "coroutines" }
kotlinx-coroutines-guava = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-guava", version.ref = "coroutines" }
coil-compose = { group = "io.coil-kt", name = "coil-compose", version.ref = "coil" }
zxing-core = { group = "com.google.zxing", name = "core", version.ref = "zxing" }
junit = { group = "junit", name = "junit", version.ref = "junit" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
```

### 5.5 根目录 `build.gradle.kts`

```kotlin
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
```

### 5.6 `app/build.gradle.kts`

```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.kusic.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.kusic.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime-ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.common)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.coil.compose)
    implementation(libs.zxing.core)

    testImplementation(libs.junit)
}
```

### 5.7 `app/src/main/AndroidManifest.xml`

必须声明网络、前台播放服务及 Android 13+ 通知权限，并注册 `PlaybackService`：

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />

    <application
        android:name=".KusicApp"
        android:allowBackup="true"
        android:label="@string/app_name"
        android:supportsRtl="true"
        android:theme="@style/Theme.Kusic"
        android:usesCleartextTraffic="true">

        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:launchMode="singleTop">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>

        <service
            android:name=".player.PlaybackService"
            android:exported="true"
            android:foregroundServiceType="mediaPlayback">
            <intent-filter>
                <action android:name="androidx.media3.session.MediaSessionService" />
            </intent-filter>
        </service>
    </application>
</manifest>
```

> 说明：`usesCleartextTraffic="true"` 是必须的，因为部分网易云 CDN 音频直链或旧封面地址可能返回 `http://`。代码中仍需默认做 `https://` 转换，保留此项作为兜底。

---

## 6. 数据模型精确定义（`com.kusic.app.model`）

所有持久化或跨层模型均标注 `@Serializable`，禁止携带任何 Compose/UI 动画状态。

### 6.1 `AudioQuality.kt`

严格保持枚举顺序（用于 `<` / `>=` 音质比较）：

```kotlin
package com.kusic.app.model

import kotlinx.serialization.Serializable

@Serializable
enum class AudioQuality(
    val apiLevel: String,
    val displayName: String,
    val badgeText: String,
    val prefersFlac: Boolean,
    val requiresVip: Boolean
) {
    STANDARD("standard", "标准音质", "标准", false, false),
    HIGHER("higher", "较高音质", "较高", false, false),
    EXHIGH("exhigh", "极高音质", "极高", false, true),
    LOSSLESS("lossless", "无损音质", "SQ", true, true),
    HIRES("hires", "Hi-Res", "Hi-Res", true, true),
    SPATIAL("jyeffect", "高清臻音", "臻音", true, true),
    MASTER("jymaster", "超清母带", "母带", true, true);

    companion object {
        fun fromApiLevel(level: String?, bitrate: Long = 0L): AudioQuality {
            return when (level?.lowercase()) {
                "jymaster" -> MASTER
                "jyeffect", "sky", "dolby" -> SPATIAL
                "hires" -> HIRES
                "lossless" -> LOSSLESS
                "exhigh" -> EXHIGH
                "higher" -> HIGHER
                "standard" -> STANDARD
                else -> when {
                    bitrate >= 900_000 -> LOSSLESS
                    bitrate >= 300_000 -> EXHIGH
                    bitrate >= 180_000 -> HIGHER
                    else -> STANDARD
                }
            }
        }
    }
}
```

### 6.2 `PlayMode.kt`

```kotlin
package com.kusic.app.model

import kotlinx.serialization.Serializable

@Serializable
enum class PlayMode(val label: String) {
    SEQUENTIAL("列表循环"),
    SINGLE_LOOP("单曲循环"),
    SHUFFLE("随机播放");

    fun next(): PlayMode = when (this) {
        SEQUENTIAL -> SINGLE_LOOP
        SINGLE_LOOP -> SHUFFLE
        SHUFFLE -> SEQUENTIAL
    }
}
```

### 6.3 核心实体模型

| 文件 | 类名 | 关键字段与派生方法 |
|---|---|---|
| `Track.kt` | `Track` | `id: Long`, `name: String`, `artists: String`（`" / "` 拼接）, `albumId: Long = 0L`, `albumName: String = ""`, `coverUrl: String = ""`, `durationMs: Long = 0L`, `fee: Int = 0`；派生：`isVip: Boolean get() = fee == 1 || fee == 8`（1=VIP 歌曲，8=非会员低音质/会员高音质）、`thumbCoverUrl`（网易云 URL 无 `param=` 时追加 `?param=120y120`）、`largeCoverUrl`（追加 `?param=500y500`） |
| `Playlist.kt` | `Playlist` | `id: Long`, `name: String`, `coverUrl: String = ""`, `trackCount: Int = 0`, `playCount: Long = 0L`, `creatorName: String = ""`, `description: String = ""`, `isMine: Boolean = false`；派生：`thumbCoverUrl`（`?param=240y240`）、`playCountText`（按亿/万格式化） |
| `UserProfile.kt` | `UserProfile` | `userId: Long = 0L`, `nickname: String = ""`, `avatarUrl: String = ""`, `vipType: Int = 0`；派生：`isLoggedIn: Boolean get() = userId > 0L`、`isVip: Boolean get() = vipType > 0` |
| `LyricLine.kt` | `LyricLine` | `timeMs: Long`, `text: String`, `translation: String = ""` |
| `AppSettings.kt` | `AppSettings` | `quality: AudioQuality = AudioQuality.EXHIGH`, `playMode: PlayMode = PlayMode.SEQUENTIAL`, `showLyricsTranslation: Boolean = true` |
| `StartupCache.kt` | `StartupCache` | `user: UserProfile? = null`, `userPlaylists: List<Playlist> = emptyList()`, `discoverPlaylists: List<Playlist> = emptyList()`, `likedSongIds: Set<Long> = emptySet()`, `lastPlayedTrack: Track? = null`, `lastQueue: List<Track> = emptyList()`, `lastQueueSourceId: Long = 0L`, `lastQueueSourceName: String = ""` |

---

## 7. 网易云音乐协议与网络层设计

### 7.1 `NeteaseCrypto.kt`（纯 Kotlin 托管实现）

不引入任何第三方加密库，直接使用 JDK 标准库 `javax.crypto.Cipher`、`java.security.MessageDigest`、`java.security.SecureRandom`、`java.math.BigInteger`、`java.util.Base64`。

**固定常量**：

| 常量 | 值 |
|---|---|
| `IV` | `"0102030405060708"`（UTF-8 字节） |
| `PRESET_KEY` | `"0CoJUm6Qyw8W8jud"`（UTF-8 字节） |
| `EAPI_KEY` | `"e82ckenh8dichen8"`（UTF-8 字节） |
| `BASE62` | `"abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"` |
| `RSA_EXPONENT` | `"010001"`（16 进制） |
| `RSA_MODULUS` | `e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b725152b3ab17a876aea8a5aa76d2e417629ec4ee341f56135fccf695280104e0312ecbda92557c93870114af6c9d05c4f7f0c3685b7a46bee255932575cce10b424d813cfe4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7`（2026-12 实测当前公钥的 1024-bit 模数，256 位十六进制；**不要使用 PureTune 里的旧模数**，旧模数会让 weapi 请求返回 HTTP 200 空 body） |

**`encryptWeApi(jsonPayload: String): Map<String, String>` 实现步骤**：

1. 用 `SecureRandom` 生成 16 字节数组 `bytes`，对每个字节执行 `BASE62[(b.toInt() and 0xFF) % 62]`，拼出 16 位 ASCII 字符串 `secretKey`。
2. `firstPass = aesCbcEncryptBase64(jsonPayload.toByteArray(Charsets.UTF_8), PRESET_KEY)`（算法：`AES/CBC/PKCS5Padding`，IV = `IV`）。
3. `params = aesCbcEncryptBase64(firstPass.toByteArray(Charsets.UTF_8), secretKey.toByteArray(Charsets.UTF_8))`。
4. 将 `secretKey` 反转：`reversedBytes = secretKey.reversed().toByteArray(Charsets.UTF_8)`。
5. 构造无符号正大整数：`m = BigInteger(1, reversedBytes)`，`e = BigInteger(RSA_EXPONENT, 16)`，`n = BigInteger(RSA_MODULUS, 16)`。
6. 计算 `encSecKey = m.modPow(e, n).toString(16).padStart(256, '0')`。
7. 返回 `mapOf("params" to params, "encSecKey" to encSecKey)`。

**`encryptEApi(apiPath: String, jsonPayload: String): Map<String, String>` 实现步骤**：

1. 构造 `message = "nobody${apiPath}use${jsonPayload}md5forencrypt"`。
2. 计算 `digest = md5LowerHex(message)`（32 位小写十六进制）。
3. 构造 `plain = "${apiPath}-36cd479b6b5-${jsonPayload}-36cd479b6b5-${digest}"`。
4. 使用 `AES/ECB/PKCS5Padding` 与 `EAPI_KEY` 加密 `plain.toByteArray(Charsets.UTF_8)`，结果转为**大写**十六进制字符串 `params`。
5. 返回 `mapOf("params" to params)`。

### 7.2 `PersistentCookieJar.kt`（OkHttp Cookie 持久化）

- 内存维护 `ConcurrentHashMap<String, String>`（Key = Cookie 名，Value = Cookie 值）。
- 启动时从 `LocalStorage.loadSessionCookies()` 加载。
- 每次 `loadForRequest(url)` 时，如果 `url.host.endsWith("music.163.com")`：
  - 始终注入默认基础 Cookie：`os=pc`、`appver=3.0.18.203152`、`channel=netease`（若持久化表已有同名值则优先持久化表）。
  - 返回所有非空 Cookie，域统一绑定 `music.163.com`。
- 每次 `saveFromResponse(url, cookies)` 时，将服务端下发的非空 Cookie 写入内存表；遇到 `MUSIC_U`、`__csrf`、`MUSIC_A` 更新时立即持久化到 `session.json`。
- 提供辅助方法：
  - `getCookie(name: String): String?`
  - `setManualMusicU(musicU: String)`（支持手动导入 Cookie 登录）
  - `clearAuthCookies()`（清空 `MUSIC_U`、`__csrf` 并删掉 `session.json`）

### 7.3 `NeteaseApiClient.kt` 基础配置与通用发送

- 域名常量：
  - `BASE_WEB = "https://music.163.com"`
  - `BASE_EAPI = "https://interface3.music.163.com"`
- OkHttpClient 配置：
  - `connectTimeout = 15s`、`readTimeout = 15s`、`writeTimeout = 15s`
  - 默认拦截器添加请求头：
    - `User-Agent: Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36`
    - `Referer: https://music.163.com/`
    - `Origin: https://music.163.com`
- 通用 POST 方法：
  - `postWeApi(path: String, payload: JsonObject): JsonObject?`
    - 在 payload JSON 中写入 `csrf_token` 字段：取 Cookie 的 `__csrf`，没有则为空字符串（2026-12 实测匿名请求也要带 `csrf_token: ""`，无需拼到 URL 查询参数）。
    - 用 `NeteaseCrypto.encryptWeApi(payload.toString())` 生成 `FormBody` 提交到 `$BASE_WEB$path`。
  - `postEApi(apiPath: String, payload: JsonObject): JsonObject?`
    - 用 `NeteaseCrypto.encryptEApi(apiPath, payload.toString())` 生成 `FormBody`。
    - 将 `apiPath` 中的 `/api/` 替换为 `/eapi/` 后提交到 `$BASE_EAPI$eapiPath`。
- `ensureHttps(url: String?): String`：将 `http://` 前缀替换为 `https://`，空值返回 `""`。

### 7.4 v1.0 所需网易云接口清单

| 方法名 | 协议与路径 | 关键请求参数 | 响应解析要点 |
|---|---|---|---|
| `createQrKey()` | weapi `/weapi/login/qrcode/unikey` | `{"type": 3}` | 取 `unikey`；二维码文本为 `https://music.163.com/login?codekey=$unikey` |
| `checkQrStatus(key)` | weapi `/weapi/login/qrcode/client/login` | `{"key": key, "type": 3}` | 返回顶层 `code`：`800` 过期、`801` 等待扫码、`802` 已扫码待确认、`803` 成功（自动持久化 Cookie） |
| `refreshUserProfile()` | weapi `/weapi/nuser/account/get` | `{}` | 读 `profile.userId / nickname / avatarUrl / vipType`；未登录时调用 `ensureGuestCookie()` |
| `ensureGuestCookie()` | weapi `/weapi/register/anonimous` | `{"username": Base64("${uuid32Upper} 1")}` | 当且仅当 `MUSIC_U` 和 `MUSIC_A` 都为空时调用 |
| `getUserPlaylists(uid)` | weapi `/weapi/user/playlist` | `{"uid": uid, "limit": 100, "offset": 0, "includeVideo": true}` | 读 `playlist[]`，判断 `creator.userId == uid` 置 `isMine` |
| `getPersonalizedPlaylists(limit=12)` | weapi `/weapi/personalized/playlist` | `{"limit": limit, "total": true, "n": 1000}` | 读 `result[]`（id、name、picUrl、trackCount、playCount） |
| `getPlaylistTracks(playlistId)` | weapi `/weapi/v6/playlist/detail` + `/weapi/v3/song/detail` | detail 传 `{"id": playlistId, "n": 1000, "s": 8}` | 优先收集 `playlist.trackIds[].id`；每 500 个 ID 为一批，用 `coroutineScope { chunks.map { async { ... } }.awaitAll() }` 并发请求 `/weapi/v3/song/detail`（参数 `c = "[{\"id\":1},...]"`），按批次顺序合并；若无 `trackIds` 则回退读 `playlist.tracks` |
| `getLikedSongIds(uid)` | weapi `/weapi/song/like/get` | `{"uid": uid}` | 读 `ids` 数组转为 `Set<Long>` |
| `toggleLikeSong(trackId, like)` | weapi `/weapi/radio/like` | `{"alg": "itembased", "trackId": trackId, "like": like, "time": "3"}` | `code == 200` 返回 `true` |
| `searchSongs(keyword, limit=30)` | 三级兜底 | 1. eapi `/api/cloudsearch/pc` (`type=1, limit, offset=0, total=true`)<br>2. weapi `/weapi/cloudsearch/pc` (`s, type=1, limit, offset=0, total=true`)<br>3. weapi `/weapi/search/get` | 统一提取 `result.songs[]` 交由 `parseTrack` |
| `getLyrics(songId)` | weapi `/weapi/song/lyric` | `{"id": songId, "lv": -1, "kv": -1, "tv": -1}` | 读 `lrc.lyric` 和 `tlyric.lyric`，交给 `LrcParser.parse()` |
| `scrobbleTrack(songId, sourceId, playedSec)` | weapi `/weapi/feedback/weblog` | `{"logs": "[{\"action\":\"play\",\"json\":{...}}]"}` | 仅已登录且 `playedSec >= 10` 发送；`json` 内含 `download=0, end="playend", id=songId, sourceId=(if(sourceId>0) "$sourceId" else ""), time=playedSec, type="song", wifi=0, source="list"` |

### 7.5 播放地址解析（weapi 自动降级 + 12 分钟缓存）

返回值定义：`data class ResolvedSongUrl(val url: String, val actualQuality: AudioQuality, val sizeBytes: Long, val trialEndSec: Int? = null)`。

**缓存策略**：
- `ConcurrentHashMap<String, Pair<Long, ResolvedSongUrl>>`
- 缓存键：`"{songId}_{quality.name}"`
- 有效期：12 分钟（`720_000L` ms）；仅缓存成功结果；缓存数量 > 50 时清理过期项（仍超限则清空）。

**降级链（按顺序，任一级别拿到非空 URL 立即返回）**：

1. **Level 1：weapi v1**（`/weapi/song/enhance/player/url/v1`，`ids = "[$songId]"`）
   - 参数：`level = quality.apiLevel`，`encodeType = if (quality.prefersFlac) "flac" else "mp3"`
   - 2026-12 实测：无权限时服务端会自动降级返回最高可用挡位（例如匿名请求 `lossless` 返回 `level=exhigh, br=320000`），不需要再按挡位手工多级尝试。
2. **Level 2：weapi 经典接口**（`/weapi/song/enhance/player/url`）
   - 依次尝试 `br = 320000`、`br = 128000`
3. **Level 3：强制标准音质兜底**（当请求不是 `STANDARD` 时）
   - weapi v1，参数：`level = "standard"`, `encodeType = "mp3"`

> **解析注意**：从响应 `data[0]` 中取 `url`、`level`、`br`、`size`、`freeTrialInfo`，若 `url` 为空或空白则视为本级失败；将 `url` 经过 `ensureHttps` 处理，并用 `AudioQuality.fromApiLevel(level, br)` 计算 `actualQuality`。
> 2026-12 实测：匿名请求 VIP 歌曲（`fee == 1`）会返回 128k 试听片段，`freeTrialInfo = {start: 0, end: 30 或 45}`；解析时把 `freeTrialInfo.end` 写入 `trialEndSec`，UI 提示“VIP 试听 xx 秒”。

### 7.6 曲目解析 `parseTrack(obj: JsonObject)` 兼容规则

- `id`：`obj["id"]`
- `name`：`obj["name"]`
- 歌手数组：优先读 `ar`，不存在则读 `artists`；拼接每项 `name` 用 `" / "` 连接。
- 专辑对象：优先读 `al`，不存在则读 `album`；取 `id`、`name`、`picUrl`（`ensureHttps`）。
- 时长：优先读 `dt`，不存在则读 `duration`。
- VIP 标记：`fee`（默认 0）。

---

## 8. 歌词解析与同步设计（`LrcParser.kt`）

完全复用 PureTune 的成熟算法，写为纯 Kotlin 单例，便于编写 JUnit 测试：

1. **时间戳正则**：`Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")`
2. **单份歌词解析 `parseSingle(raw: String?, isTranslation: Boolean)`**：
   - 空文本直接返回空列表。
   - 按 `\r\n` / `\n` / `\r` 切行，忽略空白行。
   - 提取该行所有时间戳匹配；若无时间戳跳过。
   - 移除所有时间戳并 `trim()` 得到正文；正文为空跳过。
   - 若 `isTranslation == true` 且正文为 `"//"` 或 `"/"`，跳过。
   - 小数毫秒换算：
     - 缺省：0
     - 1 位：`value * 100`
     - 2 位：`value * 10`
     - 3 位：`value`
   - `timeMs = min * 60_000L + sec * 1000L + ms`。
   - 一行含多个时间戳时，为每个时间戳生成一条记录。
   - 最终按 `timeMs` 升序排序。
3. **主歌词与翻译双指针合并 `parse(lrc: String?, tlyric: String?): List<LyricLine>`**：
   - 分别解析主歌词 `mainList` 与翻译 `transList`；`mainList` 为空返回空列表。
   - 维护游标 `tIdx = 0`，遍历 `mainList` 中每行 `m`：
     - 跳过过早翻译：`while (tIdx < transList.size && transList[tIdx].timeMs < m.timeMs - 400L) tIdx++`
     - 从 `j = tIdx` 向后扫描，直到 `transList[j].timeMs > m.timeMs + 400L`，在窗口内找 `abs(transList[j].timeMs - m.timeMs)` 最小的一条作为 `translation`。
4. **UI 同步高亮规则**：
   - 给定当前播放位置 `positionMs`，查找最后一个满足 `line.timeMs <= positionMs + 120L` 的下标 `activeIndex`。
   - 仅当 `activeIndex` 变化且用户当前未手动拖动歌词列表时，调用 `LazyListState.animateScrollToItem` 将高亮行滚动至屏幕中上部。

---

## 9. 音频播放引擎与状态机设计（`com.kusic.app.player`）

Android 端使用官方 **Media3（ExoPlayer + MediaSessionService）** 替代 PureTune 的 BASS 引擎，天然获得后台保活、系统媒体通知栏、锁屏封面/进度控制、蓝牙/耳机按键与音频焦点管理。

### 9.1 `QueueManager.kt`（纯 Kotlin 状态机，修复原版随机 Bug）

PureTune 的随机模式存在“预取用顺序下一首、手动下一首用随机、上一首也是随机”的不一致问题。Kusic 通过维护双列表彻底解决：

- `originalQueue: List<Track>`：原始歌单顺序。
- `playOrder: List<Int>`：实际播放下标序列。
  - `SEQUENTIAL` / `SINGLE_LOOP` 模式下：`playOrder = [0, 1, 2, ..., n-1]`。
  - `SHUFFLE` 模式下：保持当前播放曲目在 `playOrder[0]`（或当前位置），将其余下标用 Fisher-Yates 洗牌生成固定序列。
- `orderCursor: Int`：当前在 `playOrder` 中的指针。

核心方法：
- `setQueue(tracks: List<Track>, startTrackId: Long, mode: PlayMode)`：设置新队列并按当前模式初始化 `playOrder` 与 `orderCursor`。
- `setPlayMode(mode: PlayMode)`：切换模式时保持当前播放歌曲不变，重新构建 `playOrder` 并定位 `orderCursor`。
- `currentTrack(): Track?`
- `peekNextTrack(manual: Boolean): Track?`：
  - 若 `!manual && mode == SINGLE_LOOP`：返回当前曲。
  - 否则返回 `playOrder[(orderCursor + 1) % playOrder.size]` 对应曲目。
  - **关键优势**：预取下一首、自然播完切歌、用户点下一首，三者看到的永远是同一首歌！
- `moveToNext(manual: Boolean): Track?`：按上述规则移动 `orderCursor` 并返回新曲。
- `moveToPrevious(): Track?`：移动 `orderCursor = (orderCursor - 1 + size) % size` 并返回上一首（随机模式下也能准确回到刚刚听过的上一首）。

### 9.2 `PlaybackService.kt`（Media3 后台服务）

```kotlin
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true) // 拔出耳机自动暂停
            .build()

        mediaSession = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
```

> **Media3 通知栏切歌接管说明**：由于网易云音频直链有时效性，不能把整个歌单所有 URL 一次性塞进 ExoPlayer。为了让通知栏的“上一首/下一首”按钮也能触发 `PlaybackController` 的按需解析逻辑，在 `PlaybackService` 中用自定义 `ForwardingPlayer(player)` 重写 `hasNextMediaItem()`（恒返回 `true` 当队列非空）、`hasPreviousMediaItem()`、`seekToNext()`、`seekToPrevious()`，将切歌指令回调给 `AppContainer.playbackController`！

### 9.3 `PlaybackController.kt`（播放编排中枢）

对外暴露单一不可变状态流 `val state: StateFlow<PlaybackState>`：

```kotlin
data class PlaybackState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playMode: PlayMode = PlayMode.SEQUENTIAL,
    val targetQuality: AudioQuality = AudioQuality.EXHIGH,
    val actualQuality: AudioQuality? = null,
    val lyrics: List<LyricLine> = emptyList(),
    val showTranslation: Boolean = true,
    val errorMessage: String? = null
)
```

核心编排逻辑：

1. **连接 MediaController**：在 `KusicApp` 启动后通过 `MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()` 异步连接。
2. **起播流程 `playTrack(track, queue, sourceId)`**：
   - 若上一首播放时长 ≥ 15 秒且未上报，异步调用 `musicRepository.scrobbleTrack(...)`（用 `scrobbledTrackId` 去重）。
   - 取消上一次未完成的起播 `Job`（防快速连点切歌串台）。
   - 更新 `QueueManager` 与 `state`（立即更新标题、歌手、封面，置 `isBuffering = true`）。
   - 并行加载歌词（`musicRepository.getLyrics(track.id)`）与解析播放 URL（`musicRepository.resolveSongUrl(track.id, targetQuality)`）。
   - 若解析失败：置 `isBuffering = false`，写入 `errorMessage = "当前歌曲暂无可播放音源（可能需要会员或无版权）"`。
   - 若解析成功：构造带 `MediaMetadata`（标题、歌手、专辑、封面 URI）的 `MediaItem`，调用 `controller.setMediaItem(mediaItem)` -> `prepare()` -> `play()`。
   - 异步保存 `StartupCache` 与 `recent_tracks.json`。
3. **进度轮询与下一首预取（200ms 周期）**：
   - 当 `isPlaying == true` 时每 200ms 读取 `controller.currentPosition` 与 `controller.duration` 更新 `state`。
   - **Seek 防抖**：用户调用 `seekTo(ms)` 时，记录 `pendingSeekTargetMs` 与 `seekHoldUntil = now + 900L`，在 900ms 内若播放器返回位置与目标差 ≥ 1200ms 则展示目标值，防止进度条回弹。
   - **预取触发**：当 `durationMs > 18_000L`、本曲尚未触发预取、且剩余时间 `in 1_000L..15_000L` 时，调用 `queueManager.peekNextTrack(manual = false)` 并在后台提前调用 `musicRepository.resolveSongUrl(...)` 预热 12 分钟 URL 缓存。
4. **自然播完处理**：
   - 监听 `Player.Listener.onPlaybackStateChanged(STATE_ENDED)`：
     - 触发当前曲听歌上报（`scrobbleTrack`）。
     - 若 `playMode == SINGLE_LOOP`：直接 `controller.seekTo(0); controller.play()`（零网络开销）。
     - 否则调用 `queueManager.moveToNext(manual = false)` 并执行 `playTrack(...)`（直接命中预取的 URL 缓存，秒切）。
5. **音质即时切换 `switchQuality(newQuality)`**：
   - 检查权限：若 `newQuality.requiresVip && !currentUser.isVip`，提示“该音质需要网易云 VIP”，不切换。
   - 记录当前 `positionMs` 和 `wasPlaying`，重新解析当前曲目 URL；成功则切流并 `seekTo(positionMs)`，持久化设置。
6. **启动恢复（只恢复不自动播）**：
   - 启动时从 `StartupCache` 读取 `lastPlayedTrack` 与 `lastQueue`，写入 `QueueManager` 和 `PlaybackState`，`isPlaying = false`，加载歌词。
   - 当用户第一次点击播放按钮且 `controller.mediaItemCount == 0` 时，触发 `playTrack(currentTrack)` 真正拉流起播。

---

## 10. 本地持久化设计（`LocalStorage.kt`）

存储根目录：`File(context.filesDir, "kusic")`。所有写入均采用 **写临时文件 `*.tmp` -> `renameTo` 原子替换**，防止进程被杀导致 JSON 损坏；读取异常一律吞掉并回退默认值。

| 文件名 | 内容 | 读写时机 |
|---|---|---|
| `session.json` | `Map<String, String>`（Cookie 字典） | `PersistentCookieJar` 启动加载、Cookie 更新时保存 |
| `settings.json` | `AppSettings`（音质、播放模式、译文开关） | 启动加载、用户修改设置时保存 |
| `startup_cache.json` | `StartupCache`（用户信息、歌单、发现歌单、喜欢 ID、上次播放与最多 50 首队列切片） | 启动秒开渲染、首页刷新完成/切歌/退后台时保存 |
| `playlists/{id}.json` | `List<Track>` | 打开歌单详情先读缓存秒开，同时后台刷新并回写 |

> **队列切片规则**（参考 PureTune）：保存 `lastQueue` 时，从 `max(0, currentIndex - 15)` 开始最多截取 50 首，避免大歌单拖慢冷启动反序列化。

---

## 11. 页面与交互设计（Jetpack Compose + Material 3）

### 11.1 导航结构

采用简洁的单 Activity + `NavHost` 结构，底部常驻 `MiniPlayerBar`（当 `currentTrack != null` 且不在全屏播放页/登录页时显示）：

| 路由 | 页面 | 说明 |
|---|---|---|
| `home` | `HomeScreen` | 首页：顶部搜索栏 + 用户头像/登录入口；“我的歌单”列表（已登录显示，未登录显示引导卡片）；“推荐歌单”横向/网格卡片 |
| `playlist/{id}/{name}` | `PlaylistDetailScreen` | 歌单详情：封面与简介头图、“播放全部”按钮、歌单内搜索过滤框（150ms 防抖）、歌曲列表（高亮当前播放项、显示 VIP 标签与红心图标） |
| `search` | `SearchScreen` | 搜索页：搜索输入框（回车触发搜索）、历史/空态提示、歌曲搜索结果列表（点击即以搜索结果作为队列起播） |
| `player` | `PlayerScreen` | 全屏播放页（从底部平滑滑入）：顶部栏（返回、歌名/歌手、音质徽章点击弹窗）、中部可点击切换的**封面视图 / 滚动歌词视图**、底部控制区（进度条与时间、播放模式按钮、上一首、播放/暂停大按钮、下一首、播放队列按钮、红心点赞按钮） |
| `login` | `LoginScreen` | 登录页：Tab 1 **二维码登录**（显示 ZXing 生成的二维码、`801/802/800/803` 状态文案、过期刷新按钮、保存到相册按钮）；Tab 2 **Cookie 登录**（多行输入框粘贴 `MUSIC_U` 值，点击验证登录） |

### 11.2 关键组件交互细节

- **`MiniPlayerBar`**：高 64dp，左侧圆角封面、中间歌名/歌手、右侧播放暂停按钮 + 队列按钮；点击整条进入 `PlayerScreen`。
- **`LyricView`**：使用 `LazyColumn`，上下各留 `contentPadding` 为容器高度约 40%，确保首尾歌词也能居中；当前行字体 18sp 加粗高对比度，非当前行 15sp 半透明；译文开启时在原文下方以 13sp 展示；点击任意行调用 `onSeekTo(line.timeMs)`；右上/底部提供“译”字开关。
- **`QueueBottomSheet`**：`ModalBottomSheet` 展示当前 `queue`，顶部显示播放模式与曲目总数，高亮当前曲，点击直接切歌。
- **`QualityPickerSheet`**：`ModalBottomSheet` 列出 7 档 `AudioQuality`，标注是否需要 VIP 及当前实际生效音质。

---

## 12. 阿里云 Ubuntu 22.04 环境配置、Gradle 换源与 GitHub Actions

本节设计遵循 **“阿里云本机全链路加速、Git 仓库零污染”** 原则。请先由你本人（或按脚本逐段执行）一次性配好服务器环境，之后严禁 LLM 随意修改环境配置或改动仓库里的仓库源。

### 12.1 阿里云低内存防 OOM（Swap + 本机 Gradle 内存上限）

个人阿里云 ECS 常见为 2C2G 或 2C4G，Gradle + Kotlin 编译器在无 Swap 情况下极易触发 Linux OOM Killer 直接杀进程。先检查内存并补齐 4GB Swap：

```bash
# 查看当前内存与 Swap，若 Swap 为 0 则创建 4GB Swap
free -h
if [ "$(swapon --show | wc -l)" -eq 0 ]; then
  sudo fallocate -l 4G /swapfile
  sudo chmod 600 /swapfile
  sudo mkswap /swapfile
  sudo swapon /swapfile
  echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
fi

# 写入本机全局 Gradle 配置（仅影响阿里云本机，不进 Git 仓库）
mkdir -p ~/.gradle
cat << 'EOF' > ~/.gradle/gradle.properties
org.gradle.jvmargs=-Xmx1536m -XX:MaxMetaspaceSize=512m -Dfile.encoding=UTF-8
org.gradle.daemon=false
org.gradle.workers.max=2
EOF
```

> 说明：`org.gradle.daemon=false` 在 2G~4G 内存机器上能避免常驻 Daemon 吃光内存，虽然每次编译慢几秒，但稳定性高得多；若你的服务器 ≥ 8G 内存，可改为 `org.gradle.daemon=true` 和 `-Xmx2048m`。

### 12.2 安装 JDK 17 与 Android Command-Line Tools（含国内镜像兜底）

阿里云 Ubuntu 22.04 默认已配置阿里云内网 `apt` 源，**不要覆盖 `/etc/apt/sources.list`**。

```bash
# 1. 安装 JDK 17 与基础工具
sudo apt-get update
sudo apt-get install -y openjdk-17-jdk unzip wget git curl

# 2. 下载 Android Command-Line Tools（默认 dl.google.com；若超时自动切换腾讯云镜像）
mkdir -p ~/android-sdk/cmdline-tools
cd ~/android-sdk/cmdline-tools
TOOLS_ZIP="commandlinetools-linux-11076708_latest.zip"
wget --timeout=20 --tries=2 -q "https://dl.google.com/android/repository/${TOOLS_ZIP}" -O tools.zip \
  || wget --timeout=30 --tries=2 -q "https://mirrors.cloud.tencent.com/AndroidSDK/${TOOLS_ZIP}" -O tools.zip
unzip -q tools.zip
mv cmdline-tools latest
rm -f tools.zip

# 3. 写入环境变量
cat << 'EOF' >> ~/.bashrc
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME=$HOME/android-sdk
export GRADLE_HOME=$HOME/gradle-8.9
export PATH=$GRADLE_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH
EOF
source ~/.bashrc

# 4. 安装最小编译所需 SDK 组件（约 300MB）
yes | sdkmanager --licenses
sdkmanager "platforms;android-35" "build-tools;35.0.0" "platform-tools"
```

> 备选：如果某台机器连 `dl.google.com` 的 `sdkmanager` 很慢，可给 `sdkmanager` 加上腾讯云代理参数或从 `https://mirrors.cloud.tencent.com/AndroidSDK/` 核对可用镜像；正常情况下阿里云 ECS 访问 Google 国内 CDN 节点（`dl.google.com`）可直接跑通。

### 12.3 预装本地 Gradle 8.9（走腾讯云镜像，彻底绕开 Wrapper 下载超时）

`./gradlew` 首次运行时会去 `services.gradle.org` 下载约 130MB 的压缩包，在国内极易卡死。直接在阿里云预装 Gradle 8.9：

```bash
cd ~
wget --timeout=30 --tries=2 -q "https://mirrors.cloud.tencent.com/gradle/gradle-8.9-bin.zip" -O gradle-8.9-bin.zip
unzip -q gradle-8.9-bin.zip
rm -f gradle-8.9-bin.zip
source ~/.bashrc
```

**双环境调用分工**：
- **阿里云本机（DeepSeek 执行）**：统一使用 `gradle` 命令（如 `gradle testDebugUnitTest`、`gradle compileDebugKotlin`），直接复用本地 `~/gradle-8.9`，零外网下载。
- **生成 Wrapper（仅 Phase 0 执行一次）**：在项目根目录运行 `gradle wrapper --gradle-version 8.9`，生成 `gradlew`、`gradlew.bat`、`gradle/wrapper/gradle-wrapper.jar` 与指向官方源的 `gradle-wrapper.properties`，提交给 GitHub Actions 使用。
- **GitHub Actions（海外环境）**：统一执行 `./gradlew`，从官方源极速拉取。

### 12.4 全局 Gradle 换源（`~/.gradle/init.d/mirrors.gradle.kts`）

这是**防 LLM 乱改仓库源的核心机制**：把阿里云 Maven 镜像写在用户级 `~/.gradle/init.d/` 下，Gradle 8.9 在读取 `settings.gradle.kts` 之前会自动加载该脚本，将阿里云镜像排在最前面，同时保留项目自带的官方仓库作为兜底，且完全兼容 `RepositoriesMode.FAIL_ON_PROJECT_REPOS`（**绝不能**在 `allprojects` 里加仓库，否则会报 `FAIL_ON_PROJECT_REPOS` 冲突）。

```bash
mkdir -p ~/.gradle/init.d
cat << 'EOF' > ~/.gradle/init.d/mirrors.gradle.kts
beforeSettings {
    pluginManagement {
        repositories {
            maven { setUrl("https://maven.aliyun.com/repository/gradle-plugin") }
            maven { setUrl("https://maven.aliyun.com/repository/google") }
            maven { setUrl("https://maven.aliyun.com/repository/public") }
        }
    }
    dependencyResolutionManagement {
        repositories {
            maven { setUrl("https://maven.aliyun.com/repository/google") }
            maven { setUrl("https://maven.aliyun.com/repository/public") }
        }
    }
}
EOF
```

### 12.5 环境一键自检命令

在让 DeepSeek 开始写代码前，先执行以下命令确认全部输出正常：

```bash
java -version
gradle -v
sdkmanager --list_installed | grep -E "platforms;android-35|build-tools;35.0.0"
ls -la ~/.gradle/init.d/mirrors.gradle.kts ~/.gradle/gradle.properties
```

四项均正常输出（Java 17、Gradle 8.9、Android 35 SDK 与 build-tools 35.0.0、两个 `~/.gradle` 配置文件存在）后再开工。

### 12.6 `.github/workflows/build-apk.yml`（完整可用）

推送到 `main` 分支或手动触发时自动跑单元测试并编译 `app-debug.apk`，打包上传为 GitHub Actions Artifact，直接在手机浏览器打开 GitHub 即可下载安装：

```yaml
name: Build Kusic APK

on:
  push:
    branches: [ main ]
  pull_request:
    branches: [ main ]
  workflow_dispatch:

jobs:
  build:
    runs-on: ubuntu-latest

    steps:
      - name: Checkout repository
        uses: actions/checkout@v4

      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          java-version: '17'
          distribution: 'temurin'

      - name: Setup Gradle
        uses: gradle/actions/setup-gradle@v4

      - name: Grant execute permission for gradlew
        run: chmod +x gradlew

      - name: Run Unit Tests
        run: ./gradlew testDebugUnitTest

      - name: Build Debug APK
        run: ./gradlew assembleDebug

      - name: Upload Debug APK
        uses: actions/upload-artifact@v4
        with:
          name: kusic-debug-apk
          path: app/build/outputs/apk/debug/app-debug.apk
          retention-days: 14
```

---

## 13. 分阶段实施路线图（发给 DeepSeek 的逐步执行手册）

**强烈建议不要一次性让 LLM 生成整个项目**，而是严格按以下 8 个 Phase 逐步下发指令；每个 Phase 在阿里云本地验收通过并 `git commit` 后再进入下一 Phase。

| Phase | 目标 | 本阶段创建/修改的文件 | 阿里云本地验收命令与标准 |
|---|---|---|---|
| **Phase 0** | 工程骨架与 CI | `.gitignore`, `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `AndroidManifest.xml`, `res/values/*`, 最小 `MainActivity.kt`（显示 `"Kusic"`）, `.github/workflows/build-apk.yml`；运行 `gradle wrapper --gradle-version 8.9` 生成 Wrapper | `gradle assembleDebug` 成功产出 APK，推送 GitHub 验证 Actions 绿灯 |
| **Phase 1** | 数据模型与本地存储 | `model/*.kt` 全部 8 个文件、`core/storage/LocalStorage.kt` | `gradle compileDebugKotlin` 通过 |
| **Phase 2** | 网易云加密与歌词解析 | `core/crypto/NeteaseCrypto.kt`（从 PureTune 复制 RSA 模数）、`core/lyric/LrcParser.kt`、以及对应单元测试 `NeteaseCryptoTest.kt`、`LrcParserTest.kt` | `gradle testDebugUnitTest` 全部通过（验证 weapi `encSecKey` 长度 256、eapi 大写十六进制、LRC 双指针 400ms 匹配与多时间戳行） |
| **Phase 3** | 网络层与仓库层 | `core/network/PersistentCookieJar.kt`, `core/network/NeteaseApiClient.kt`, `core/qr/QrBitmapGenerator.kt`, `data/AuthRepository.kt`, `data/MusicRepository.kt`, `AppContainer.kt`, `KusicApp.kt` | `gradle compileDebugKotlin` 通过 |
| **Phase 4** | 播放引擎与状态机 | `player/QueueManager.kt`, `player/QueueManagerTest.kt`, `player/PlaybackState.kt`, `player/PlaybackService.kt`, `player/PlaybackController.kt` | `gradle testDebugUnitTest`（验证三种播放模式、洗牌一致性、上一首回退）+ `gradle compileDebugKotlin` 通过 |
| **Phase 5** | 核心 UI 页面（登录/首页/歌单/搜索） | `ui/theme/KusicTheme.kt`, `ui/components/*`, `ui/screens/login/*`, `ui/screens/home/*`, `ui/screens/playlist/*`, `ui/screens/search/*` | `gradle compileDebugKotlin` 通过 |
| **Phase 6** | 全屏播放器与歌词 UI + 路由串联 | `ui/screens/player/*`, `ui/navigation/KusicNavHost.kt`, 完善 `MainActivity.kt`（申请 Android 13+ `POST_NOTIFICATIONS` 权限、注入 `AppContainer`） | `gradle assembleDebug` 成功 |
| **Phase 7** | 真机联调与冒烟测试 | 根据真机测试日志修复边缘问题（如部分歌曲无直链提示、歌词滚动偏移微调、锁屏切歌回调） | 真机验证 8 项冒烟清单全部通过 |

### 13.1 给 DeepSeek 的每阶段标准提示词模板

每次开始一个 Phase 时，在 RikkaHub 里按如下格式发给 DeepSeek，可大幅降低它跑偏或乱改环境配置的风险：

```text
请严格阅读设计文档 kusic_v1_design.md 的第 X 节和 Phase N 要求。
红线约束：
1. 严禁引入设计文档未列出的依赖（禁止 Hilt/KSP/Room）。
2. 严禁修改 settings.gradle.kts 中的官方仓库源、严禁修改 gradle-wrapper.properties 的下载地址、严禁删除或改动 ~/.gradle/init.d/mirrors.gradle.kts。
3. 在阿里云本机校验时统一使用 `gradle` 命令（不要执行 `./gradlew`，避免下载超时）。
4. 只创建或修改 Phase N 列表中的文件。
5. 写完代码后，立即运行验收命令 `<验收命令>`，如果有编译或测试报错，自行阅读完整错误栈并修复，直到命令返回退出码 0。
6. 完成后只汇报：创建了哪些文件、测试/编译结果、是否遇到任何需要我确认的阻塞点。
```

### 13.2 真机安装后的 v1.0 冒烟验收清单

1. **匿名冷启动**：未登录状态下首页能加载推荐歌单，点击进入可搜索并播放一首免费/试听歌曲。
2. **登录态持久化**：通过二维码扫码或粘贴 `MUSIC_U` 登录成功，首页展示“我的歌单”；彻底划掉 App 重启后仍保持登录状态。
3. **大歌单加载**：打开超过 500 首的歌单，能正常分批拉取完整曲目列表且无卡顿崩溃。
4. **后台与通知栏控制**：切回桌面或锁屏，音乐持续播放不中断；在系统通知栏点击暂停、播放、下一首、上一首均正常响应。
5. **播放模式闭环**：分别测试顺序循环、单曲循环、随机播放，验证自动切歌与手动上一首/下一首顺序一致。
6. **歌词同步与交互**：切到歌词视图，歌词随播放进度高亮滚动；点击某句歌词能准确跳转；开关译文按钮即时生效。
7. **音质切换**：在播放器内切换不同音质，能正确校验 VIP 或降级播放，进度不断档。
8. **重启恢复**：播放任意歌曲后杀掉 App 重新打开，底部 MiniPlayer 恢复上次曲目与队列但不自动发声，点击播放可正常起播。
