# Kusic v1.0 UI 构成与动画现状详解

> 适用版本：Phase 6 完成后的 v1.0 基线（`6750ba3` 起）。
> 用途：作为后续「界面与动画优化设计」的现状底稿；所有尺寸、Compose 结构、交互动画均以当前源码为准。
> 技术栈：Kotlin 2.0.21 + Jetpack Compose（Compose BOM 2024.10.01 / Material 3）+ Navigation Compose 2.8.3 + Coil 2.7.0 + Media3 1.4.1；单 Activity；无 Hilt/KSP；图标全部来自 `material-icons-extended` 的 `Icons.Rounded.*`。

---

## 1. 顶层入口与全局骨架

### 1.1 MainActivity

`app/src/main/java/com/kusic/app/MainActivity.kt`

- `ComponentActivity`，未调用 `enableEdgeToEdge()`；XML 主题 `Theme.Kusic` 继承 `android:Theme.Material.Light.NoActionBar`（`res/values/themes.xml`，只有浅色 XML 主题）。
- 取得 `(application as KusicApp).container` 后放入 `setContent { KusicTheme { KusicNavHost(container) } }`。
- Android 13+ 启动时申请 `POST_NOTIFICATIONS` 运行时权限（`registerForActivityResult(RequestPermission)`）。
- 没有自定义启动页 / SplashScreen API。

### 1.2 主题：`ui/theme/KusicTheme.kt`

`KusicTheme(darkTheme = isSystemInDarkTheme())` 只提供 `MaterialTheme(colorScheme, typography)`，不启用动态取色（Dynamic Color）。

**浅色配色（lightColorScheme，仅列非默认项）**

| Token | 颜色 |
|---|---|
| primary / onPrimary | `#5B5BD6` / `White` |
| primaryContainer / onPrimaryContainer | `#E3E1FF` / `#17155B` |
| secondary / onSecondary | `#00897B` / `White` |
| secondaryContainer / onSecondaryContainer | `#B2DFDB` / `#00251F` |
| tertiary | `#D81B60` |
| background / onBackground | `#FBF8FF` / `#1B1B21` |
| surface / onSurface | `#FBF8FF` / `#1B1B21` |
| surfaceVariant / onSurfaceVariant | `#E4E1EC` / `#47464F` |

**深色配色（darkColorScheme）**

| Token | 颜色 |
|---|---|
| primary / onPrimary | `#BFC1FF` / `#2A2890` |
| primaryContainer / onPrimaryContainer | `#4241AB` / `#E3E1FF` |
| secondary / onSecondary | `#80CBC4` / `#003731` |
| secondaryContainer / onSecondaryContainer | `#005048` / `#B2DFDB` |
| tertiary | `#FFB1C8` |
| background / onBackground | `#131318` / `#E5E1E9` |
| surface / onSurface | `#131318` / `#E5E1E9` |
| surfaceVariant / onSurfaceVariant | `#47464F` / `#C8C5D0` |

**字体（覆盖 Typography 的 6 项，其余用 Material3 默认）**

| 样式 | 字号 / 字重 |
|---|---|
| titleLarge | 22sp SemiBold |
| titleMedium | 16sp SemiBold |
| bodyLarge | 16sp（默认字重） |
| bodyMedium | 14sp |
| bodySmall | 12sp |
| labelSmall | 11sp Medium |

没有自定义 Shape 系统；圆角均为组件内联 `RoundedCornerShape`。

### 1.3 导航骨架：`ui/navigation/KusicNavHost.kt`

```text
KusicNavHost(container)
└─ Scaffold(
     bottomBar = 条件显示 MiniPlayerBar,
     containerColor 默认 = surface
   ) { innerPadding →
     NavHost(modifier = padding(innerPadding), startDestination = "home")
   }
```

**路由表**

| 路由 | 页面 | 参数 | 进入方式 | 返回处理 |
|---|---|---|---|---|
| `home` | HomeScreen | — | 启动页 | — |
| `playlist/{id}/{name}` | PlaylistDetailScreen | `id: Long`、`name: String`；跳转前 `Uri.encode(playlist.name)` | 首页歌单点击 | 顶栏返回 / 系统返回 `popBackStack` |
| `search` | SearchScreen | — | 首页搜索入口 | 顶栏返回 / 系统返回 |
| `player` | PlayerScreen | — | MiniPlayerBar 整条或队列按钮 | 顶栏返回 / 系统返回 |
| `login` | LoginScreen | — | 首页登录入口/引导卡片 | 顶栏返回；登录成功 `popBackStack` |

