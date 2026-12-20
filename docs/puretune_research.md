# PureTune 原版代码分析报告

> 分析对象：`PureTune-main/CloudLitePlayer`
> 技术栈：.NET 10 / WPF / C#
> 说明：本报告只分析原版项目已有代码，不包含任何移植方案。

---

## 1. 项目定位与代码规模

PureTune 是 Windows 桌面音乐播放器，支持网易云音乐和 QQ 音乐两个音源。音频播放基于 BASS + BASSmix + BASSFLAC，通过常开混音流和双解码句柄实现采样级无缝连播。

主要代码规模：

| 文件 | 行数 | 作用 |
|---|---:|---|
| `MainWindow.xaml.cs` | 7596 | 主窗口 UI、页面导航、播放编排、状态、缓存、设置等 |
| `Services/QQMusicApiClient.cs` | 2664 | QQ 音乐登录与全部接口 |
| `Services/NeteaseApiClient.cs` | 1418 | 网易云全部接口 |
| `Services/BassGaplessEngine.cs` | 592 | BASS 无缝播放引擎 |
| `Services/AudioPlayerService.cs` | 522 | 播放队列、模式、淡入淡出、定时 tick |
| `Models/MusicModels.cs` | 446 | 数据模型、枚举、音质映射 |
| `Services/ImageCacheService.cs` | 333 | 封面下载、内存 LRU、磁盘缓存 |
| `DesktopLyricsWindow.xaml.cs` | 839 | 桌面悬浮歌词窗口 |
| `Services/ColorExtractor.cs` | 190 | 封面主色/氛围色提取 |
| `Services/NeteaseCrypto.cs` | 98 | 网易云 weapi/eapi 加密 |
| `Services/LrcParser.cs` | 106 | LRC 与翻译歌词解析 |
| `Services/LocalCacheService.cs` | 89 | 启动缓存与歌单缓存 |
| `Services/AppSettingsService.cs` | 69 | 设置读写 |
| `Services/AudioPeakMeter.cs` | 99 | Windows Core Audio 峰值采样 |
| `Services/DiagnosticLogger.cs` | 49 | 滚动日志 |
| `App.xaml.cs` | 103 | 启动入口与全局异常处理 |
| `Views/InstallerWindow.xaml.cs` | 224 | 安装器界面 |

代码结构特点：

- 真正的独立基础服务主要是 API 客户端、加密、歌词解析、缓存、设置、BASS 引擎。
- **大量业务编排直接写在 `MainWindow.xaml.cs`**，例如启动恢复、播放地址解析、跨源兜底、收藏状态同步、预取、音质切换、低功耗切换、听歌上报等。
- 数据模型与 WPF 强绑定：`TrackItem`、`PlaylistItem`、`LyricLine` 都实现了 `INotifyPropertyChanged`，并包含 `IsPlaying`、`IsLiked`、`BlurRadius`、`LineOpacity` 等界面状态字段。

---

## 2. 总体架构与数据流

```text
App
 └─ MainWindow
     ├─ 页面状态/导航/收藏/缓存/设置
     ├─ 播放编排（解析 URL、预取、跨源兜底）
     ├─ NeteaseApiClient ──► NeteaseCrypto
     ├─ QQMusicApiClient
     ├─ ImageCacheService ──► ColorExtractor
     ├─ LrcParser
     ├─ AudioPlayerService ──► BassGaplessEngine ──► BASS / BASSmix / BASSFLAC
     ├─ AppSettingsService
     ├─ LocalCacheService
     └─ DesktopLyricsWindow

本地存储（%AppData%/CloudLitePlayer/）
 ├─ settings.json
 ├─ session.json
 ├─ qq_cookie.txt
 ├─ qq_profile.json
 ├─ startup_cache.json
 ├─ playlists/*.json
 ├─ recent_tracks.json
 ├─ covers/*.jpg
 ├─ logs/app.log（滚动）
 └─ crash.log
```

核心业务流：

1. 启动时先读本地启动缓存立即渲染，再并发刷新账号和首页数据。
2. 用户选歌后，`MainWindow` 解析出播放 URL，交给 `AudioPlayerService`。
3. `AudioPlayerService` 管理队列和模式，调用 `BassGaplessEngine` 起播/预热。
4. 播放进度由 50ms 定时器推送回 `MainWindow`，驱动进度条、歌词高亮、桌面歌词。
5. 当前曲剩余约 14 秒时，预取下一首 URL 并预热解码流。
6. 曲尾由 BASS `Mixtime` 回调触发无缝拼接，并通知上层切换封面/歌词/队列 UI。
7. 切歌、播放结束、关闭窗口时按条件上报网易云听歌记录。

---

## 3. 启动、初始化与关闭流程

### 3.1 `App.OnStartup`

`App.xaml.cs` 中：

1. 安装全局异常处理：
   - `DispatcherUnhandledException`：记录 `crash.log` 和诊断日志，标记已处理并弹 toast 提示。
   - `AppDomain.UnhandledException`：记录崩溃日志。
   - `TaskScheduler.UnobservedTaskException`：记录并 `SetObserved`。
2. 写启动诊断日志（OS、.NET 版本）。
3. 读取设置中的目标帧率（仅接受 60/120/144，否则 144），覆盖 WPF `Timeline.DesiredFrameRate` 默认值。
4. 判断安装器模式：
   - 参数包含 `--install`
   - 或可执行文件名包含“安装包”/`Setup`
   - 满足时启动 `InstallerWindow`，否则启动 `MainWindow`。

### 3.2 `MainWindow` 构造

构造函数中完成：

- 绑定各列表控件的数据源集合（`ObservableCollection` 或 `List`）。
- 初始化音源、翻译按钮、主题等视觉状态。
- 注册 `SourceInitialized` 钩子，用于拦截窗口拖拽消息暂停/恢复环境动画。
- 注册搜索框 TextChanged 触发联想。
- 订阅 `AudioPlayerService` 全部事件：
  - `TrackChanged`、`TrackFinished`、`PlayStateChanged`、`PositionUpdated`
  - `PlaybackError`
  - `RequestPlayTrack`
  - `GaplessTrackAdvanced`
  - `RequestNextPrefetch`
  - `StreamPlaybackFailed`
- 启动四个定时器：歌曲封面查看 3.5s 闲置隐藏、45s 内存裁剪、30s 空闲裁剪、2s 全屏遮挡检测。
- 读取并应用设置。

设置加载时有两个硬编码行为：

- `UltraLowMemoryMode` 强制置 `false`
- `EnableAmbientMotion` 强制置 `true`

也就是说这两个设置项虽然存在于 `AppSettings`，当前版本启动时会被覆盖。

### 3.3 首页初始化 `LoadInitialDataAsync`

步骤：

1. 标记当前视图为 `discover`。
2. 如果 QQ Cookie 存在，后台预先拉一次 QQ 账号资料。
3. 读取 `startup_cache.json`：
   - 恢复网易云账号信息、头像
   - 恢复用户歌单
   - 恢复喜欢歌曲 Id 集合
   - 恢复发现页歌单（前 12 个放第一行，其余放第二行）
   - 恢复排行榜、新歌
4. 调用 `RestoreLastPlayedTrack(cached)`：
   - 优先取缓存的上次播放曲目，否则取最近播放第一首
   - 恢复队列：优先启动缓存中的队列，否则最近播放前 50 首
   - 确认上次曲目在队列中
   - 设置为当前曲目，**只展示、不自动播放**
   - 加载封面、氛围色和歌词
5. 如果设置开启了桌面歌词，则显示桌面歌词窗口。
6. 并发执行：
   - `RefreshUserAndPlaylistsAsync`
   - `RefreshDiscoverInBackgroundAsync`
7. 完成后写回启动缓存。
8. 启动 1.5 秒后做一次带工作集回收的内存裁剪。

### 3.4 关闭流程 `Window_Closing`

1. 若当前网易云曲目播放秒数 >= 15 且尚未上报：
   - 后台发起 `ScrobbleTrackAsync`
   - 最多等待 800ms 让请求发出，避免随后 `HttpClient.Dispose()` 直接取消请求
2. 保存启动缓存。
3. 取消并释放播放、过滤等 CancellationTokenSource。
4. 停止所有定时器。
5. 关闭桌面歌词窗口，停止动画。
6. 依次释放 peak meter、player、网易云客户端、图片缓存、QQ 客户端。

---

## 4. 数据模型分析

### 4.1 枚举与音质映射

`MusicSource`：

- `Netease`
- `QQ`

`AudioQuality` 顺序：

```text
Standard < Higher < ExHigh < Lossless < HiRes < Spatial < Master
```

代码里有大量逻辑依赖这个枚顺序，例如 `actualQuality < q` 判断实际音质是否低于目标、`q <= AudioQuality.Higher` 判断是否无需会员。

网易云 API 挡位映射（`AudioQualityExtensions.ToApiLevel`）：

| 枚举 | API level |
|---|---|
| Standard | `standard` |
| Higher | `higher` |
| ExHigh | `exhigh` |
| Lossless | `lossless` |
| HiRes | `hires` |
| Spatial | `jyeffect` |
| Master | `jymaster` |

反向解析 `FromApiLevel`：

- `jymaster` -> Master
- `jyeffect` / `sky` / `dolby` -> Spatial
- `hires` -> HiRes
- `lossless` -> Lossless
- `exhigh` -> ExHigh
- `higher` -> Higher
- `standard` -> Standard

显示文案按网易云 / QQ 音源分别返回中文名称和徽章文案。

`PlayMode`：

- `Sequential`
- `SingleLoop`
- `Shuffle`

