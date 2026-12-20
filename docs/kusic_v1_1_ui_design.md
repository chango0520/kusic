# Kusic v1.1 UI 与动效重构设计文档（Material You × 悬浮胶囊）

> **基线版本**：Kusic v1.0（`ui_composition_and_animations.md` 对应代码）
> **视觉方向**：以 **Material You（M3 Expressive 原生灵动）** 为主体，融合 **悬浮胶囊式 MiniPlayerBar** 与主流音乐播放器人体工学布局；不沿用网易云标志红，打造 Kusic 自身清晰、现代、克制、高度统一的视觉识别。
> **工程约束**：严守 v1.0 红线——Kotlin 2.0.21 + Compose BOM 2024.10.01 + Media3 1.4.1；**禁止新增任何第三方 UI 依赖、禁止引入 Hilt/KSP/Room、禁止改动 `settings.gradle.kts` 与 `gradle-wrapper.properties`**；阿里云本地校验统一使用 `gradle` 命令。

---

## 1. 设计总纲：解决 v1.0 的 6 个核心问题

| v1.0 现状痛点 | v1.1 统一重构方案 |
|---|---|
| 紫/绿/粉三色撞车，页面色彩割裂 | Android 12+ 默认启用 **Material You 动态取色**；Android 8~11 回落 Kusic 专属「雾岚蓝灰 + 清透靛青」柔和单色相色板，全面改用 M3 五级 Surface 容器分层 |
| 圆角从 4dp 到 24dp 随手写，无 Shape 体系 | 建立全局 `KusicShapes`、`KusicDimens`、`KusicMotion` Token，所有组件强制引用 |
| 未开启 Edge-to-Edge，深色模式状态栏发白割裂 | `MainActivity` 启用 `enableEdgeToEdge()`，补齐 `values-night/themes.xml`，全屏沉浸式安全区适配 |
| 全应用几乎零动效，切页/切歌词/弹窗关闭生硬闪现 | 引入统一动效语言：播放页自底向上滑入、MiniPlayer 悬浮胶囊滑入滑出、封面呼吸缩放、M3 形变大播放键、歌词上下羽化、弹窗 `sheetState.hide()` 平滑收起 |
| 列表与图片体验粗糙（无占位、无骨架屏、点击队列跳播放页） | 全局 Coil 220ms Crossfade + 音符占位底图、纯 Compose Shimmer 骨架屏、跳动音柱指示器、MiniPlayer 队列按钮直接唤起队列弹窗 |
| 200ms 进度刷新易引起整页重组；`trialEndSec` 未展示 | 拆分 `PlaybackProgressSection` 隔离进度刷新；将 `ResolvedSongUrl.trialEndSec` 透出到 `PlaybackState`，播放页展示轻量“VIP 试听 xx 秒”提示 |

---

## 2. Kusic Design System（Token 与主题规范）

### 2.1 色彩系统（`ui/theme/KusicTheme.kt`）

- **Android 12+（`Build.VERSION.SDK_INT >= Build.VERSION_CODES.S`）**：默认启用 `dynamicLightColorScheme(context)` / `dynamicDarkColorScheme(context)`，使应用自然融入用户系统壁纸。
- **Android 8~11 回落色板（Kusic 专属「雾岚蓝灰 · 清透靛青」，拒绝网易云红与撞色）**：