- **MiniPlayerBar 显示条件**（每次导航栈变化实时计算）：
  `playbackState.currentTrack != null && currentRoute != "player" && currentRoute != "login"`。
  满足时作为 `Scaffold` 的 `bottomBar` 固定在底部；不满足时直接不组合（**无进出场动画**）。
- 没有底部导航栏、TopAppBar、FAB、SnackbarHost。
- `NavHost` 未传任何 `enterTransition / exitTransition / popEnterTransition / popExitTransition`，沿用 Navigation Compose 2.8.3 默认过渡（淡入淡出）；未使用共享元素/滑动转场。页面间也没有 `AnimatedContent` 包装。
- 所有页面内部自己处理顶部返回行（`IconButton(Icons.Rounded.ArrowBack)`），没有依赖系统 TopAppBar。

### 1.4 页面级状态与刷新节奏（直接决定 UI 何时重绘）

- 所有 ViewModel 继承 `AndroidViewModel`，从 `KusicApp.container` 取依赖；页面用 `viewModel()` 默认工厂获取，`collectAsStateWithLifecycle()` 收集单个 `StateFlow<UiState>`。
- 播放状态统一由 `PlaybackController.state: StateFlow<PlaybackState>` 提供：
  - 每 **200ms** 的 tick 在主线程更新 `positionMs` / `durationMs`（仅 `isPlaying == true` 且存在当前曲时）。
  - `seekTo` 后 900ms 内、若播放器回报位置与目标差 ≥1200ms，`positionMs` 继续显示目标值（防进度条回弹）。
  - 剩余 1~15s 且曲目 >18s 时后台预取下一首 URL；曲终自动切歌或单曲循环。
- `LyricView` 的当前行由 `positionMs + 120ms` 计算；所以歌词高亮随 200ms tick 变化。
- 首页 `LaunchedEffect(Unit)` 每次进入组合都会 `loadAndRefresh()`（重建时也会触发）；歌单页 `LaunchedEffect(playlistId)`；登录页 `LaunchedEffect(Unit)` 首次进入自动出码。
- 登录、收藏、切歌等操作都是 suspend 网络调用回来再一次性 `_state.update`，**没有任何占位/错峰/过渡动画**，UI 是「瞬时切换」。

---

## 2. 共享组件（`ui/components/`）

### 2.1 `MiniPlayerBar.kt`

```text
Surface(tonalElevation=3dp, shadowElevation=3dp, color=surface)
└─ Row(fillMaxWidth, height=64dp, clickable, padding horizontal=12dp, CenterVertically)
   ├─ AsyncImage 封面 44dp，圆角 8dp，背景 surfaceVariant（Coil，无 crossfade）
   ├─ Spacer 12dp
   ├─ Column(weight=1) : 歌名 bodyLarge Medium 1 行省略；歌手 bodySmall onSurfaceVariant 1 行省略
   ├─ IconButton 播放/暂停（Icons.Rounded.PlayArrow / Pause，切换瞬时）
   └─ IconButton 队列（Icons.Rounded.QueueMusic）
```

- 无进度线、无封面点击反馈、无高度/透明度动画；整条 `clickable` 有默认 ripple。
- 点击整条或队列按钮都 `navigate("player")`。

### 2.2 `TrackRow.kt`

```text
Row(fillMaxWidth, clickable, padding h16 v8, CenterVertically)
├─ AsyncImage 封面 48dp 圆角 8dp，背景 surfaceVariant
├─ Spacer 12dp
├─ Column(weight=1)
│  ├─ Row(CenterVertically)
│  │  ├─ 歌名 bodyLarge，单行省略，weight(1f, fill=false)
│  │  │   颜色：isCurrent ? primary : onSurface
│  │  │   字重：isCurrent && isPlaying ? SemiBold : Normal
│  │  └─ if (track.isVip) : Spacer 6dp + Surface(圆角 4dp, primaryContainer)
│  │       └─ Text("VIP", labelSmall, onPrimaryContainer, padding h4 v1)
│  └─ 歌手 bodyMedium，onSurfaceVariant，单行省略
└─ if (onToggleLike != null) IconButton(48dp)：Favorite / FavoriteBorder
     tint：liked ? primary : onSurfaceVariant
```

- `isVip = fee == 1 || fee == 8`（1=VIP 歌曲，8=非会员低音质/会员高音质）。
- 点击整行 = 播放；红心点击 = 收藏切换。无 item 动画、无按压缩放、无高亮背景块（仅歌名变色/加粗和红心变色）。

### 2.3 `PlaylistCard.kt`