### 4.2 `TrackItem`

统一表示两个平台的曲目：

- 通用字段：
  - `Id`
  - `Source`
  - `Name`
  - `Artists`（用 `" / "` 拼接的展示字符串）
  - `PrimaryArtistId` / `PrimaryArtistName`
  - `AlbumId` / `Album`
  - `CoverUrl`
  - `DurationMs`
  - `Fee`（`Fee == 1` 时显示 VIP）
  - `Index`
- 网易云一般只使用 `Id`，QQ 使用 `ExternalId` 存 songmid，`MediaMid` 取直链必须使用。
- `ArtistList` 是懒加载属性：如果外部没有设置列表，则从 `Artists` 字符串按 `" / "` 或 `"/"` 切分生成，并标记每个歌手后面是否需要分隔符。
- `ThumbCoverUrl` 动态派生缩略图 URL：
  - QQ：把 `R300x300` 替换为 `R150x150`
  - 网易云：没有 `param=` 时追加 `param=80y80`
- `DurationText` 格式化为 `mm:ss` 或 `h:mm:ss`。
- UI 状态：`IsPlaying`、`IsLiked`；封面变化会同时通知 `ThumbCoverUrl`。

需要注意：代码中大量队列和同步逻辑仅按 `Id` 查找曲目，并未把 `Source` 纳入唯一键。这在单音源下没问题，但双音源环境里理论上存在 Id 冲突风险。

### 4.3 `PlaylistItem`

- `Id`, `Name`, `Source`
- `ExternalId`：QQ 的 dissid / tid；网易云一般用 `Id`
- `ExternalKind`：QQ 的 dirId，`201` 表示“我喜欢”
- `CoverUrl` / `ThumbCoverUrl`
- `TrackCount`, `PlayCount`, `UpdateFrequency`, `CreatorName`, `Description`, `IsMine`
- `PlayCountText` 按亿/万格式化

### 4.4 其他模型

- `AlbumItem`：专辑 Id、来源、ExternalId、名字、歌手、封面、歌曲数、发布时间毫秒；派生 `YearText` / `DateText`。
- `ArtistSuggestion`：歌手 Id、来源、ExternalId、名字、头像。
- `SearchSuggestResult`：关键词、歌手、歌曲。
- `UserProfile`：用户 Id、昵称、头像、VIP 类型，`IsLoggedIn => UserId > 0`。
- `LyricLine`：时间、原文、翻译以及 `ShowTranslation`、`DisplayTranslation`、`IsActive`、`IsPast`、`BlurRadius`、`LineOpacity`。
- `AmbientPalette`：`Primary`、`Secondary`、`Accent`、`DeepBase` 四个颜色。
- `StatsRankRow`、`StatsFriendRow`：听歌统计展示行。

---

## 5. 网易云音乐客户端（核心）

文件：`Services/NeteaseApiClient.cs`、`Services/NeteaseCrypto.cs`

### 5.1 常量与基础配置

- 主站：`https://music.163.com`
- EAPI 站点：`https://interface3.music.163.com`
- 请求头：
  - Chrome UA
  - `Referer: https://music.163.com/`
  - `Origin: https://music.163.com`
- 超时：15 秒
- 自动解压 gzip/deflate
- Cookie 容器：`CookieContainer`
- 默认 Cookie：
  - `os=pc`
  - `appver=3.0.18.203152`
  - `channel=netease`
  - 同时注册到主站和 EAPI 站点的 `.music.163.com` 域

### 5.2 加密算法

`NeteaseCrypto` 为纯托管实现，无外部加密库依赖。

常量：

- IV：`0102030405060708`
- 预设 AES 密钥：`0CoJUm6Qyw8W8jud`
- EAPI AES 密钥：`e82ckenh8dichen8`
- Base62 字符表：`a-z A-Z 0-9`
- RSA 模数与指数 `010001`

#### weapi

输入 JSON 字符串：

1. 用加密随机数生成 16 字节，每个字节 `% 62` 映射到 Base62 字符，得到 16 位 `secretKey`。
2. AES-128-CBC + PKCS7 加密原始 JSON，密钥为预设密钥，输出 Base64，得到 `firstPass`。
3. 再对 `firstPass` 的 UTF-8 字节用 `secretKey` 做 AES-CBC，输出 Base64，得到 `params`。
4. 把 `secretKey` 字符顺序反转，转 UTF-8 字节做大端无符号整数。
5. RSA 无填充加密：`m^e mod n`，输出十六进制并左补零到 256 位，得到 `encSecKey`。

返回表单字段：

- `params`
- `encSecKey`

#### eapi

输入 API 路径和 JSON：

1. 拼接：

```text
nobody{apiPath}use{jsonPayload}md5forencrypt
```

2. MD5 后转小写十六进制。
3. 拼接：

```text
{apiPath}-36cd479b6b5-{jsonPayload}-36cd479b6b5-{digest}
```

4. UTF-8 字节用 EAPI 密钥做 AES-128-ECB + PKCS7，输出大写十六进制。
5. 返回单字段表单 `params`。

### 5.3 请求发送

- `PostWeApiAsync(path, payload)`：
  1. 取 Cookie `__csrf`
  2. 序列化 payload 为 JSON
  3. `EncryptWeApi`
  4. 拼 URL；有 csrf 时附加 `csrf_token` 查询参数（URL 编码）
  5. 以 `FormUrlEncodedContent` POST
  6. 校验 HTTP 成功状态并解析 JSON
- `PostEApiAsync(apiPath, payload)`：
  1. 序列化、EAPI 加密
  2. 把路径中的 `/api/` 替换为 `/eapi/`
  3. POST 到 `interface3.music.163.com`
  4. 解析 JSON

错误处理方式：上层绝大多数方法捕获异常并返回空结果/默认值，不向调用方抛错。

### 5.4 Cookie 与 Session

- Session 文件：`%AppData%/CloudLitePlayer/session.json`
- 文件内容：Cookie 字典 `Dictionary<string, string>`
- 加载时把非空值重新加入 CookieContainer。
- 保存时把主站 Cookie 全部导出成字典写文件。
- `Logout()`：
  - 清空 `CurrentUser`
  - 删除 session 文件
  - 把 `MUSIC_U` 和 `__csrf` 置空

### 5.5 登录与账号

#### 二维码登录

1. `CreateQrKeyAsync`
   - POST `/weapi/login/qrcode/unikey`
   - body：`{ type: 1 }`
   - 返回 `unikey`
2. 二维码内容：

```text
https://music.163.com/login?codekey={unikey}
```

3. `CheckQrStatusAsync`
   - POST `/weapi/login/qrcode/client/login`
   - body：`{ key, type: 1 }`
   - 返回 `(code, message)`：
     - `800` 过期
     - `801` 等待扫码
     - `802` 已扫码待确认
     - `803` 成功
   - `803` 时自动保存 Session 并刷新用户资料

界面轮询逻辑在 `MainWindow.RunLoginLoopAsync`：

- 生成二维码文本后由 `QrCodeRenderer.FromText` 渲染
- 每 2 秒轮询一次
- `800` 显示过期遮罩
- `803` 结束登录流程

#### 用户资料

`RefreshUserProfileAsync`：

- POST `/weapi/nuser/account/get`
- 取 `profile.userId / nickname / avatarUrl / vipType`
- 头像 `EnsureHttps`
- 失败或未登录时把当前用户置空，并调用 `EnsureGuestCookieAsync`

`EnsureGuestCookieAsync`：

- 如果已有 `MUSIC_A` 或 `MUSIC_U` 则跳过
- 否则生成大写 32 位 GUID 设备号
- POST `/weapi/register/anonimous`
- `username = Base64("{deviceId} 1")`
- 目的：让匿名环境也能获取播放 URL

### 5.6 内容接口清单

以下方法均使用上面封装的 weapi/eapi：