| Token | 浅色模式（Light） | 深色模式（Dark） | 用途 |
|---|---|---|---|
| `primary` | `#2F5D8C` | `#9ECAFF` | 主按钮、播放高亮、进度条、形变播放键 |
| `onPrimary` | `#FFFFFF` | `#003258` | 主按钮文字/图标 |
| `primaryContainer` | `#D1E4FF` | `#124874` | 当前播放行高亮底、胶囊微提示、播放页顶部微光 |
| `onPrimaryContainer` | `#001D36` | `#D1E4FF` | 主容器内文字 |
| `secondary` | `#4E6075` | `#B8C8DF` | VIP 徽章、次级标签 |
| `secondaryContainer` | `#D2E4FA` | `#36485D` | 音质胶囊、Filter/History Chip 底色 |
| `background` / `surface` | `#F7F9FC` | `#101318` | 页面主背景 |
| `surfaceContainerLow` | `#F1F4F9` | `#171B21` | 卡片底色、分组背景 |
| `surfaceContainer` | `#EBF0F6` | `#1C2128` | 折叠顶栏、骨架屏底色 |
| `surfaceContainerHigh` | `#E4EAF2` | `#232932` | **悬浮胶囊 MiniPlayerBar**、搜索框、弹窗底色 |
| `surfaceContainerHighest` | `#DCE3EE` | `#2B323D` | 图片加载占位底色、未填充进度轨道 |
| `onSurface` | `#171C22` | `#E3E8F0` | 主文字 |
| `onSurfaceVariant` | `#525C68` | `#9CA7B5` | 副标题、歌手名、时间戳、未激活图标 |
| `outlineVariant` | `#CFD7E2` | `#323A46` | 1dp 极细描边、分割线 |

### 2.2 排版系统（`KusicTypography`）

所有数字时间（进度、总时长、曲目序号）统一附加 `fontFeatureSettings = "tnum"`（等宽数字），防止播放读秒时文字左右抖动：

| 样式 | 字号 / 行高 / 字重 | 典型用途 |
|---|---|---|
| `headlineMedium` | 26sp / 32sp / Bold | 首页大标题“Kusic” |
| `titleLarge` | 22sp / 28sp / SemiBold | 播放页歌名、歌单详情大标题 |
| `titleMedium` | 16sp / 22sp / SemiBold | 区块标题（我的歌单、推荐歌单）、顶栏标题、弹窗标题 |
| `bodyLarge` | 15sp / 21sp / Medium | 歌曲名、队列项标题 |
| `bodyMedium` | 13sp / 18sp / Normal | 歌手名、歌单卡片名、副标题 |
| `bodySmall` | 12sp / 16sp / Normal | 元信息、时间读秒（配 `tnum`） |
| `labelSmall` | 11sp / 14sp / Medium | VIP / 音质徽章、播放量微标签 |

### 2.3 统一圆角与动效规格（新增 `ui/theme/KusicTokens.kt`）

禁止在业务页面随意写散落的数字圆角和动画时长，统一引用以下常量：

```kotlin
package com.kusic.app.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val KusicShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),   // VIP、音质微徽章
    small = RoundedCornerShape(10.dp),       // TrackRow 封面、输入框
    medium = RoundedCornerShape(16.dp),      // 歌单卡片、歌单大封面、引导卡
    large = RoundedCornerShape(24.dp),       // 播放页大封面、弹窗顶部圆角
    extraLarge = RoundedCornerShape(28.dp)   // 悬浮胶囊 MiniPlayerBar、搜索框
)

object KusicMotion {
    const val FAST_MS = 180
    const val MEDIUM_MS = 280
    const val SLOW_MS = 400

    fun <T> crispSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> bouncySpring() = spring<T>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> standardTween(durationMs: Int = MEDIUM_MS) = tween<T>(
        durationMillis = durationMs,
        easing = FastOutSlowInEasing
    )
}
```

> **稳定避坑说明**：Compose BOM 2024.10.01 中的 `SharedTransitionLayout` 仍为实验 API，在多路由嵌套下容易出现首帧闪烁或编译签名问题。v1.1 **不使用** `SharedTransitionLayout`，改用 `slideInVertically` + `fadeIn` + `AnimatedContent` + `animate*AsState` 实现同样丝滑且 100% 稳定的原生动效。

---

## 3. 底层基础设施升级（Edge-to-Edge、Coil、试听状态）

### 3.1 Edge-to-Edge 与双 XML 主题