```text
Card(圆角 12dp, clickable)
└─ Column
   ├─ AsyncImage 封面宽高比 1:1（fillMaxWidth），背景 surfaceVariant
   └─ Column(padding 8dp, spacedBy 2dp)
      ├─ 歌单名 bodyMedium Medium，最多 2 行省略
      └─ 元信息 labelSmall onSurfaceVariant："{曲目数} 首" 或 "{曲目数} 首 · {播放量}"
```

- 首页推荐歌单里固定宽 `140dp`，`LazyRow` 间距 12dp。
- 封面无占位图/无加载过渡。

### 2.4 `QueueBottomSheet.kt`

```text
ModalBottomSheet(onDismissRequest = onDismiss)
└─ Column(padding h16, bottom 24dp)
   ├─ Row : Text("播放队列 · N 首", titleMedium, weight=1) + TextButton(playMode.label)
   └─ LazyColumn(heightIn max=420dp)
      └─ itemsIndexed(queue) : Row(clickable, padding v10)
         ├─ 序号 Text(index+1, bodySmall, onSurfaceVariant, width=28dp)
         └─ Column(weight=1)：歌名 bodyLarge（当前曲 primary + SemiBold）
                              歌手 bodySmall onSurfaceVariant
```

- `ModalBottomSheet` 的滑入/遮罩淡入用 Material3 默认动画；但打开/关闭由父级 `if (showQueueSheet)` 控制：**关闭时直接 `showQueueSheet = false` 从组合中移除，不会播放收起动画**（队列项点击、切换模式等也如此）。
- 点歌 -> `viewModel.selectTrack(track)` -> `PlaybackController.selectTrack`（保持当前队列顺序定位）。

### 2.5 `QualityPickerSheet.kt`

```text
ModalBottomSheet(onDismissRequest = onDismiss)
└─ Column(padding h16, bottom 24dp)
   ├─ Text("音质选择", titleMedium, padding bottom 8dp)
   └─ AudioQuality.entries（7 档）逐行：
      Row(fillMaxWidth, clip 圆角 8dp, clickable, padding v8, CenterVertically)
      ├─ RadioButton(selected = quality == currentTarget)
      └─ Column(weight=1)
         ├─ Row：displayName bodyLarge + if (requiresVip) "VIP" labelSmall primary
         └─ if (actualQuality == quality) Text("当前生效", labelSmall, secondary)
```

- 选中当前音质点击后父级立刻关闭弹窗（`showQualitySheet = false`），无额外动画。
- 7 档：标准 / 较高 / 极高 / 无损 / Hi-Res / 高清臻音 / 超清母带（各自带 VIP 标记）。

---

## 3. 页面构成（逐页 Compose 树 + 尺寸/颜色）

### 3.1 首页 `HomeScreen`（`ui/screens/home/`）

```text
LazyColumn(fillMaxSize, contentPadding=16dp, verticalArrangement=spacedBy(16dp))
├─ item1 HomeHeader : Row(fillMaxWidth, CenterVertically)
│  ├─ 头像 40dp 圆形：AsyncImage 或 Surface(CircleShape, surfaceVariant)+Person 图标
│  ├─ Spacer 12dp
│  ├─ Column(weight=1)：昵称 bodyLarge Medium 单行省略；
│  │   if (isLoggedIn && isVip) "网易云 VIP" labelSmall primary
│  └─ 已登录：IconButton(Logout)；未登录：TextButton("登录")
├─ item2 SearchEntry : Surface(fillMaxWidth, clickable, 圆角 24dp, surfaceVariant)
│  └─ Row(padding h16 v12, spacedBy 8) : Search 图标 + Text("搜索歌曲 / 歌手 / 歌单", onSurfaceVariant)
├─ item3 我的歌单 : Column(spacedBy 8)
│  ├─ Text("我的歌单", titleMedium)
│  ├─ 未登录 → Card(fillMaxWidth) { Column(padding 16, spacedBy 8) { Text("登录后查看你的歌单", bodyLarge); Button("去登录") } }
│  ├─ 已登录且空 → Text(if isLoading "加载中…" else "暂无歌单", bodyMedium, onSurfaceVariant)
│  └─ 已登录有数据 → 逐个 PlaylistRowItem：
│     Row(fillMaxWidth, clickable, padding v6, CenterVertically)
│     ├─ AsyncImage 封面 56dp 圆角 8dp
│     ├─ Spacer 12dp
│     └─ Column(weight=1)：歌单名 bodyLarge 1 行；"{N} 首 · {x}播放" bodySmall onSurfaceVariant
├─ item4 推荐歌单 : Column(spacedBy 8)
│  ├─ Text("推荐歌单", titleMedium)
│  └─ 非空 → LazyRow(spacedBy 12dp) { PlaylistCard(width=140dp) }（空则显示"加载中…/暂无推荐"文本）
└─ 可选 item：errorMessage Text(error, bodyMedium)
```