| 方法 | 接口 | 关键参数 / 说明 |
|---|---|---|
| `GetUserPlaylistsAsync` | `/weapi/user/playlist` | `uid, limit=100, offset=0, includeVideo=true`，返回歌单并判断 `creator.userId == userId` 设置 `IsMine` |
| `GetPersonalizedPlaylistsAsync` | `/weapi/personalized/playlist` | `limit, total=true, n=1000`，读 `result` |
| `GetTopPlaylistsAsync` | `/weapi/playlist/list` | `cat="全部", order="hot", limit, offset, total=true` |
| `GetTopListsAsync` | `/weapi/toplist` | 取 `list` 前 limit 条，带 `updateFrequency` |
| `GetPlaylistFirstTrackCoverAsync` | `/weapi/v6/playlist/detail` | `n=1, s=0`，取第一首 `tracks[0].al.picUrl` 作为歌单封面 |
| `GetCollectedAlbumsAsync` | `/weapi/album/sublist` | 需登录，读 `data`，用 `subTime` 作为发布时间 |
| `GetPersonalizedNewSongsAsync` | `/weapi/personalized/newsong` | `type="recommend", limit, areaId=0`，读 `result[].song`，无封面时用外层 `picUrl` 补 |
| `GetLikedSongIdsAsync` | `/weapi/song/like/get` | `uid`，读 `ids` 数字数组 |
| `GetListenStatsAsync` | `/weapi/v1/user/detail/{uid}` + `/weapi/user/level` | 一次拿 `listenSongs` 和 `level`；level 为 0 时补调等级接口 |
| `GetListenRankAsync` | `/weapi/v1/play/record` | `uid, type = week?1:0, limit, offset=0, total=true`，按 `weekData/allData` 解析并按播放次数降序 |
| `ToggleLikeSongAsync` | `/weapi/radio/like` | `alg="itembased", trackId, like, time="3"`，`code == 200` 为成功 |
| `GetPersonalFmAsync` | `/weapi/v1/radio/get` | 返回 `data`；为空则回退到新歌推荐 |
| `GetDailyRecommendSongsAsync` | `/weapi/v3/discovery/recommend/songs` | 取 `data.dailySongs` |
| `GetPlaylistTracksAsync` | `/weapi/v6/playlist/detail` + `/weapi/v3/song/detail` | 见下方详细说明 |
| `GetArtistFullDescAsync` | `/weapi/artist/desc` | 合并 `briefDesc` 和 `introduction[]` 的 `ti/txt` |
| `GetArtistAlbumsAsync` | `/weapi/artist/albums/{id}` | `hotAlbums` |
| `SearchAlbumIdByNameAsync` | eapi `/api/cloudsearch/pc` | `type=10, limit=3` 搜专辑并取第一个 id |
| `GetAlbumTracksAsync` | `/weapi/v1/album/{id}` | 解析 `album` 信息和 `songs` |
| `GetSearchSuggestAsync` | `/weapi/search/suggest/web` | 取歌手最多 4 个、歌曲最多 4 首、关键词最多 4 个 |
| `ToggleFollowArtistAsync` | `/weapi/artist/sub` / `/weapi/artist/unsub` | `artistId, artistIds="[id]"` |
| `GetArtistDetailAsync` | `/weapi/v1/artist/{id}` | 若 id 无效可按名字先搜歌手；读 `artist` 和 `hotSongs` |
| `SearchSongsAsync` | eapi `/api/cloudsearch/pc` 等 | 三级兜底，见下方 |
| `GetLyricsAsync` | `/weapi/song/lyric` | `id, lv=-1, kv=-1, tv=-1`，取 `lrc.lyric` 和 `tlyric.lyric` |
| `ScrobbleTrackAsync` | `/weapi/feedback/weblog` | 播放 >=10 秒且已登录才发 |

### 5.7 歌单歌曲加载细节

`GetPlaylistTracksAsync(playlistId)`：

1. 请求 `/weapi/v6/playlist/detail`，参数 `id, n=1000, s=8`。
2. 收集 `playlist.trackIds[].id`。
3. 如果没有 `trackIds` 但直接带 `tracks`，直接逐首解析返回。
4. 否则把 trackIds 每 500 个分成一批：
   - 每批构造 `c = "[{"id":1},{"id":2},...]"`
   - **并行** POST `/weapi/v3/song/detail`
   - 每批返回的歌曲按批次顺序拼接
5. 最终统一重新赋 `Index` 从 1 递增。

这种实现是为上千首歌单设计的，避免串行请求。

### 5.8 搜索细节

`GetSearchSuggestAsync`：

- 请求建议接口后解析 `result.artists` 和 `result.songs`
- 注意建议接口的歌曲节点不返回封面
- 对缺失封面的曲目汇总 Id，再发一次 `/weapi/v3/song/detail` 批量补齐封面、时长、专辑

`SearchSongsAsync` 三级兜底：

1. eapi `/api/cloudsearch/pc`（`type=1, limit, offset=0, total=true`）
2. weapi `/weapi/cloudsearch/get/web`（type/limit/offset/total 以字符串形式发送）
3. weapi `/weapi/search/get`

解析统一走 `TryExtractSearchSongs`，取 `result.songs`。

### 5.9 曲目解析 `ParseTrack`

兼容多套字段：

- 歌手：
  - 优先 `ar` 数组，其次 `artists` 数组
  - 逐项读 `name`、`id`
  - 拼 `Artists` 字符串 `"A / B"`
  - 同时生成 `ArtistList`，最后一个以外都设 `HasTrailingSeparator = true`
  - 取第一个有效 id 作为 `PrimaryArtistId` 和 `PrimaryArtistName`
  - 若没有有效主歌手名，回退到第一个歌手名
- 专辑：
  - 优先 `al` 对象，其次 `album` 对象
  - 读 `id`、`name`、`picUrl`
- 时长：
  - 优先 `dt`，其次 `duration`
- 其他：`id`、`name`、`fee`、传入的索引

`EnsureHttps` 只把 `http://` 前缀改为 `https://`，其他 URL 原样返回。

### 5.10 播放地址解析（重点）

`GetSongUrlAsync(songId, quality)`：

1. 内存缓存：
   - key：`{songId}_{quality}`
   - 有效期 12 分钟
   - 超过 30 条时整体清空
2. 调 `FetchSongUrlCoreAsync`。

`FetchSongUrlCoreAsync` 依次尝试：

#### 第一步：EAPI v1（按请求音质）

接口：`/api/song/enhance/player/url/v1`

参数：

```json
{
  "ids": "[12345]",
  "level": "...",
  "encodeType": "flac 或 mp3"
}
```

规则：

- Lossless/HiRes/Spatial/Master 使用 `encodeType = "flac"`
- Standard/Higher/ExHigh 使用 `encodeType = "mp3"`
- 高音质等级降级链：

| 请求音质 | 尝试序列 |
|---|---|
| Master | `(jymaster, flac) -> (hires, flac) -> (lossless, flac)` |
| Spatial | `(jyeffect, flac) -> (lossless, flac)` |
| HiRes | `(hires, flac) -> (lossless, flac)` |
| 其他 | 请求挡位 + 对应 encodeType |

每个序列只要拿到非空 URL 立即返回。

#### 第二步：weapi v1

接口：`/weapi/song/enhance/player/url/v1`

参数固定为请求的 `level` 和 `encodeType = "mp3"`。

#### 第三步：经典接口

接口：`/weapi/song/enhance/player/url`

依次尝试码率 `320000`、`128000`：

```json
{
  "ids": "[12345]",
  "br": 320000
}
```

#### 第四步：强制标准音质

如果请求的不是 Standard，再走一次 weapi v1：

```json
{
  "ids": "[12345]",
  "level": "standard",
  "encodeType": "mp3"
}
```

`ExtractSongUrl` 解析 `data` 数组：

- 取第一个有非空 `url` 的元素
- 取 `url`、`level`、`size`
- 若 `level` 为空但有 `br`，根据码率反推：
  - `>= 900000` -> lossless
  - `>= 300000` -> exhigh
  - `>= 180000` -> higher
  - 否则 standard

### 5.11 临时文件下载

`DownloadAudioToTempFileAsync`：

- 目录：`%TEMP%/CloudLitePlayer`
- 清理 30 分钟前的 `stream_*` 文件（不是全部删除，避免删掉正在播放的文件）
- 按 URL 后缀判断 `.mp3` / `.flac` / `.m4a`
- 文件名：`stream_{songId}_{Environment.TickCount64}{ext}`
- 流式下载写文件

主播放路径基本不用它，主要作为兼容兜底。

### 5.12 听歌上报

`ScrobbleTrackAsync(songId, sourceId, playedSeconds)`：

- 条件：已登录、songId > 0、播放秒数 >= 10
- 构造日志数组，包含：
  - `action = "play"`
  - `json` 内部：
    - `download = 0`
    - `end = "playend"`
    - `id = songId`
    - `sourceId`（来自当前歌单 Id，若 <=0 则空字符串）
    - `time = playedSeconds`
    - `type = "song"`
    - `wifi = 0`
    - `source = "list"`
- 把日志数组再序列化成字符串作为 `logs` 参数
- POST `/weapi/feedback/weblog`
- 返回 `code == 200` 视为成功

`MainWindow` 中两处触发：

- `OnTrackFinished`：整首播完时
- `ReportCurrentTrackDurationIfNeeded`：切歌前检查上一首播放秒数 >= 15

两者用 `_scrobbledTrackId` 防止重复上报；关闭窗口时还有一次带 800ms 等待的 flush。

---

## 6. 歌词解析逻辑

文件：`Services/LrcParser.cs`

### 6.1 时间戳正则

```text
\[(\d{1,2}):(\d{2})(?:[\.:](\d{1,3}))?\]
```

支持：

- `[mm:ss]`
- `[mm:ss.xxx]`
- `[mm:ss:xx]`
- 一行多个时间戳（副歌合并写法）

### 6.2 单份歌词解析

`ParseSingle(raw, isTranslation)`：

1. 空文本直接返回空列表。
2. 按 `\r` / `\n` 切行，去掉空行。
3. 每行用正则找所有时间戳；没有时间戳的行跳过。
4. 移除所有时间戳后得到歌词文本并 `Trim`；空文本跳过。
5. 如果是翻译歌词，过滤 `//` 和 `/` 占位行。
6. 每个时间戳生成一条记录：
   - 分、秒直接解析
   - 小数部分：
     - 1 位 ×100
     - 2 位 ×10
     - 3 位取前 3 位
7. 按时间升序排序。

### 6.3 主歌词与翻译合并

`Parse(lrc, tlyric)`：

1. 解析主歌词；为空则返回空列表。
2. 解析翻译。
3. 用双指针 O(N+M) 匹配：
   - 主轴按时间递增
   - 翻译游标跳过比当前时间早超过 400ms 的行
   - 从游标开始向后找与当前时间差 <=400ms 且绝对差最小的翻译
   - 超过 400ms 提前终止
   - 找到且非空则填入 `Translation`
4. 返回 `LyricLine` 列表。

### 6.4 网易云歌词获取

- POST `/weapi/song/lyric`
- 参数：`id, lv=-1, kv=-1, tv=-1`
- 读取 `lrc.lyric`、`tlyric.lyric`
- 交给 `LrcParser.Parse`
- 异常返回空列表