1. **`MainActivity.kt`**：在 `super.onCreate(savedInstanceState)` 之后、`setContent` 之前调用 `enableEdgeToEdge()`。
2. **`res/values/themes.xml`**（浅色）：保留 `android:Theme.Material.Light.NoActionBar`，增加 `<item name="android:windowBackground">#F7F9FC</item>`。
3. **新增 `res/values-night/themes.xml`**（深色）：继承 `android:Theme.Material.NoActionBar`，设置 `<item name="android:windowBackground">#101318</item>`，彻底消除深色模式下冷启动白屏闪烁。

### 3.2 Coil 全局单例配置（`KusicApp.kt`）

让 `KusicApp` 实现 `coil.ImageLoaderFactory`，统一开启 220ms 淡入与合理内存/磁盘缓存：

```kotlin
override fun newImageLoader(): ImageLoader {
    return ImageLoader.Builder(this)
        .crossfade(220)
        .memoryCache {
            MemoryCache.Builder(this).maxSizePercent(0.25).build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache"))
                .maxSizeBytes(100L * 1024 * 1024)
                .build()
        }
        .build()
}
```

### 3.3 透出 VIP 试听提示（`PlaybackState.kt` & `PlaybackController.kt`）

- 在 `PlaybackState` 新增字段：`val trialEndSec: Int? = null`。
- 在 `PlaybackController.playTrack` 解析出 `ResolvedSongUrl` 后，若 `resolved.trialEndSec != null && resolved.trialEndSec > 0`，同步写入 `state.trialEndSec`；切歌开始时重置为 `null`。

---

## 4. 全局导航骨架与悬浮胶囊 MiniPlayerBar

### 4.1 导航骨架重构（`ui/navigation/KusicNavHost.kt`）

放弃旧版把 `MiniPlayerBar` 塞进 `Scaffold.bottomBar` 的硬切布局，改为 **全屏叠层 `Box` + 悬浮胶囊 + 全局 `SnackbarHost`**：

```text
Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
├─ NavHost(startDestination = "home", modifier = Modifier.fillMaxSize())
│   ├─ composable("home")            // 水平微移 + 淡入淡出
│   ├─ composable("playlist/{id}/{name}")
│   ├─ composable("search")
│   ├─ composable("login")
│   └─ composable("player",          // 专属自底向上滑入/向下滑出
│        enterTransition = { slideInVertically(tween(320)) { it } + fadeIn(tween(220)) },
│        exitTransition  = { slideOutVertically(tween(260)) { it } + fadeOut(tween(180)) },
│        popEnterTransition = { slideInVertically(tween(320)) { it } + fadeIn(tween(220)) },
│        popExitTransition  = { slideOutVertically(tween(260)) { it } + fadeOut(tween(180)) }
│      )
├─ AnimatedVisibility(               // 悬浮胶囊 MiniPlayerBar（底部居中悬浮）
│     visible = showMiniPlayer,
│     enter = slideInVertically(crispSpring()) { it } + fadeIn(tween(200)),
│     exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(150)),
│     modifier = Modifier.align(Alignment.BottomCenter)
│  ) { MiniPlayerBar(...) }
├─ SnackbarHost(                     // 位于悬浮胶囊上方，替代丑陋的页面错误文本
│     hostState = snackbarHostState,
│     modifier = Modifier.align(Alignment.BottomCenter)
│         .navigationBarsPadding()
│         .padding(bottom = if (showMiniPlayer) 88.dp else 16.dp)
│  )
└─ if (showGlobalQueueSheet) QueueBottomSheet(...) // 从 MiniPlayer 队列按钮直接打开
```

**底部留白统一规范**：凡是可能显示 `MiniPlayerBar` 的滚动列表页（首页、歌单详情、搜索结果），列表 `contentPadding` 底部统一预留 `WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 96.dp`，保证最后一条歌曲滑到底部时不会被悬浮胶囊遮挡。