- 状态：`HomeUiState(user, myPlaylists, discoverPlaylists, isLoading, errorMessage)`。
- 加载时没有任何骨架屏/下拉刷新，仅文案切换；头像与封面为 Coil 默认加载（无占位/无淡入）。
- 退出登录：Logout 按钮直接清状态，无确认弹窗。

### 3.2 歌单详情 `PlaylistDetailScreen`（`ui/screens/playlist/`）

```text
Column(fillMaxSize)
├─ Row(padding h4 v4, CenterVertically)
│  ├─ IconButton(ArrowBack)
│  └─ Text(歌单名, titleMedium, weight=1, 1 行省略)
└─ LazyColumn(fillMaxSize, contentPadding bottom 24dp)
   ├─ PlaylistHeader : Row(fillMaxWidth, padding 16dp, CenterVertically)
   │  ├─ AsyncImage 封面 108dp 圆角 12dp 背景 surfaceVariant
   │  ├─ Spacer 16dp
   │  └─ Column(weight=1, spacedBy 4dp)
   │     ├─ 歌单名 titleMedium 最多 2 行
   │     ├─ 创建者 bodySmall onSurfaceVariant（非空才显示）
   │     ├─ 简介 bodySmall onSurfaceVariant 最多 3 行
   │     ├─ Spacer 4dp
   │     └─ Button("播放全部（N，disabled 当空）")：PlayArrow 18dp + Spacer 6dp + 文本
   ├─ OutlinedTextField 过滤框(fillMaxWidth, padding h16 v8, singleLine, 圆角默认)
   │      leadingIcon=Search，"在歌单中搜索"，150ms 防抖（仅影响 displayedTracks）
   ├─ 状态分支：
   │  ├─ isLoading && tracks 空 → Box(fillMaxWidth, padding 32, Center) { CircularProgressIndicator() }
   │  ├─ displayedTracks 空 → Text(居中, padding 24, onSurfaceVariant)："暂无歌曲"/"没有匹配的歌曲"
   │  └─ 非空 → items(displayedTracks) { TrackRow(...) }
   └─ 可选 item：errorMessage Text(error, padding 16)
```

- 列表项高亮当前曲、红心状态来自 `likedSongIds`；`playTrack`/`playAll` 用**完整 tracks**作为播放队列（过滤只影响显示列表）。
- 封面、简介、标题在缓存命中后立即出现；刷新完成后列表一次性替换（无 diff 动画）。

### 3.3 搜索 `SearchScreen`（`ui/screens/search/`）

```text
Column(fillMaxSize)
├─ Row(fillMaxWidth, padding 8dp, CenterVertically)
│  ├─ IconButton(ArrowBack)
│  └─ OutlinedTextField(weight=1, singleLine, placeholder="搜索歌曲 / 歌手",
│        imeAction=Search，onSearch -> viewModel.search()，trailingIcon=IconButton(Search))
└─ 内容区 when：
   ├─ isSearching → Box(fillMaxSize, Center) { CircularProgressIndicator() }
   ├─ !hasSearched → Column(fillMaxSize, padding 16, spacedBy 12)
   │  ├─ 若有 history：Text("搜索历史", titleMedium) + LazyRow(spacedBy 8) { SuggestionChip }
   │  └─ Text("输入关键词后按回车搜索歌曲", onSurfaceVariant)
   ├─ results 空 → Box(fillMaxSize, padding 24, Center) { Text("未找到相关歌曲") }
   └─ 有结果 → LazyColumn { items(results) { TrackRow(...) } }
```

- 搜索历史只保存在 ViewModel 内存（最多 10 条、去重、最新在前），没有持久化与清除按钮。
- 点击结果 -> `playbackController.playTrack(track, results, 0L)`，即搜索结果作为队列。

### 3.4 播放器 `PlayerScreen`（`ui/screens/player/`）