### 6.5 歌词 UI 同步

`MainWindow` 中：

- 当前歌词索引：遍历有序 `_lyrics`，取最后一个 `Time <= pos + 120ms` 的行。
- 只在索引变化时更新。
- 为降低模糊滤镜重算，只更新新旧行前后约 8 行窗口内的 `IsActive / IsPast / BlurRadius / LineOpacity`。
- 沉浸歌词页用 60fps 阻尼滚动动画把当前歌词滚到居中位置。

---

## 7. QQ 音乐客户端分析

文件：`Services/QQMusicApiClient.cs`

虽然本报告重点是网易云，但 QQ 客户端是原项目一半以上的 API 代码，以下给出结构化分析。

### 7.1 基础

- 接口统一入口：`https://u.y.qq.com/cgi-bin/musicu.fcg`
- JSON POST
- 超时 20 秒
- User-Agent 为 Chrome 120
- Referer `https://y.qq.com/`
- CookieContainer + 自动解压全部编码
- 本地文件：
  - `qq_cookie.txt`：原始 Cookie 字符串
  - `qq_profile.json`：昵称、头像、encUin、VIP、登录类型缓存

登录态判断：

```text
qm_keyst 或 qqmusic_key 存在即视为已登录
```

### 7.2 Cookie 处理

- 支持整串粘贴格式 `a=b; c=d`
- 按 `;` 切分并建立 Cookie
- 识别关键字段：
  - `qqmusic_key` / `qm_keyst` / `qqmusic_playback_key` 表示有票据
  - `wxuin` -> 登录类型 1（微信）
  - `uin` -> 账号 uin
- `ClearCookie` 过期所有 Cookie，删除 Cookie 文件和资料缓存，重置内存字段。
- 微信扫码成功后把 `musickey` 同时写入 `qm_keyst` 和 `qqmusic_key`，并保存 openid、unionid 等。

### 7.3 两种扫码登录

#### QQ 扫码

1. `CreateLoginQrAsync`
   - GET `ssl.ptlogin2.qq.com/ptqrshow?...`
   - 返回 PNG 字节
   - 从 Set-Cookie 读 `qrsig`
2. `PollQrLoginAsync`
   - 用 `Hash33(qrsig)` 算 `ptqrtoken`
   - GET `ptqrlogin`
   - 解析 `ptuiCB('code', ...)`
   - `66` 等待、`67` 已扫、`65` 过期、`0` 成功
3. `CompleteLoginAsync`：
   - 请求 check_sig URL 拿 `p_skey`
   - 用 `Hash33(p_skey, 5381)` 算 `g_tk`
   - 关闭自动重定向的 HttpClient 请求 `graph.qq.com/oauth2.0/authorize`，从 302 Location 取 `code`
   - POST `musicu.fcg`：`QQConnectLogin.LoginServer / QQLogin` 用 code 换票据
   - 持久化 Cookie 和资料

#### 微信扫码

1. 打开 `open.weixin.qq.com/connect/qrconnect?...` 页面提取 uuid
2. 下载 `open.weixin.qq.com/connect/qrcode/{uuid}` PNG
3. 长轮询 `lp.open.weixin.qq.com/connect/l/qrconnect`
   - `408` 等待、`404` 已扫、`402/403` 过期、`405` 成功并带 wx_code
4. `CompleteWeChatLoginAsync`：
   - POST `music.login.LoginServer / Login`
   - 取 `data.musickey/musicid/openid/unionid/nick/headimgurl`
   - 写入 Cookie 并保存资料

### 7.4 请求信封

`AndroidEnvelope` 用于大多数业务接口：

```json
{
  "comm": {
    "ct": 11,
    "cv": 14090008,
    "v": 14090008,
    "chid": "10003505",
    "tmeAppID": "qqmusic",
    "qq": "<uin>",
    "uin": "<uin>",
    "authst": "<qm_keyst 或 qqmusic_key>",
    "tmeLoginType": 2,
    "format": "json",
    "openid": "<微信登录时>"
  },
  "req_1": {
    "module": "...",
    "method": "...",
    "param": {}
  }
}
```

公开接口用 `PublicEnvelope`（更小的 comm），Web 兜底用 `ct = 24`。

### 7.5 账号资料

`LoadProfileAsync` 多级兜底：

1. `music.UnifiedHomepage.UnifiedHomepageSrv / GetHomepageHeader`
   - 取 `Info.BaseInfo` 的 Name/Avatar/BigAvatar/EncryptedUin
   - 解析 VIP 标识
2. 缺昵称或头像时：
   - `music.UserInfo.userInfoServer / GetLoginUserInfo`
3. 再缺时用其他资料接口兜底
4. 成功后写 `qq_profile.json`

VIP 解析会从主页信息里递归/按键查找图标标识，区分普通绿钻/超级会员/黑钻，生成 `VipLabel`。

### 7.6 主要业务接口

| 功能 | module / method |
|---|---|
| 用户歌单 | `music.musicasset.PlaylistBaseRead / GetPlaylistByUin` |
| 收藏歌单 | `music.musicasset.PlaylistFavRead / CgiGetPlaylistFavInfo` |
| 歌单歌曲 | `music.musicasset.PlaylistDetailRead / GetPlaylistDetail` 等 |
| 歌曲详情 | `music.pf_song_detail_svr / get_song_detail_yqq` |
| 搜索歌曲 | `music.search.SearchCgiService / DoSearchForQQMusicDesktop` 等 |
| 歌手搜索 | 搜索联想接口 |
| 歌词 | `music.musichallSong.PlayLyricInfo / GetPlayLyricInfo` |
| 喜欢歌曲 | `music.musicasset.SongFavRead / CgiGetSongFavInfo` 等 |
| 推荐歌单 | `GetRecommendPlaylistsAsync` |
| 新歌 | `GetNewSongsAsync` |
| 雷达/漫游 | `GetRadarSongsAsync`（按页，一般每页 10 首） |
| 每日推荐 | `GetDailyRecommendAsync` |
| 排行榜歌曲 | `GetChartSongsAsync` |
| 歌手详情/专辑/关注 | `GetArtistInfoAsync` / `GetArtistAlbumsAsync` / `SetArtistFollowedAsync` |
| 收藏专辑 | `GetCollectedAlbumsAsync` |
| 听歌统计/等级 | `music.soundPower.SoundPowerSvr / QueryLevelDetailPage` |
| 好友日榜 | `music.activeCenter.FriendRankSvr / GetRank` |
| 听歌排行 | 最近播放接口按 `listenCnt` 排序 |

QQ 歌曲 `MapSong` 解析时会处理 `mid / name / singer / album / interval / size` 等字段，并生成稳定负数 Id：官方曲目一般用 `mid` 与负数 Id 关联，歌单 Id 也用类似 `-abs(StableHash(...))` 合成。

### 7.7 歌词

1. 内存缓存按 songMid，超过 40 首清空。
2. 若没有正整数 songId，先调 `get_song_detail_yqq` 解析。
3. 优先 `PlayLyricInfo / GetPlayLyricInfo`
   - 参数含 `songMID, songID, trans=1, roma=0, qrc=0, ...`
   - 返回 Base64 编码的 `lyric`、`trans`
4. 失败回退 GET `c.y.qq.com/lyric/...fcg_query_lyric_new.fcg`
5. Base64 解码 -> UTF-8 -> HTML 实体反转义
6. 复用 `LrcParser.Parse`

### 7.8 QQ 播放直链解析（重点）

`GetSongUrlAsync(songMid, quality, mediaMidHint)`：

#### 1. 解析 `SongFileMeta`

调 `get_song_detail_yqq` 读取 `track_info.file`：

- `media_mid`，为空则 `strMediaMid`，再为空则 hint 或 songMid
- `size_new` 数组：
  - 索引 0 作为母带大小
  - 索引 1/2 取较大值作为全景声大小
- `size_hires`
- `size_flac`
- `size_320mp3`
- `size_192ogg`
- `size_128mp3`

缓存最多 500 条。

#### 2. 判断账号可用挡位

- `isSuperVip`：VIP 且 VipLabel 包含“超级”或“黑钻”
- Master 需要超会且 `size_new[0] > 0`
- Spatial 需要超会且全景声大小 > 0
- HiRes 需要 VIP 且 `size_hires > 0`
- Lossless 需要 `size_flac > 0`（meta 为空时乐观允许）
- 320k 需要 `size_320mp3 > 0`
- 192ogg 需要 `size_192ogg > 0`
- 128k 需要 `size_128mp3 > 0`

#### 3. 构造候选文件名

按请求音质向下排列，例如 Master：

```text
AI00{mm}.flac
RS01{mm}.flac
F000{mm}.flac
M800{mm}.mp3
O600{mm}.ogg
M500{mm}.mp3
C400{mm}.m4a
null（让服务端自动下发）
```

其他音质类似，只是不包含更高挡位。

#### 4. 请求 vkey

有 Cookie 时按候选顺序调用 `RequestVkeyAsync(songMid, fileName, useWebFallback=false)`：

- 方法：`vkey.GetVkeyServer / CgiGetVkey`，使用完整安卓信封
- 参数：
  - `guid = "10000"`
  - `songmid = [songMid]`
  - `songtype = [0]`
  - `uin`
  - `loginflag = 1`
  - `platform = "20"`
  - `filename = [fileName]`（可选）