### 4.2 悬浮胶囊 `MiniPlayerBar.kt` 精确设计

- **外容器**：
  - `Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp)`
  - `Surface(shape = KusicShapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 6.dp, shadowElevation = 8.dp, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)))`
- **内部布局（总高 `64.dp`，裁剪在 `28.dp` 圆角内）**：
  - 主体 `Row(padding horizontal = 10.dp, CenterVertically)`：
    1. 封面：`KusicImage` `44.dp`，`RoundedCornerShape(12.dp)`，播放时轻微放大 `1.0f`，暂停 `0.94f`（`animateFloatAsState`）。
    2. 间距 `12.dp`。
    3. 信息列（`weight(1f)`）：歌名（`bodyLarge` 单行省略）+ 歌手（`bodySmall` `onSurfaceVariant` 单行省略）。
    4. 动态音柱：`EqualizerIndicator(isPlaying = isPlaying, color = primary)`（宽 `16.dp` 高 `14.dp`，仅在播放时跳动）。
    5. 播放/暂停键：`IconButton`，内部用 `AnimatedContent(targetState = isPlaying)` 做 `scaleIn + fadeIn` 图标切换。
    6. 队列键：`IconButton(Icons.Rounded.QueueMusic)`，**直接打开全局 `QueueBottomSheet`**（修复 v1.0 点击队列也跳全屏播放页的问题）。
  - 底部贴边细进度线：放在 `Box` 的 `Alignment.BottomStart`，高 `2.5.dp`，满宽底轨 `outlineVariant.copy(alpha = 0.25f)`，已播进度条用 `primary`，**单独拆出 `MiniProgressLine` 读取进度状态**，避免 200ms 刷新导致整条 MiniPlayer 重组。

---

## 5. 共享组件全面升级（`ui/components/`）

### 5.1 新增基础组件清单

| 文件 | 作用与实现要点 |
|---|---|
| `KusicImage.kt` | 封装 Coil `AsyncImage`：固定 `ContentScale.Crop`，底色 `surfaceContainerHighest`，无图或加载失败时居中渲染 `Icons.Rounded.MusicNote`（`onSurfaceVariant.copy(alpha = 0.4f)`）。 |
| `EqualizerIndicator.kt` | 纯 Compose `Canvas` + `InfiniteTransition` 绘制 3 根圆头竖条（宽 2.5dp、间距 2dp），3 条用不同相位周期（420ms / 560ms / 380ms）在 25%~100% 高度间循环；`isPlaying == false` 时静止在 30%/55%/35% 低高度。 |
| `ShimmerBox.kt` | 纯 Compose `InfiniteTransition` 驱动 `Brush.linearGradient` 水平扫光（`surfaceContainer` -> `surfaceContainerHighest` -> `surfaceContainer`，周期 1100ms），封装 `PlaylistRowSkeleton`、`PlaylistCardSkeleton`、`TrackRowSkeleton` 供各页加载态复用。 |

### 5.2 现有组件改造清单

1. **`TrackRow.kt`**：
   - 整行外层增加 `padding(horizontal = 8.dp, vertical = 2.dp)`，内部用 `Surface(shape = RoundedCornerShape(14.dp))`：
     - 当前播放项底色为 `primaryContainer.copy(alpha = 0.35f)`，普通项 `Color.Transparent`（用 `animateColorAsState` 过渡）。
   - 封面 `48.dp`（`KusicShapes.small`）；若为当前播放项，在封面左上/中心叠加半透明暗层（`Color.Black.copy(alpha = 0.38f)`）+ 白色 `EqualizerIndicator`。
   - VIP 徽章改用克制风格：`secondaryContainer` 底色 + `onSecondaryContainer` 文字，圆角 `KusicShapes.extraSmall`。
   - 红心按钮点击时：触发 `LocalHapticFeedback.current.performHapticFeedback(HapticFeedbackType.LongPress)`，并用 `animateFloatAsState(bouncySpring())` 做一个短暂的缩放弹跳反馈。
   - 在调用方 `LazyColumn` 的 `items(key = { it.id })` 中给 `TrackRow` 传入 `Modifier.animateItem()`，过滤与列表刷新时自动丝滑位移。