```text
Column(fillMaxSize)
├─ 顶栏 Row(fillMaxWidth, padding h4 v4, CenterVertically)
│  ├─ IconButton(ArrowBack)
│  ├─ Column(weight=1)：歌名 titleMedium 1 行省略；歌手 bodySmall onSurfaceVariant 1 行
│  ├─ TextButton("译")，文字色：showTranslation ? primary : onSurfaceVariant（切换译文）
│  ├─ Surface(圆角 6dp, primaryContainer, clickable -> 打开音质弹窗)
│  │  └─ Text(badgeText, labelSmall, onPrimaryContainer, padding h8 v4)
│  └─ Spacer 8dp
├─ 中部 Box(weight=1, fillMaxWidth, Center)
│  ├─ currentTrack == null → Text("暂无播放", onSurfaceVariant)
│  ├─ showLyrics == true →
│  │  ├─ LyricView(fillMaxSize)（见 3.6）
│  │  └─ TextButton("封面", align TopEnd)（切回封面）
│  ├─ showLyrics == false →
│  │  └─ Column(fillMaxSize, clickable { showLyrics = true }, Center, CenterHorizontally)
│  │     ├─ AsyncImage 大封面 260dp 圆角 16dp 背景 surfaceVariant
│  │     ├─ Spacer 12dp
│  │     └─ Text("点击封面查看歌词", bodySmall onSurfaceVariant)
│  └─ isBuffering 时覆盖居中 CircularProgressIndicator()
├─ 可选 errorMessage Text(error, bodySmall, padding h16 v4)
├─ Slider（进度）：本地 isDragging / dragValue；valueRange 0..max(duration,1)；padding h16
│   拖动中显示 dragValue；松手 seekTo(dragValue)；播放中每 200ms 随 positionMs 更新
├─ 时间行 Row(fillMaxWidth, padding h20, SpaceBetween)：formatTime(position) / formatTime(duration)，labelSmall
└─ 控制行 Row(fillMaxWidth, padding h8 v8, SpaceEvenly, CenterVertically)
   ├─ IconButton 播放模式：Repeat / RepeatOne / Shuffle（按 playMode）
   ├─ IconButton 上一首（SkipPrevious）
   ├─ IconButton 播放/暂停：按钮 64dp，图标 44dp，tint primary（PlayArrow / Pause）
   ├─ IconButton 下一首（SkipNext）
   ├─ IconButton 红心（Favorite / FavoriteBorder，liked ? primary : onSurfaceVariant）
   └─ IconButton 队列（QueueMusic -> showQueueSheet = true）
```

- 弹窗：`QualityPickerSheet` / `QueueBottomSheet` 用 `if (show)` 条件组合。
- `state.message` 通过 `LaunchedEffect(state.message)` 弹系统 `Toast`（例如“登录后才能收藏歌曲”“操作失败，请稍后重试”）。
- 封面↔歌词是 `if/else` 硬切换，无任何过渡；播放/暂停、红心、模式按钮图标直接替换。
- 进度条完全由 200ms 状态更新驱动，没有插值动画。

### 3.5 登录 `LoginScreen`（`ui/screens/login/`）

```text
Column(fillMaxSize)
├─ Row(padding h4 v4, CenterVertically) : IconButton(ArrowBack) + Text("登录网易云音乐", titleMedium)
├─ TabRow(selectedTabIndex) : Tab("扫码登录") / Tab("Cookie 登录")（Material3 默认 TabRow 指示器动画）
└─ when(selectedTab)
   ├─ QrLoginPanel：Column(fillMaxWidth, padding 24, CenterHorizontally, spacedBy 16)
   │  ├─ Box(240dp, clip 圆角 12dp, background White, Center)
   │  │  ├─ LOADING → CircularProgressIndicator()
   │  │  ├─ bitmap != null → Image(ZXing 生成 600px Bitmap, fillMaxSize)
   │  │  └─ 其他 → Text(qrError ?: "二维码不可用", color Black)
   │  ├─ 状态文本 bodyLarge：生成中/等待扫码/已扫码请确认/已过期/登录成功/错误
   │  ├─ EXPIRED 或 ERROR → Button(Refresh 18dp + "刷新二维码")
   │  ├─ 有 bitmap 且非 LOADING → OutlinedButton(Save 18dp + "保存到相册") -> MediaStore 写入 Pictures/Kusic，Toast 结果
   │  └─ 说明文本 bodyMedium onSurfaceVariant："使用网易云音乐 App 扫描二维码登录"
   └─ CookieLoginPanel：Column(fillMaxWidth, padding 24, spacedBy 12)
      ├─ Text("粘贴 MUSIC_U Cookie 值", titleMedium)
      ├─ OutlinedTextField(fillMaxWidth, heightIn min 120dp, minLines 4, maxLines 8, placeholder)
      ├─ 可选 cookieError Text(error)
      ├─ Button(fillMaxWidth, enabled=!isVerifyingCookie)：验证中显示 18dp spinner + "验证登录"
      └─ 说明文本 bodySmall onSurfaceVariant
```

- 二维码过期只在文案+按钮层面表现，没有遮罩层；刷新会重新请求 key 并替换 bitmap（**替换无过渡**）。
- 保存相册结果用 Toast 反馈。
- `LaunchedEffect(state.isLoggedIn)` 在成功时回调 `onLoginSuccess()`（NavHost 里 `popBackStack()`）。