- 返回 `midurlinfo`：
  - 读 `purl` 和 `result`
  - 空 `purl` 表示无资源/无权限，继续下一档
  - 如果 `purl` 本身是完整 http(s) URL 直接用
  - 否则从 `sip` 数组选一个（优先 https），都没有则用 `https://dl.stream.qqmusic.qq.com/`，拼接 `sip + purl`
- 如果 `fileName` 以 `AI00` / `Q000` / `RS01` 开头，拿到 URL 后再做 HEAD 探测，只有 2xx 才采用，否则继续降级
- 若返回结果码 `-1314` 版权受限，立即停止候选循环

#### 5. 兜底

1. 不传 filename 让服务端自动下发
2. Web 端 `CgiGetVkey`（`ct=24`），依次尝试自动、`M800`、`M500`、`C400`
3. 根据 URL 文件名反推实际音质：
   - `AI00` -> Master
   - `Q000/Q001` -> Spatial
   - `RS01` -> HiRes
   - `F000` 或 `.flac` -> Lossless
   - `M800/O600` -> ExHigh
   - 其他 -> Standard
4. 错误文案：
   - 未登录：需要登录 QQ 音乐账号或绿钻 VIP
   - `104003`：未下发明文直链，可能需绿钻或仅限官方 App 加密格式
   - `-1314`：版权受限
   - 其他：没有返回可播放地址

### 7.9 QQ 下载兜底

`DownloadAudioToTempFileAsync`：

- 清理 30 分钟前临时文件
- 扩展名支持 `.mp3/.flac/.ogg/.m4a`
- 构造多个候选 URL：
  1. 原始 URL
  2. http/https 协议互换
  3. 同 PathAndQuery 的 `https://ws.stream.qqmusic.qq.com` 镜像
- 全部带 `Referer: https://y.qq.com/`
- 文件大于 1024 字节才算成功

---

## 8. 播放编排逻辑（MainWindow 内的后端业务）

### 8.1 当前音源与双源隔离

`_activeSource` 决定当前界面服务哪个音源。大量方法入口会检查：

- 网易云专属内容：`RequireNeteaseSource`
- 当前源判断：`_activeSource != MusicSource.QQ` 时丢弃旧异步结果
- 切换音源 `SwitchSourceAsync` 会切换侧边栏歌单/专辑内容、主页数据、账号面板、搜索源，并清理另一个源的侧边栏列表，避免 Id 混淆

同时保留：

- `_likedSongIds`：网易云喜欢歌曲 Id
- `_qqLikedExternalIds`：QQ 喜欢歌曲 mid 集合

`SyncLikedFlags` 按曲目 `Source` 选择对应集合刷新红心。

### 8.2 播放地址解析

`ResolvePlayUrlAsync(track, quality, ct)`：

1. 先看一次性预取缓存 `_prefetchedUrl`：
   - 需满足：同一 Id、同一 quality、5 分钟内
   - 命中后立即清空缓存并返回
2. 如果是 QQ 曲目：
   - 调 `_qq.GetSongUrlAsync(track.ExternalId, quality, track.MediaMid)`
   - 成功直接返回
   - 失败则调用跨源兜底，在网易云搜索匹配同曲
   - 匹配不到返回 QQ 的错误文案
3. 网易云曲目：
   - 调 `_api.GetSongUrlAsync(track.Id, quality)`
   - 用 `AudioQualityExtensions.FromApiLevel(level)` 推断实际音质

### 8.3 QQ -> 网易云跨源兜底

`TryMatchNeteaseFallbackUrlAsync`：

1. 搜索词：`"歌名 主歌手"`，没有主歌手则只搜歌名。
2. 网易云搜索前 8 首。
3. 归一化：转小写，只保留 `char.IsLetterOrDigit` 字符。
4. 打分：
   - 歌名完全相同：+60
   - 歌名互相包含：+35（互斥于完全相同）
   - 歌手字符串互相包含：+35
   - 时长差 <=4000ms：+15
   - 时长差 <=12000ms：+6
5. 过滤分数 >=55，按分数降序取前 3。
6. 依次尝试获取网易云直链，返回第一个成功 URL。
7. 成功时提示用户“已自动匹配网易云音源播放”。

### 8.4 起播 `PlayTrackAsync`

1. 上报上一首实际播放时长（若 >=15 秒且未上报）。
2. 取消并重建 `_playTrackCts`，重置 `_scrobbledTrackId`。
3. 立即执行 `OnTrackChanged(track)` 同步 UI 文本。
4. 并行启动封面/氛围色加载和歌词加载。
5. 如果下一首没有预热，调用 `_player.StopImmediatelyForSwitch()` 静音卸载旧曲。
6. 解析当前曲目标音质 URL。
7. 无 URL：提示错误并结束。
8. 记录实际音质，更新音质徽章。
9. 调用 `_player.PlayUrl(track, url, isLocalFile: false, fadeInMs: 0)`。
   - 当前版本 `NetworkStreamingUnsupported` 恒为 false，所以不走本地缓冲分支
10. 若处于漫游模式，触发检查补充更多漫游歌曲。
11. 等待封面和歌词任务完成。

播放期间如果 `_playTrackCts` 被取消（用户又切歌），旧任务不会继续推进。

### 8.5 预取与预热

两个预取函数同时存在：

#### `PrefetchNextTrackWithSkipAsync(next)`

由播放器在剩余 <=14 秒时通过 `RequestNextPrefetch` 触发：

- 总超时 10 秒
- 依次检查 `offset = 1..3` 的后续曲目：
  - 已有预加载则结束
  - 解析 URL
  - 成功则：
    - 写入 `_prefetchedUrl`
    - 调 `_player.PreloadNextUrl(candidate.Id, url)`
    - 结束
  - 无 URL 自动尝试再下一首

#### `PrefetchNextTrackUrlAsync`

另一个独立预取 URL 的函数：

- 取 `PeekNextTrack()`
- 若已有同曲同音质缓存则结束
- 8 秒超时解析 URL
- 写入 `_prefetchedUrl`
- 延迟 600ms 后调用 `_player.PreloadNextUrl`

注意：这个函数的主要用途在音质切换后重新触发预取。它和上面的 skip 版本没有共享取消源，理论上可能并发写 `_prefetchedUrl`。

### 8.6 无缝切歌回调 `OnGaplessTrackAdvancedAsync`

BASS 在曲尾无缝切到下一首并发出 `GaplessTrackAdvanced` 后：

- 取消旧 `_playTrackCts`，重建新的
- 重置 `_scrobbledTrackId`
- 刷新队列列表（若显示中）
- 并行加载新曲封面和歌词
- 漫游模式检查补歌
- 等待两者完成

这里不再解析 URL，因为音频已经由预热的解码流无缝播放。

### 8.7 临时文件缓冲路径

虽然主路径不走，但原代码保留了完整的兼容路径：

- `_bufferedAudio`：曲目 Id -> 已下载临时文件路径
- `PlayFromBufferAsync`：
  - 命中已下载文件直接播放
  - 若有下一首预下载任务正在跑，等待它
  - 否则按 URL 是否含 `qq.com` 选择 QQ 或网易云 HttpClient 下载
  - QQ CDN 失败时尝试跨源匹配网易云流
  - 成功后调用 `PlayUrl(..., isLocalFile: true)`
  - 触发 `PrefetchNextTrackAudioAsync`
- `PrefetchNextTrackAudioAsync`：
  - 延迟 2.5 秒后解析下一首 URL
  - 整首下载到临时文件
  - 缓存并调用 `PreloadNextUrl(..., isLocalFile: true)`
- `TrimBufferedAudio(keepId)`：删除除当前和正在预取之外的所有临时文件
- `FallbackPlayViaLocalDownloadAsync`：流播放失败时改走下载路径

`NetworkStreamingUnsupported` 在 `AudioPlayerService` 中硬编码为 `false`，所以这些路径默认不启用，但遇到播放失败事件仍可能被调用。

### 8.8 音质切换

`QualityOption_Click`：

1. 取当前弹窗对应音源的目标音质和旧音质。
2. `HasMembershipForQuality` 先校验权限：
   - QQ：
     - Standard 以下无需权限
     - Higher 以上需要 Cookie 且 VIP
     - Master/Spatial/HiRes 还需要 SuperVIP（文案含“超级”或“黑钻”）
   - 网易云：
     - Higher 及以下无需权限
     - ExHigh 及以上需要已登录且 `VipType > 0`
3. 无权限直接提示并保持原音质。
4. 保存设置并更新界面。
5. 若当前正在播放同源曲目，调用 `ApplyQualityToCurrentTrackAsync`：
   - 记录当前位置和播放状态
   - 重新解析新音质 URL
   - 若获取失败，回滚设置并提示
   - 若实际音质低于目标，回滚并提示
   - 否则调用 `_player.SwitchQualityKeepingPosition`
   - 清空旧预取和临时文件缓存，重新触发下一首预取

---

## 9. 播放器服务 `AudioPlayerService`

### 9.1 状态

- `_queue`：播放队列
- `_currentIndex`
- `_targetVolume`：默认 0.75
- `IsPlaying`、`IsFadingOut`
- `Mode`、`Quality`、`PauseFadeMs`（默认 650）
- `_pendingSeekTarget`、`_seekHoldUntil`：用于 seek 后进度显示防抖
- `_uiUpdatesSuspended`：后台模式时暂停 UI 进度事件
- `_prefetchTriggeredForTrackId`：避免同一首重复触发预取

### 9.2 事件