2. **`PlaylistCard.kt`**（推荐歌单卡片）：
   - 去掉旧版生硬的边框大卡片，采用主流现代无框设计：上方 `148.dp × 148.dp` 纯净封面（`KusicShapes.medium`），封面右下角叠一枚半透明黑底胶囊（`Color.Black.copy(alpha = 0.52f)`，白字 `labelSmall` 显示播放量，如 `128万`）；下方直接放 2 行歌单名（`bodyMedium` Medium，行高 18sp）。
3. **`QueueBottomSheet.kt` 与 `QualityPickerSheet.kt`（修复关闭动画）**：
   - 统一改为组件内部托管 `val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)`，并封装关闭函数：
     ```kotlin
     fun dismissAnimated() {
         scope.launch { sheetState.hide() }.invokeOnCompletion {
             if (!sheetState.isVisible) onDismiss()
         }
     }
     ```
   - 弹窗内点击切歌、点击音质项或点击系统返回时，均调用 `dismissAnimated()`，彻底修复旧版瞬间消失的割裂感。
   - 弹窗顶部统一圆角 `RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)`，底色 `surfaceContainerHigh`，使用 M3 默认居中拖拽条（`DragHandle`）。
   - `QueueBottomSheet` 打开时通过 `LaunchedEffect(Unit)` 自动将当前播放曲目滚入可见区域，并高亮当前行（与 `TrackRow` 同款柔和 `primaryContainer` 胶囊底色）。

---

## 6. 逐页视觉与交互重设计（5 个页面）

### 6.1 首页 `HomeScreen`

- **顶部栏**（加 `statusBarsPadding()`）：
  - 左侧：品牌标题 `"Kusic"`（`headlineMedium` Bold，字间距 `-0.5sp`）。
  - 右侧：用户头像胶囊（`Surface(shape = CircleShape, color = surfaceContainerHigh)`，内含 32dp 头像 + 昵称/“登录”文字）。
    - 未登录点击跳转 `login`。
    - 已登录点击弹出紧凑 `DropdownMenu`（显示昵称、VIP 状态、“退出登录”选项；点退出登录弹出 `AlertDialog` 二次确认，修复旧版一点就退出的误触风险）。
- **搜索入口**：高 `52.dp` 的全胶囊搜索栏（`KusicShapes.extraLarge`，`surfaceContainerHigh`），左侧 `Icons.Rounded.Search`，中间 `"搜索歌曲、歌手或专辑"`。
- **下拉刷新**：用 Material 3 `PullToRefreshBox` 包裹整页 `LazyColumn`（Compose BOM 2024.10.01 已内置 `androidx.compose.material3.pulltorefresh.PullToRefreshBox`）。
- **我的歌单区块**：
  - 标题行：`"我的歌单"`（`titleMedium`）+ 右侧总数（`bodySmall` `onSurfaceVariant`）。
  - 加载中且列表为空：展示 3 条 `PlaylistRowSkeleton`（替代“加载中…”纯文本）。
  - 未登录：展示柔和 `primaryContainer` 圆角卡片（`KusicShapes.medium`），左侧音符图标、文案“登录网易云，同步你的歌单与红心”、右侧胶囊“去登录”按钮。
  - 已登录：每行封面 `56.dp` 圆角 `12.dp`，歌单名 `bodyLarge`，副标题 `"{N} 首 · {播放量}"`，右侧淡色 `ChevronRight` 箭头。
- **推荐歌单区块**：
  - `LazyRow(horizontalArrangement = spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 16.dp))`（横向出血滚动，不截断左右边缘！）。
  - 加载中展示 3 张 `PlaylistCardSkeleton`。