### 3.6 歌词 `LyricView`（`ui/screens/player/LyricView.kt`）

```text
if (lyrics.isEmpty()) → Box(fillMaxSize, Center) { Text("暂无歌词", onSurfaceVariant) }
BoxWithConstraints(fillMaxSize) {
  verticalPadding = maxHeight * 0.4f
  LazyColumn(state=listState, fillMaxSize,
             contentPadding = PaddingValues(top=verticalPadding, bottom=verticalPadding)) {
    itemsIndexed(lyrics) { index, line ->
      Column(fillMaxWidth, clickable { onSeekTo(line.timeMs) },
             padding h24 v8, CenterHorizontally) {
        Text(line.text,
             active ? 18sp + FontWeight.Bold + onSurface
                    : 15sp + Normal + onSurfaceVariant(alpha=0.6f),
             textAlign = Center)
        if (showTranslation && translation 非空) {
          Text(translation, 13sp,
               active ? primary : onSurfaceVariant(alpha=0.7f), Center, top padding 2dp)
        }
      }
    }
  }
}
```

- `activeIndex = lyrics.indexOfLast { it.timeMs <= positionMs + 120L }.coerceAtLeast(0)`。
- 自动滚动：`val isDragged by listState.interactionSource.collectIsDraggedAsState()`；
  `LaunchedEffect(activeIndex, isDragged) { if (!isDragged) listState.animateScrollToItem(activeIndex) }`。
  —— 这是全应用**唯一一个显式编写的动画调用**（默认弹簧/补间，无自定义 spec）；松手（isDragged 变 false）也会再触发一次滚动对齐。
- 行高亮变化（字号/字重/颜色/译文颜色）瞬变，无逐行动画；上下 40% 留白让首尾行也能居中。

---

## 4. 现有动画 / 动效清单（全部实际存在的）

| # | 位置 | 触发 | 实现来源 | 说明 / 参数 |
|---|---|---|---|---|
| 1 | 页面切换 | 任意 `navigate` / `popBackStack` | Navigation Compose 2.8.3 默认 NavHost 过渡 | 未自定义；默认淡入淡出（约 700ms tween），无滑动/共享元素 |
| 2 | 底部弹窗（Queue / Quality） | 首次进入组合 | Material3 `ModalBottomSheet` 默认 | 从底部滑入 + 遮罩淡入（M3 默认 spring）；**关闭时立即移除组合，不播放收起动画** |
| 3 | 弹窗内 RadioButton | 点击音质项 | Material3 默认 | 选中态切换动画（很短）；随后弹窗被父级直接关闭 |
| 4 | TabRow 指示器 | 切换扫码/Cookie Tab | Material3 `TabRow` 默认 | 指示器位置/宽度默认过渡，未定制 |
| 5 | Slider | 拖动 / 播放进度更新 | Material3 默认 + 200ms 状态刷新 | 拖动时跟手；播放中位置每 200ms 跳一次（约 5Hz），无插值 |
| 6 | CircularProgressIndicator | 首页外各加载态、播放缓冲、验证 Cookie、生成二维码 | Material3 默认无限旋转 | 无自定义尺寸/颜色（部分场景 18dp/2dp 仅 Cookie 按钮内） |
| 7 | 可点击元素 | 点击 | Material3 默认 ripple / state layer | `clickable` / `IconButton` / `Button` / `TextButton` / `OutlinedButton` / `SuggestionChip` / `Card` / `Surface` |
| 8 | 歌词自动滚动 | `activeIndex` 变化且 `isDragged == false` | `LazyListState.animateScrollToItem` | 全应用唯一显式动画；默认动画规格，无平滑跟随中间位置 |
| 9 | Toast | 播放器 `message`、登录保存二维码结果 | Android 系统 Toast | 淡入淡出由系统控制 |
| 10 | 底部弹窗拖动/下滑关闭 | 用户手势 | Material3 `ModalBottomSheet` 默认 | 支持拖动关闭；`onDismissRequest` 后父级置 false |
| 11 | LazyColumn / LazyRow 滚动 | 手势/惯性 | Compose Foundation 默认 fling/overscroll | 无自定义 fling、无 item 出场动画 |

### 4.1 当前**没有**动画（瞬时变化）的部分（优化设计重点）