- `TrackChanged(TrackItem)`
- `TrackFinished(TrackItem, int secs)`
- `PlayStateChanged(bool)`
- `PositionUpdated(pos, dur)`
- `PlaybackError(string)`
- `RequestPlayTrack(TrackItem)`：恢复后尚未打开音频流时点播放触发
- `GaplessTrackAdvanced(TrackItem)`
- `RequestNextPrefetch(TrackItem)`
- `StreamPlaybackFailed(TrackItem, string)`

### 9.3 定时 tick

默认 50ms：

1. 如果正在播放且有当前曲：
2. 取底层 `Position` 和 `Duration`。
3. seek 防抖：
   - 如果位置与目标差 <1.2 秒或超过 900ms 保持期，清除 pending
   - 否则把上报位置覆盖为目标位置
4. 若未挂起 UI 更新，发 `PositionUpdated`。
5. 预取触发：
   - 当前曲时长 >18 秒
   - 本曲尚未触发过预取
   - 剩余时间 `(0.5s, 14s]`
   - 取 `PeekNextTrack(1)`
   - 如果未预加载则发 `RequestNextPrefetch`

### 9.4 队列操作

- `SetQueueAndSelect(tracks, selected)`：
  - 清旧队列所有 `IsPlaying`
  - 替换队列
  - 按 Id 找选中下标；找不到回落 0
  - 清引擎预加载和预取标记
- `AppendToQueue(tracks)`：按 Id 去重追加
- `PlayUrl(track, url, isLocalFile, fadeInMs)`：
  - 取消旧 fade / play 任务
  - 按 Id 定位队列曲目，不在队列则追加
  - 取消旧 `_playCts`，新建 CancellationToken
  - 若淡入，先把引擎音量置 0
  - 设置状态并立即发 `PositionUpdated / TrackChanged / PlayStateChanged`
  - 后台 `_engine.PlayAsync`
  - 成功后若请求淡入则 `FadeInFromSilence`

### 9.5 播放模式与切歌

- `PeekNextTrack(offset)`：
  - 单曲循环返回当前
  - 随机模式实际上返回 `_queue[(current + offset) % count]`
  - 顺序模式同样取模
  - 注意：随机的 `PeekNextTrack` 不是真随机，而是顺序位置；真正的 `GetNextTrack` 随机是随机取非当前下标。这会导致随机模式下预热/无缝衔接的下一首与手动下一首行为不一致。
- `GetNextTrack(manual)`：
  - 非手动且单曲循环 -> 当前曲
  - 随机且队列 >1 -> 随机取非当前
  - 顺序 -> 下标 +1 取模
- `GetPreviousTrack`：
  - 随机 -> 随机取非当前（不是历史栈）
  - 顺序 -> 下标 -1 取模
- `CyclePlayMode`：
  - Sequential -> SingleLoop -> Shuffle -> Sequential
  - 切换时清预加载和预取标记

### 9.6 暂停/恢复与淡入淡出

- `TogglePlayPause`：
  - 若正在淡出：取消淡出，标记播放，底层 `Resume`，定时器启动，发状态，220ms 淡入
  - 若正在播放：
    - 标记暂停并停定时器
    - `PauseFadeMs <= 0` 直接暂停
    - 否则执行 `FadeOutAndPauseAsync`
  - 若当前暂停：
    - 如果引擎没有实际加载当前曲（启动恢复状态），发 `RequestPlayTrack`
    - 否则音量置 0、`Resume`、标记播放、启动定时器、220ms 淡入
- 淡出 15ms 一步：
  - `factor = pow(0.5 * (1 + cos(pi * t)), 1.5)`
  - 音量从起始值按因子下降
  - 完成后若仍暂停则真正 `Pause`
- 淡入 20ms 一步：
  - `factor = 0.5 * (1 - cos(pi * t))`
  - 从起始音量插值到目标音量
- 淡入淡出共享 `_fadeCts`，新的操作会取消旧动画。

### 9.7 音量、静音、Seek

- 音量 clamp 到 `[0, 1]`；淡出中不直接写底层音量
- 静音由引擎处理
- `Seek`：
  - clamp 到 `[0, duration]`
  - 记录 pending 目标和 900ms 保持期
  - 调引擎 seek
  - 立即发一次 `PositionUpdated`

### 9.8 后台模式

`SetBackgroundMode(isMinimized, keepLyricTicks)`：

- 如果 `isMinimized && !keepLyricTicks`，挂起 UI 进度事件
- tick 周期：
  - 前台 50ms
  - 最小化且开启桌面歌词 150ms
  - 最小化且无桌面歌词 1 秒
- 如果仍在更新（非最小化或有桌面歌词）且正在播放，立即补发一次位置事件

`StopImmediatelyForSwitch`：

- 取消淡出和播放任务
- 清 seek 目标
- `_engine.SilenceAndDetachCurrent()`
- 停止定时器并发状态事件

`SwitchQualityKeepingPosition`：

- 取消旧 fade/play
- 清预加载和预取标记
- 按切换前播放状态设置音量与定时器
- 后台调用 `_engine.PlayAsync` 并带上当前位置、是否播放

---

## 10. BASS 无缝播放引擎 `BassGaplessEngine`

### 10.1 常量

- 输出采样率 48000 Hz
- 输出双声道
- 默认音量 0.75

### 10.2 初始化 `EnsureInitialized`

只执行一次：

1. 配置 BASS：
   - `NetBufferLength = 4000`
   - `NetPreBuffer = 15`（百分比）
   - `NetReadTimeOut = 15000ms`
   - `NetTimeOut = 10000ms`
   - `UpdatePeriod = 15`
   - `PlaybackBufferLength = 120`
2. 设置默认网络 UA。
3. `Bass.Init(-1, 48000, Default)`：
   - 失败时只有错误是 `Already` 才继续
4. 加载 `bassflac.dll`：
   - 先按短名加载
   - 失败再按程序目录完整路径加载
5. 创建混音器：
   - `CreateMixerStream(48000, 2, Float | MixerNonStop)`
6. 应用当前音量/静音。
7. `ChannelPlay(mixer, false)` 永久开始播放混音器。

### 10.3 创建解码流 `CreateDecodeStream`

- 本地文件：
  - `Bass.CreateStream(path, 0, 0, Decode | Float | Prescan)`
- 网络 URL：
  - 判断 URL 是否包含 `qq.com`
  - 是则构造 BASS URL：

```text
{url}\r\nReferer: https://y.qq.com/\r\nUser-Agent: Chrome...\r\n
```

  - 否则直接用 URL
  - `Bass.CreateStream(url, 0, Decode | Float, null, 0)`
- 创建失败记录 BASS 错误
- 成功后读取长度，换算秒作为时长，覆盖曲目自带时长

### 10.4 预热 `PreloadNextAsync`

1. 已销毁或 URL 为空返回失败。
2. 如果已有相同 trackId 的 next 句柄直接成功。
3. 确保初始化成功。
4. 后台线程（`Task.Run`）创建新解码流。
5. 若过程被取消或已销毁，释放新句柄。
6. 加锁替换 `_nextHandle / _nextTrack / _nextDurationSec`。
7. 释放旧 next 句柄。

### 10.5 起播 `PlayAsync`

1. 确保初始化。
2. 快路径：
   - 仅当 `startPosition == null` 且 `_nextHandle` 的曲目 Id 等于目标曲目：
   - 取出预热句柄，清空 next 槽位
   - 调用 `AttachAsCurrentLocked` 把它设为当前
   - 释放旧 current
   - 返回成功
   - 这就是 0ms 热切换路径
3. 慢路径：
   - 确保不在取消/销毁状态
   - `Task.Run` 创建新解码流
   - 取消则释放
   - 创建失败触发 `PlaybackFailed` 事件
   - 如果指定了起始位置，按秒转字节并 seek
   - 加锁把新流设为当前
   - 如果 next 槽里恰好是同一首曲目，清掉并稍后释放
   - 释放旧 current
   - 成功

### 10.6 接入混音器 `AttachAsCurrentLocked`

1. 如果已有 current，先从混音器移除。
2. 更新 current 字段和播放状态。
3. 标志：
   - `MixerChanNoRampin`
   - `AutoFree`
   - 不开始播放时再加 `MixerChanPause`
4. `MixerAddChannel(mixer, handle, flags)`。
5. 给句柄设置 `End | Mixtime` 同步回调。
6. 把混音器位置设为 0（清掉旧缓冲，让新曲立刻生效）。
7. 重新应用混音器音量。

### 10.7 无缝续播回调 `OnMixtimeTrackEnd`

在 BASS 原生混音线程的最后一个采样点触发：

1. 加锁：
   - 校验触发通道就是当前通道，且未销毁
2. 记录完成曲目和时长。
3. 如果存在 next：
   - 取出 next 句柄、曲目、时长并清空槽位
   - **在同一个回调内**立刻 `MixerAddChannel(mixer, next, NoRampin | AutoFree)`
   - 给 next 设置同一个 `End | Mixtime` 回调
   - 将 next 提升为 current，状态继续播放
   - 如果添加失败，释放 next，清空 current
   - **不重置 mixer 位置**，避免丢掉当前曲尾部缓冲
4. 如果没有 next：清空 current。
5. 释放锁后，用线程池投递事件：
   - 先触发 `TrackFinished(finishedTrack, secs)`
   - 有提升曲目则触发 `GaplessAdvanced(promotedTrack)`
   - 否则触发 `TrackEndedWithoutNext(finishedTrack)`
6. 所有上层回调都通过线程池异步执行，避免阻塞原生音频线程。

`AudioPlayerService` 接到 `GaplessAdvanced` 后：
- 清预取标记
- 清队列 `IsPlaying`，按 Id 找出新曲下标并标记
- 设置 `IsPlaying = true`
- 启动定时器
- 发 `PositionUpdated(0, Duration)`
- 发 `TrackChanged`
- 发 `PlayStateChanged(true)`
- 发 `GaplessTrackAdvanced`