### 6.2 歌单详情 `PlaylistDetailScreen`

- **随滚动渐显的沉浸顶栏**：
  - 使用 `Box` 叠放 `LazyColumn` 与顶部固定 `TopBar`（带 `statusBarsPadding()`）。
  - 通过 `val showBarTitle by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }` 控制顶栏背景色（`Color.Transparent` ↔ `surfaceContainer`）与歌单标题透明度（`animateFloatAsState`），向上滑动时自然过渡成紧凑顶栏。
- **歌单头图区**：
  - 顶部背景带一层柔和垂向渐变（`primaryContainer.copy(alpha = 0.28f)` -> `Color.Transparent`），与顶栏无缝衔接。
  - 左侧 `116.dp` 大封面（`KusicShapes.medium`，微阴影 `4.dp`），右侧歌单名（最多 2 行）+ 创建者 + 简介（最多 2 行）。
  - 操作行：主胶囊按钮 `Button("播放全部")`（含播放图标与曲目数）+ 紧凑过滤输入框（高 `46.dp` 胶囊形，带一键清空图标）。
- **列表与状态切换**：
  - 加载态展示 6 条 `TrackRowSkeleton`；列表与空态切换用 `AnimatedContent`；`TrackRow` 启用 `Modifier.animateItem()`。

### 6.3 搜索 `SearchScreen`

- **顶部搜索栏**（加 `statusBarsPadding()`）：返回按钮 + 一体化胶囊 `BasicTextField` / `TextField`（去硬边框，底色 `surfaceContainerHigh`，圆角 `26.dp`，带右侧一键清空 `Close` 图标）。
- **状态区 `AnimatedContent`**：
  - 未搜索：有历史时显示“搜索历史”标题 + 右侧“清空”文本按钮 + `FlowRow` 折行 `SuggestionChip`；下方居中温和提示图标与文案。
  - 搜索中：展示 6 条 `TrackRowSkeleton`。
  - 无结果：居中 `Icons.Rounded.SearchOff`（48dp，低透明度）+ “没有找到相关歌曲”。
  - 有结果：`LazyColumn` 渲染升级版 `TrackRow`（底部预留悬浮胶囊安全距）。

### 6.4 全屏播放器 `PlayerScreen`（核心门面）

采用主流音乐播放器黄金三段式人体工学布局，兼顾大屏与单手操作：