- **MiniPlayerBar** 出现/消失：直接进入/离开布局，无 `AnimatedVisibility`、无上滑/下滑、无进度线。
- **MiniPlayerBar → PlayerScreen**：普通路由跳转，无「底部栏展开成全屏播放器」的容器变换/共享封面。
- **Player 封面 ↔ 歌词**：`if/else` 硬切换，无淡入淡出/缩放/旋转；播放/暂停无封面动效、无旋转唱片。
- **播放/暂停、上一首/下一首、红心、播放模式**：图标直接替换，无 `AnimatedContent`/缩放/弹跳/旋转。
- **播放进度**：仅 200ms tick 推 `positionMs`，Slider 与时间文本跳动，无平滑插值/缓冲进度。
- **歌词**：行高亮（字号、字重、颜色、译文颜色）瞬变；无 `animateColorAsState` / 字号插值 / 高亮光晕 / 顶部底部渐隐遮罩；自动滚动只按行对齐（无基于当前行内进度的连续滚动）。
- **封面加载**：Coil `AsyncImage` 未开启 crossfade，无 placeholder/error 图，加载完成直接「弹出」。
- **列表数据变化**：歌单/搜索/队列替换无 `Modifier.animateItem()`、无 `AnimatedVisibility` 分组展开/折叠、无骨架屏（首页/歌单只显示“加载中…”文本或全屏 spinner）。
- **搜索状态切换**（历史/加载/无结果/结果）：`when` 硬切，无 `AnimatedContent`。
- **登录**：Tab 内容硬切；二维码获取/刷新/过期无淡入淡出或遮罩动画；保存成功只有 Toast。
- **弹窗关闭动画缺失**：点击队列项/音质项后父级用 `if (show)` 直接移出组合，而不是先 `sheetState.hide()` 再移除；`onDismissRequest` 同样未做异步收起。
- **下拉刷新 / 错误提示**：无 PullToRefresh，错误只是顶部/尾部文本；无 Snackbar。
- **氛围背景 / 动态取色 / 封面主色**：未实现（v1.0 设计明确排除）；页面背景统一 surface。
- **Edge-to-edge / 系统栏**：未启用，状态栏/导航栏使用系统默认；Scaffold 默认 `contentWindowInsets`。
- **转场/共享元素**：整个应用没有使用 `SharedTransitionLayout`、`AnimatedContent`、`Crossfade`、`AnimatedVisibility`、`animate*AsState`、`InfiniteTransition`（除 Material 组件内部自带动画外）。

---

## 5. 数值 / 样式速查表

| 项目 | 数值 |
|---|---|
| MiniPlayerBar | 高 64dp；封面 44dp 圆角 8dp；左右 padding 12dp；图标按钮默认 48dp |
| TrackRow | 水平 padding 16dp、垂直 8dp；封面 48dp 圆角 8dp；间距 12dp；VIP 徽章圆角 4dp、padding h4 v1；红心按钮 48dp |
| PlaylistCard | 卡片圆角 12dp；封面 1:1；内边距 8dp；首页宽度 140dp；行间距 12dp |
| 首页 | 内容 padding 16dp；区块间距 16dp；头像 40dp；搜索框圆角 24dp、padding h16 v12；我的歌单行封面 56dp 圆角 8dp、行垂直 padding 6dp |
| 歌单详情 | 头部 padding 16dp；封面 108dp 圆角 12dp；间距 16dp；简介最多 3 行；过滤框 padding h16 v8；列表底部 padding 24dp |
| 搜索 | 顶行 padding 8dp；历史 chip 间距 8dp；空态 padding 24dp |
| 播放器 | 顶栏 padding h4 v4；封面 260dp 圆角 16dp；播放按钮 64dp、图标 44dp；Slider padding h16；时间行 padding h20；控制行 padding h8 v8；队列列表最大高 420dp |
| 歌词 | 上下 contentPadding = 容器高 × 40%；行 padding h24 v8；当前 18sp Bold / 其他 15sp alpha 0.6；译文 13sp（当前 primary / 其他 alpha 0.7） |
| 登录 | 二维码容器 240dp、圆角 12dp、纯白底；QR 位图 600px；面板 padding 24dp、间距 16dp；Cookie 输入最小高 120dp（4~8 行） |
| Toast 时长 | Android `Toast.LENGTH_SHORT` |

---

## 6. 供优化设计参考：可接入动画的切入点（按页面）

> 以下只列「现状可挂钩的位置」，不含具体方案结论；优化设计可据此逐条取舍。注意 Compose BOM 2024.10.01 已包含 Foundation `animateItem()`（1.7）、`AnimatedContent`/`AnimatedVisibility`/`Crossfade`、`animate*AsState`、`InfiniteTransition`；共享元素转场 `SharedTransitionLayout` 属于实验 API（需 `@OptIn(ExperimentalSharedTransitionApi::class)`）。