接到 `TrackEndedWithoutNext` 后：
- 设置暂停状态、停定时器、发状态
- 调 `GetNextTrack(manual: false)` 取下一首
- 发 `RequestPlayTrack(next)` 让 MainWindow 重新解析 URL 播放

### 10.8 暂停、恢复、静音、释放

- `Pause`：给 current 加 `MixerChanPause` 标志
- `Resume`：清 `MixerChanPause` 标志
- `SilenceAndDetachCurrent`：
  - 记录旧句柄并清 state
  - 从混音器移除旧句柄
  - mixer 位置归零
  - 后台线程释放旧句柄
- `ClearPreload`：清空 next 并后台释放
- `Seek`：
  - 当前流按目标秒转字节并设置位置
  - mixer 位置归零
- `Dispose`：
  - 释放 current、next、mixer、FLAC 插件，最后 `Bass.Free()`
- `FreeChannelDetached`：后台任务移除并释放旧通道

---

## 11. 封面缓存与氛围色

### 11.1 `ImageCacheService`

目录：`%AppData%/CloudLitePlayer/covers`

HTTP 客户端配置：

- 连接池生命周期 3 分钟
- 空闲超时 45 秒
- 每服务器最多 6 连接
- 自动解压 gzip/deflate
- 超时 6 秒
- UA `Mozilla/5.0`

内存缓存：

- 两套独立 LRU，避免大图挤占小缩略图：
  - 小图池：`decodeSize <= 100`，最多 20 张
  - 大图池：最多 4 张
- 最大解码尺寸限制 400px
- 缓存键：`{带尺寸参数的 URL}#{decodeSize}`
- 命中时移动到 LRU 头

并发控制：

- `ConcurrentDictionary<string, Task<BitmapImage?>> _inFlight`：相同 URL 并发请求只下载一次
- `SemaphoreSlim(3, 3)`：解码并发最多 3

下载与解码流程：

1. 先查 RAM
2. 查磁盘：`covers/{HashKey(cacheKey)}.jpg`
3. 磁盘没有则网络下载
   - `BuildCdnCandidates` 对网易云 `p1~p4.music.126.net` 生成候选域名逐个重试
   - 单次请求 4.5 秒超时
4. 成功后异步写磁盘
5. 等信号量后在后台线程解码
6. 放入对应 LRU

磁盘清理：

- 启动时后台执行 `PruneDiskCacheIfOversized`
- 超过 260 张时按最后写入时间排序删除最旧的，直到剩 180 张
- 另提供统计和手动清理接口

尺寸 URL：

- 网易云追加 `param={size}y{size}`
- QQ 按自身参数规则调整

### 11.2 `ColorExtractor`

输入任意 `BitmapSource`：

1. 缩到 24x24，转 BGRA32，取像素字节。
2. 累加总体 RGB 平均。
3. 每像素：
   - 转 HSL
   - 过滤 `L < 0.08` 或 `L > 0.92`
   - 按 `H / 30` 分 12 个色相桶
   - 权重：`(S * 2.2 + 0.15) * (1 - |L - 0.45|)`
   - 桶内累加加权 RGB 和总权重
4. 过滤权重 <=0.1 的桶，按权重降序。
5. 主色：
   - 取最大桶的平均色
   - `TuneForAmbient`：饱和度 `max(S*1.28, 0.42)` clamp 到 `[0.32,0.85]`；亮度 `L*0.35 + 0.34*0.65` clamp 到 `[0.22,0.52]`
   - 没有桶时用全图平均色调为 L=0.30、minS=0.30
6. 次色：
   - 在剩余桶中找色相距离 >=2 的桶（12 桶环形距离）
   - 没有就用第二桶
   - 参数目标 L=0.28、minS=0.38
   - 只有一个桶时主色色相 +35°、L=0.26
7. 强调色：
   - 有第三桶则用，目标 L=0.38、minS=0.50
   - 否则主色色相 -40°、L=0.36
8. `DeepBase`：
   - `R = clamp(primary.R*0.22+8, 8, 36)`
   - `G = clamp(primary.G*0.22+8, 8, 36)`
   - `B = clamp(primary.B*0.22+12, 10, 42)`

---

## 12. 本地缓存与设置

### 12.1 `AppSettings`

`AppSettingsService` 路径：`%AppData%/CloudLitePlayer/settings.json`

字段：

- 主题：`ThemePreset`，默认 `RosePaper`
- `EnableAmbientMotion`（默认 true，启动被强制覆盖）
- `EnableLyricBlur`（默认 true）
- `UltraLowMemoryMode`（默认 false，启动被强制覆盖）
- `TargetFps`（默认 144）
- `PauseFadeMs`（默认 650）
- `Quality`、`QQQuality`（默认 ExHigh）
- `ShowLyricsTranslation`（默认 true）
- 桌面歌词：
  - `DesktopLyricsOnMinimize`（可空）
  - `DesktopLyricsClickThrough`
  - `DesktopLyricsStyle`（默认 `Immersive`，可选 `Classic`）
  - 经典/沉浸两套字号、宽高
  - 透明度、位置 Left/Top

加载和保存均吞掉异常，损坏或缺失时回落默认值。

### 12.2 `LocalCacheService`

#### 启动缓存 `startup_cache.json`

结构 `StartupCacheData`：

- `User`
- `UserPlaylists`
- `DiscoverPlaylists`
- `TopLists`
- `NewSongs`
- `LikedSongIds`
- `LastPlayedTrack`
- `LastQueue`
- `LastQueueSourceName`

保存队列时的裁剪逻辑：

- 取当前曲目在队列中的下标
- 从 `max(0, 当前-15)` 开始
- 最多保存 50 首

#### 歌单缓存 `playlists/{cacheKey}.json`

- `LoadPlaylistTracks(cacheKey)` / `SavePlaylistTracks(cacheKey, tracks)`
- 用于每日推荐、歌单等曲目列表秒开
- 内存层还有 `Dictionary<string, List<TrackItem>> _playlistMemoryCache`

### 12.3 最近播放

文件：`%AppData%/CloudLitePlayer/recent_tracks.json`

`RecordRecentTrack`：

- 按 `Id + Source` 去重（这是少数把 Source 纳入判断的地方）
- 插入到最前
- 最多保留 100 首
- 如果当前正在看统计页，立即刷新列表
- 后台线程写文件
- 统计页 `OpenListeningStatsAsync` 实际展示最近播放列表，而非完整听歌统计页（网易云的听歌统计接口额外提供排行/等级数据，在别处使用）

### 12.4 诊断日志

`DiagnosticLogger`：

- 目录：`%AppData%/CloudLitePlayer/logs`
- 文件：`app.log`，滚动到 `app.prev.log`
- 单文件上限 512KB
- 格式：`[时间] [级别] [分类] 消息`
- 写日志加锁
- 不记录 Cookie/Token 等敏感信息
- 所有异常吞掉

`crash.log` 由 `App` 记录未处理异常，超过 512KB 会删除重建。

---

## 13. 漫游与听歌统计

### 13.1 漫游

网易云：

- `NavRoam_Click` 设置 `_isRoamingMode = true`
- 调用 `GetPersonalFmAsync` 获取初始歌曲
- 设播放模式为顺序
- 将队列设为漫游歌曲，打开歌词页，播放第一首
- 立即调用 `FetchMoreRoamTracksIfNeededAsync` 预取下一批

无限补充：

- 队列剩余 <=2 且当前没有拉取任务时触发
- 网易云再次调用 `GetPersonalFmAsync`
- 追加时按 Id 去重
- 如果接口返回空，`GetPersonalFmAsync` 回退到新歌推荐

QQ 漫游：

- 使用雷达歌单接口，分页游标 `_qqRoamPage`
- 每页通常 10 首
- 按 `ExternalId` 去重追加

### 13.2 统计

网易云接口层提供：

- `GetListenStatsAsync`：等级、累计听歌数
- `GetListenRankAsync`：周/总排行
- `GetCollectedAlbumsAsync`：收藏专辑

QQ 接口层提供：

- `GetListeningStatAsync`：今日听歌秒数、等级、等级名、当前/下一等级值
- `GetFriendRankAsync`：好友日榜
- `GetListenRankAsync`：最近播放按 `listenCnt` 排序

`MainWindow.OpenListeningStatsAsync` 目前直接展示最近播放列表（`_recentTracks`），尚未把这些接口全部渲染成独立统计页面；`StatsRankRow` / `StatsFriendRow` 模型存在但使用较少。

---

## 14. 低功耗与内存管理

### 14.1 内存裁剪

- 45 秒周期定时器 `TrimIdleMemory`：
  - 后台低功耗时传 `trimWorkingSet = true`，即调用 Win32 `SetProcessWorkingSetSize` 压缩工作集
  - 前台时只做 GC，不动工作集，避免掉帧
- 30 秒周期 `TryTrimWhenIdle`：
  - 检查用户空闲时间
  - 清空歌单内存缓存并轻量裁剪
  - 深度空闲且歌词页未打开时可能进一步释放
- 歌曲列表封面只预取前 12 张 64px
- 切歌预加载下一首 400px 封面
- 最小化时释放歌词列表和大图资源，恢复时重新加载

### 14.2 全屏/最小化低功耗模式

每 2 秒检查一次 `DetectOtherAppFullscreen`：