```text
Box(fillMaxSize)
├─ 背景层：surface 底色 + 顶部柔和径向微光（primaryContainer alpha 0.30 -> Transparent）
└─ Column(fillMaxSize, statusBarsPadding(), navigationBarsPadding())
   ├─ 顶栏（高 56dp）：
   │   ├─ 左：IconButton(KeyboardArrowDown) 收起播放器
   │   ├─ 中：Column(CenterHorizontally) 顶部小字 "正在播放" (labelSmall)
   │   └─ 右：音质胶囊按钮（surfaceContainerHigh，如 "SQ" / "极高"，点击弹 QualityPickerSheet）
   ├─ 中部核心区（weight = 1f）：AnimatedContent(targetState = showLyrics, fade + scale 0.96f..1f)
   │   ├─ [封面态] Column(Center, clickable { showLyrics = true })
   │   │   ├─ 封面：fillMaxWidth(0.80f).aspectRatio(1f)，最大 320dp，KusicShapes.large (24dp)
   │   │   │   动效：scale = animateFloatAsState(if (isPlaying) 1.0f else 0.90f, crispSpring())
   │   │   │        shadow = animateDpAsState(if (isPlaying) 16.dp else 4.dp)
   │   │   ├─ 缓冲态：封面中心叠加半透明圆形底 + 轻量 CircularProgressIndicator
   │   │   └─ 若 trialEndSec != null：封面下方 12dp 显示胶囊 "VIP 试听 ${trialEndSec} 秒"
   │   └─ [歌词态] Box(fillMaxSize)
   │       ├─ 升级版 LyricView（上下羽化遮罩 + 居中高亮放大 + 点击跳转）
   │       └─ 右下角悬浮小胶囊组："译" 开关（选中 primaryContainer）+ "封面" 切回按钮
   ├─ 歌曲信息与红心行（padding horizontal = 24dp, bottom = 8dp）：
   │   ├─ 左 Column(weight = 1f)：歌名 (titleLarge Bold 1行) + 歌手 (bodyMedium onSurfaceVariant 1行)
   │   └─ 右：带弹簧缩放与触感反馈的红心 IconButton
   ├─ 进度条独立区块 PlaybackProgressSection（padding horizontal = 20dp）：
   │   ├─ M3 Slider + 下方左右对齐等宽时间行（tnum）
   │   └─ 独立收集 positionMs，彻底隔离 200ms 刷新！
   └─ 主控区（padding horizontal = 20dp, top = 8dp, bottom = 20dp, SpaceBetween, CenterVertically）：
       ├─ 播放模式 IconButton（AnimatedContent 切换 Repeat / RepeatOne / Shuffle）
       ├─ 上一首 IconButton（32dp 图标）
       ├─ 【招牌交互】M3 Expressive 形变大播放键：
       │   Surface(size = 72.dp, color = primary,
       │           shape = RoundedCornerShape(animateDpAsState(if (isPlaying) 22.dp else 36.dp)))
       │   内部 AnimatedContent(isPlaying) 切换 Pause / PlayArrow（36dp onPrimary）
       ├─ 下一首 IconButton（32dp 图标）
       └─ 播放队列 IconButton（打开平滑收起的 QueueBottomSheet）
```

### 6.5 歌词视图 `LyricView.kt` 升级规格

1. **上下边缘渐隐羽化遮罩**（纯 Compose，零第三方库）：
   - 在 `LazyColumn` 上叠加 `Modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)` 与 `drawWithContent`：先 `drawContent()`，再用 `Brush.verticalGradient`（0% 透明 -> 14% 纯黑 -> 86% 纯黑 -> 100% 透明）以 `BlendMode.DstIn` 绘制遮罩，歌词滚动进出顶部/底部时自然羽化消失。
2. **局部平滑高亮动效（防长列表卡顿）**：
   - 计算 `activeIndex` 用 `remember(lyrics, positionMs)`。
   - 对每一行，仅根据 `isActive` 做 `animateColorAsState`（`onSurface` vs `onSurfaceVariant.copy(alpha = 0.45f)`）与 `animateFloatAsState`（`scale` `1.06f` vs `1.0f`，通过 `Modifier.graphicsLayer { scaleX = scale; scaleY = scale }` 应用，**不修改 `fontSize`**，避免触发文本重新测量排版导致掉帧！）。
   - 译文显示开关使用 `AnimatedVisibility(visible = showTranslation && line.translation.isNotBlank())`。
3. **点击跳转与拖动防抢焦**：点击任意行触发轻触感 + `onSeekTo(line.timeMs)`；用户拖动时暂停自动回滚，松手 1.5 秒后再恢复跟随当前行。

### 6.6 登录页 `LoginScreen`

- 顶栏增加 `statusBarsPadding()`。
- Tab 切换改用 M3 `SingleChoiceSegmentedButtonRow`（现代胶囊分段开关），下方内容用 `AnimatedContent` 平滑切换。
- 二维码卡片（圆角 `20.dp`，柔和阴影）用 `Crossfade` 淡入；状态为 `EXPIRED` 时在二维码上方叠半透明暗遮罩 + 居中胶囊“点击刷新”按钮；保存相册与错误信息改走 `Snackbar`。

---

## 7. 性能红线（针对 200ms 进度刷新的防卡顿规范）

编码 LLM 在实现播放页与 MiniPlayer 时必须遵守以下 3 条规则：