1. **全局 / 导航**：NavHost 自定义 `enterTransition/exitTransition`；Player 上滑转场；返回手势预测（predictive back）；MiniPlayerBar ↔ PlayerScreen 容器变换/共享封面与标题。
2. **主题**：开启动态取色（`dynamicLightColorScheme`/`dynamicDarkColorScheme`）；封面主色提取做背景渐变（需引入取色逻辑，v1.0 暂未做）；系统栏/Edge-to-edge 适配。
3. **MiniPlayerBar**：`AnimatedVisibility` 进出场 + 高度/位移过渡；顶部细进度线；播放/暂停图标 `AnimatedContent`；封面圆角/阴影变化。
4. **TrackRow / 列表**：`animateItem()` 位移动画；当前播放项指示动画（跳动音柱/波纹）；VIP 徽章样式与轻提示；红心点击缩放/粒子；封面 crossfade；骨架屏/S shimmer 替代纯文本加载态；列表首屏交错入场。
5. **首页**：加载态切换 `AnimatedContent`；推荐歌单卡片按压缩放；下拉刷新。
6. **歌单详情**：头部折叠/随滚动收起（`TopAppBar` 折叠或 header 高度动画）；过滤结果列表变化动画；播放按钮按压态。
7. **搜索**：搜索框聚焦展开/阴影变化；历史→加载→空态→结果之间 `AnimatedContent`；Chip 入场/清除动画；结果切换过渡。
8. **播放器**：封面↔歌词 `AnimatedContent`（淡入淡出/缩放/旋转）；封面旋转（`InfiniteTransition`，暂停冻结）；缓冲 spinner 与封面叠层；播放/暂停、模式、红心图标形变；进度条平滑（在 200ms tick 之间插值或更高频驱动）；时间数字切换动画；切歌时封面/标题横向滑动或淡入；错误提示改为 Snackbar/过渡条。
9. **歌词**：`animateFloatAsState` / `animateColorAsState` 做行高亮过渡（注意 200ms tick 与长列表性能）；当前行居中采用连续滚动偏移或更好的 spring；上下渐隐遮罩；点击行后的 seek 过渡；译文切换 `AnimatedVisibility`。
10. **底部弹窗**：关闭前 `sheetState.hide()` 播放收起动画再移除；队列当前曲高亮滑动；音质单选过渡；圆角/拖拽把手样式优化。
11. **登录**：Tab 内容 `AnimatedContent`；二维码出现/刷新淡入 + 过期遮罩动画；按钮 loading 状态过渡；保存成功用 Snackbar。
12. **交互反馈**：卡片/封面按压缩放（`animateFloatAsState` + `graphicsLayer`）、震动反馈、加载按钮状态机。

---

## 7. 优化实现时的性能与结构约束

- **Compose BOM 2024.10.01 / Kotlin 2.0.21**：不要引入 KSP/kapt/Hilt/Room（设计红线）；新增依赖需同步 `gradle/libs.versions.toml` 并确保在 GitHub Actions 构建通过。
- **200ms 进度 tick**：`positionMs` 每 200ms 更新一次，会触发观察它的 composable 重组；歌词页与播放页的动画/重组要避免整页重组（推荐 `derivedStateOf`、局部 state、`graphicsLayer` 动画、`remember` 缓存）。
- **歌词长列表**：`LyricView` 每次 `positionMs` 变化都会重算 `activeIndex`（`remember(lyrics, positionMs)`）；做逐行颜色/字号动画时避免对全列表做动画，只对当前/邻近行做，或使用 `graphicsLayer`/`drawBehind`。
- **图片**：Coil 2.7.0 目前无 `ImageLoader` 全局配置；开启 crossfade/placeholder 需在 `KusicApp` 配置单例 `ImageLoader` 或逐处传 `crossfade`；封面 URL 通过 `thumbCoverUrl(120)/largeCoverUrl(500)` 带 `param=` 缩放参数。
- **弹窗**：`QualityPickerSheet` 与 `QueueBottomSheet` 目前没有把 `SheetState` 暴露给父级；改成可动画关闭时需要把 `rememberModalBottomSheetState()` 提升或封装在组件内用协程 `hide()` 后回调。
- **导航**：路由参数 `playlist/{id}/{name}` 中 name 经 `Uri.encode`；修改路由时要同步 `KusicNavHost`；MiniPlayerBar 的显隐判断依赖当前 route 字符串（`"player"`、`"login"`）。
- **系统返回/预测性返回**：目前依赖默认 `popBackStack`，没有 `BackHandler` 或自定义返回动画。
- **已知小缺口（可作为顺手优化项）**：`ResolvedSongUrl.trialEndSec` 已在网络层解析但未进入 `PlaybackState`，播放器当前没有“VIP 试听 xx 秒”的 UI；`PlaybackState` 也没有缓冲进度/音频焦点等更细状态。

---

*文档结束。*