- 最小化或未加载时跳过
- 前台窗口是自己则不算
- 同进程弹窗/桌面歌词不算
- 桌面和任务栏窗口类 `Progman / WorkerW / Shell_TrayWnd` 不算
- `SHQueryUserNotificationState`：
  - `3` 独占 D3D 全屏游戏 -> 视为被遮挡
  - `2` 全屏应用/浏览器 F11/无边框全屏
  - `4` 演示模式
- 前景窗口必须和播放器在同一显示器，避免双屏误判
- 同屏最大化窗口也算遮挡
- 几何判断：
  - 前景窗口铺满显示器工作区（容差 16px）
  - 或完全盖住播放器矩形（容差 8px）

`UpdateLowPowerBackgroundState`：

- 进入条件：最小化或检测到全屏遮挡
- 调用 `_player.SetBackgroundMode(shouldSleep, keepLyricTicks = shouldSleep && 桌面歌词开启)`
- 进入后：
  - 停歌词平滑滚动、封面律动、背景动画
  - 停空闲裁剪定时器
  - 隐藏 `MainShellGrid`
  - 清空歌单内存缓存和隐藏歌手视觉
  - 清空图片大图 LRU 池
  - 清空氛围色 mesh / 大封面 / 歌词背景图
  - 未开启桌面歌词时释放歌词列表
  - 内存裁剪定时器缩短为 15 秒并立即裁剪工作集
- 退出后：
  - 恢复界面可见性、定时器和动画
  - 重新绑定歌词
  - 补加载当前封面
  - 桌面歌词窗口恢复置顶不激活

音频播放全程不中断，仅降低 UI 刷新频率。

### 14.3 其他性能优化

- 列表批量替换整表，而不是逐项 Add 到 ObservableCollection
- 过滤输入 140ms 防抖，过滤只影响显示列表，不裁剪播放队列（`QueueSourceOf`）
- 搜索请求可取消，且用 `_activeViewKey` 防止旧请求覆盖新页面
- Loading 遮罩用代际号 `_loadingGeneration` 配对，防止旧请求误关新请求遮罩
- 骨架屏动画用 Storyboard，结束即停止释放时钟
- 缓存冻结的 WPF 画刷和缓动函数，减少重复分配

---

## 15. 桌面歌词窗口（概要）

`DesktopLyricsWindow.xaml.cs` 主要完成：

- 两种显示模式：`Immersive` 多行滚动、`Classic` 单行
- 接收主窗口推送的歌词列表和当前播放位置
- 透明/置顶/不抢焦点窗口，支持拖动、缩放、透明度、字号设置
- `WS_EX_TRANSPARENT` 鼠标穿透模式
- 鼠标穿透后仍可接收控制事件
- 上一首/播放暂停/下一首/译文开关等回调事件委托回主窗口
- 配置变化通过 `ConfigChanged` 回写 `AppSettings` 并保存

---

## 16. 原项目代码特征与值得注意的问题

以下是静态阅读代码能确认的特征和潜在问题，不涉及修改建议。

### 16.1 耦合与边界

1. **`MainWindow.xaml.cs` 承担了过多后端职责**：
   - 播放地址解析
   - 跨源匹配
   - 预取策略
   - 音质切换协调
   - 听歌上报节流
   - 登录轮询
   这些逻辑只能通过阅读 7000 多行代码才能完整梳理。

2. **领域模型与 UI 状态混合**：
   - `TrackItem` 同时是网络解析结果、播放队列元素和 WPF 绑定对象。
   - 歌词模型直接包含模糊半径、透明度、激活状态等动画字段。

### 16.2 唯一标识问题

1. 播放队列、当前曲判断、预取缓存等多处仅用 `Id`，没有统一带上 `Source`。
   - 网易云 Id 是正整数。
   - QQ 部分曲目使用合成负数 Id，但 QQ 歌单和歌手等实体也可能使用负数 Id。
   - 双源共存时存在碰撞或错配的可能。
2. 少数地方（如最近播放去重）正确使用了 `Id + Source`，但不统一。
3. QQ 歌单 Id 采用稳定哈希生成负数，但哈希实现为 `hash*31 + ch` 并 `unchecked`，理论上可能冲突。

### 16.3 播放逻辑细节

1. 随机模式下：
   - `PeekNextTrack` 实际返回顺序下一首。
   - `GetNextTrack` 才是随机取非当前。
   - 这会导致预加载的曲目与手动下一首不一致；无缝回调切到的也是顺序下一首。
2. `PrefetchNextTrackWithSkipAsync` 和 `PrefetchNextTrackUrlAsync` 都可能写同一个 `_prefetchedUrl`，且未共享取消源。
3. `ScrobbleTrackAsync` 接口要求播放 >=10 秒，但客户端切歌前调用阈值是 15 秒；整首结束走另一处触发。
4. `GetSongUrlAsync` 的缓存只对成功结果写入，缓存超过 30 条整体清空，策略简单。
5. `AudioPlayerService.PeekNextTrack` 在随机模式下不考虑历史播放顺序，`GetPreviousTrack` 也是随机而非返回上一首历史。

### 16.4 异常处理风格

1. 客户端层绝大多数方法 `catch` 后返回空列表/默认值/`false`。
2. 好处是单接口失败不易导致页面崩溃。
3. 代价是网络错误、解析错误、权限错误经常被统一表现成“空数据”，排查主要依赖事件触发处和诊断日志。
4. `App` 全局异常处理会记录并吞掉 UI 线程未处理异常，保证进程不退出的同时可能掩盖功能缺陷。

### 16.5 双源实现的重复与差异

1. 网易云与 QQ 各自维护完全独立的客户端、缓存、Cookie 和登录流程。
2. 业务层多处 `if (source == ...)` 分叉，例如喜欢状态、歌单加载、歌词、搜索、推荐、漫游。
3. 音质枚举统一，但两个平台的实际权限判断、资源探测、错误码和降级策略差异很大。
4. QQ 不可播放时会自动到网易云搜索同曲并播放，这属于原项目实际存在的跨源兜底行为。

### 16.6 隐私与本地数据

1. 所有 Cookie、Session、设置、最近播放、封面缓存均在 `%AppData%/CloudLitePlayer/`。
2. 代码未见遥测上报；诊断日志明确不写 Cookie/Token。
3. 但 session 文件和 QQ Cookie 文件是明文保存，原项目依赖本机用户目录权限隔离。

---

## 17. 网易云相关代码索引

| 主题 | 位置 |
|---|---|
| 网易云加密 weapi/eapi | `Services/NeteaseCrypto.cs` |
| 网易云请求与全部接口 | `Services/NeteaseApiClient.cs` |
| 二维码登录、session、用户资料 | `NeteaseApiClient.cs` 124-225 |
| 歌单/推荐/排行/统计/收藏/歌手/搜索 | `NeteaseApiClient.cs` 231-1091 |
| 播放地址解析与降级 | `NeteaseApiClient.cs` 1097-1207 |
| 临时音频下载 | `NeteaseApiClient.cs` 1209-1245 |
| 听歌上报 | `NeteaseApiClient.cs` 1270-1304 |
| 歌词接口 | `NeteaseApiClient.cs` 1306-1331 |
| 曲目字段解析 | `NeteaseApiClient.cs` 1335-1403 |
| LRC/翻译解析 | `Services/LrcParser.cs` |
| 播放地址统一编排与 QQ 兜底 | `MainWindow.xaml.cs` 3879-3987 |
| 起播与预取 | `MainWindow.xaml.cs` 3989-4138 |
| 歌词加载与同步 | `MainWindow.xaml.cs` 4496-4768 |
| 播放队列、模式、淡入淡出 | `Services/AudioPlayerService.cs` |
| 无缝 BASS 引擎 | `Services/BassGaplessEngine.cs` |
| 音质选择与即时切换 | `MainWindow.xaml.cs` 5309-5534 |
| 启动缓存与恢复 | `MainWindow.xaml.cs` 396-458, 895-955 |
| 最近播放 | `MainWindow.xaml.cs` 1647-1688 |
| 低功耗检测与切换 | `MainWindow.xaml.cs` 5873-6012 |
| 听歌上报调用点 | `MainWindow.xaml.cs` 6828-6871 |
| 设置读写 | `Services/AppSettingsService.cs` |
| 本地缓存 | `Services/LocalCacheService.cs` |

---

## 18. 总结

原版 PureTune 的网易云侧核心由四部分组成：

1. **协议层**：weapi/eapi 加密、Cookie/Session、二维码登录、匿名访客 Cookie。
2. **数据接口层**：歌单、推荐、每日推荐、搜索、专辑、歌手、歌词、喜欢、听歌统计、播放地址多级降级。
3. **播放编排层**：当前音源分流、URL 缓存与预取、低音质降级、听歌上报、音质切换。
4. **播放层**：队列/模式/淡入淡出由 `AudioPlayerService` 管理，BASS 引擎负责常开混音器、双解码流预热、Mixtime 回调拼接。

原项目最值得参考的实现集中在：

- `NeteaseCrypto` 的 weapi/eapi 纯托管加密
- `NeteaseApiClient` 的接口兜底与容错解析
- `LrcParser` 的双指针翻译匹配
- `AudioPlayerService` 对播放状态、取消、淡入淡出和预取时机的管理
- `BassGaplessEngine` 的常开 mixer + 预热 next + Mixtime 拼接模型
- `LocalCacheService` / 启动缓存的“先本地秒开、再后台刷新”策略

同时，原项目的主要复杂度来自 `MainWindow.xaml.cs` 中大量 UI 与业务混杂的代码，以及双音源共存带来的条件分支和 Id 语义不一致。