1. **隔离高频 `positionMs`**：`PlayerScreen` 与 `MiniPlayerBar` 的外层不要直接读取 `positionMs`；拆出独立的 `PlaybackProgressSection(positionMsProvider: () -> Long, durationMs: Long, ...)` 与 `MiniProgressLine(...)`，把 200ms 重组范围死死锁在进度条和 2 个时间 `Text` 内。
2. **歌词缩放只用 `graphicsLayer`**：严禁对歌词 `fontSize` 做动画插值（会导致每帧文字重排）；统一固定字号（17sp Bold / Medium），用 `graphicsLayer { scaleX; scaleY; alpha }` 实现放大高亮。
3. **所有 `LazyColumn` 必须提供稳定 `key`**：`items(tracks, key = { it.id })`、`itemsIndexed(lyrics, key = { idx, line -> "${idx}_${line.timeMs}" })`，否则 `animateItem()` 和滚动性能会严重退化。

---

## 8. 分阶段实施路线图（发给 DeepSeek 的 5 步执行手册）

严格按以下 5 个 UI-Phase 逐一推进，每阶段在阿里云本地跑通 `gradle compileDebugKotlin` / `gradle assembleDebug` 并 `git commit` 后再进入下一阶段。

| Phase | 目标 | 本阶段创建/修改的文件 | 阿里云本地验收命令 |
|---|---|---|---|
| **UI-Phase 1** | 主题、Token、Edge-to-Edge、Coil 与试听字段 | `ui/theme/KusicTokens.kt`, `ui/theme/KusicTheme.kt`, `res/values/themes.xml`, `res/values-night/themes.xml`, `MainActivity.kt`, `KusicApp.kt`, `player/PlaybackState.kt`, `player/PlaybackController.kt` | `gradle compileDebugKotlin` |
| **UI-Phase 2** | 共享基础组件与弹窗动画修复 | `ui/components/KusicImage.kt`, `ui/components/EqualizerIndicator.kt`, `ui/components/ShimmerBox.kt`, `ui/components/TrackRow.kt`, `ui/components/PlaylistCard.kt`, `ui/components/QueueBottomSheet.kt`, `ui/components/QualityPickerSheet.kt` | `gradle compileDebugKotlin` |
| **UI-Phase 3** | 全局悬浮胶囊与导航转场重构 | `ui/components/MiniPlayerBar.kt`, `ui/navigation/KusicNavHost.kt` | `gradle compileDebugKotlin` |
| **UI-Phase 4** | 首页、歌单详情、搜索、登录页重设计 | `ui/screens/home/*`, `ui/screens/playlist/*`, `ui/screens/search/*`, `ui/screens/login/*` | `gradle compileDebugKotlin` |
| **UI-Phase 5** | 全屏播放器与羽化歌词重设计 + 整包验证 | `ui/screens/player/PlayerScreen.kt`, `ui/screens/player/LyricView.kt` | `gradle testDebugUnitTest && gradle assembleDebug` |

### 给 DeepSeek 的每阶段标准提示词模板

```text
请严格阅读设计文档 kusic_v1_1_ui_design.md 的第 X 节和 UI-Phase N 要求。
红线约束：
1. 严禁新增任何外部依赖（禁止改动 gradle/libs.versions.toml、settings.gradle.kts、gradle-wrapper.properties）。
2. 禁止使用实验性 SharedTransitionLayout；所有圆角、颜色、动画时长必须引用 KusicShapes / MaterialTheme.colorScheme / KusicMotion。
3. 严禁破坏 v1.0 已有业务功能（登录、歌单、搜索、后台播放、切歌、歌词跳转、听歌上报）。
4. 只创建或修改 UI-Phase N 列表中的文件。
5. 完成后立即在阿里云本机运行 `<验收命令>`（使用 `gradle`，不要跑 `./gradlew`），确保退出码为 0 后再汇报结果。
```
