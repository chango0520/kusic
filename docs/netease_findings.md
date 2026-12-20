# 网易云 weapi 接口探测记录（2026-12-20）

环境：proot 工作区，匿名（无登录 Cookie），出口为手机网络。
脚本：`probe/netease_probe.py`，结果：`probe/probe_result.json`。
参考实现：`@neteasecloudmusicapienhanced/api` 4.42.0（npm 包解包核对过 `util/crypto.js`、`util/request.js`）。
结果：**12/12 通过**（其中 1 项是 eapi 对照）。

## 最重要的发现：weapi RSA 公钥已更换

- 旧公钥（网上大量老代码、以及 PureTune 报告的描述）：
  `...V8k4cBFMXBk/IbsQLo7tYZSQgr0uVj2jSEMnjSyiMB+BoBusRMHILQ/5qTGBhjcnk5CVaFUpXyuajBz11QIDAQAB`
- **当前公钥**（api-enhanced 4.42.0）：
  ```
  MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDgtQn2JZ34ZC28NWYpAUd98iZ37BUrX/aKzmFbt7clFSs6sXqHauqKWqdtLkF2KexO40H1YTX8z2lSgBBOAxLsvaklV8k4cBFK9snQXE9/DDaFt6Rr7iVZMldczhC0JNgTz+SHXT6CBHuX3e9SdB1Ua44oncaTWz7OBGLbCiK45wIDAQAB
  ```
- 用旧公钥的症状：**HTTP 200、Content-Length: 0、空 body，没有任何错误 JSON**，非常容易误判成风控。
- 指数仍是 `010001`（65537），1024-bit，RSA 无填充（`pow(m, e, n)` 左补零到 256 hex）。

## weapi 请求格式（已实测可用）

- `POST https://music.163.com/weapi/{path}`，`Content-Type: application/x-www-form-urlencoded`，表单字段 `params` + `encSecKey`。
- 加密参数（payload JSON）里**始终带 `csrf_token`**：匿名时为空串 `""`，登录后为 Cookie 中 `__csrf` 的值。
- weapi 加密流程与报告一致：AES-128-CBC（key=`0CoJUm6Qyw8W8jud`，iv=`0102030405060708`，PKCS7，输出 base64）→ 再用 16 位 base62 随机 `secretKey` 做一次 AES-128-CBC → `encSecKey = RSA(secretKey 反转)`。
- 请求头：桌面浏览器 UA（api-enhanced 用 Mac Chrome/124 Edg）、`Referer: https://music.163.com`。
- 匿名也建议带 `Cookie: os=pc; appver=3.1.17.204416; channel=netease`（不带也能通，但官方形态更稳）。

## 实测接口

| 接口（weapi 路径） | 参数 | 结果 |
|---|---|---|
| `/weapi/nuser/account/get` | `{}` | 匿名 `{code:200, account:null, profile:null}`；登录态检查用 |
| `/weapi/cloudsearch/pc` | `s, type:1, limit, offset, total:true` | `result.songs[]`，含 `id/name/ar/al/dt/fee`；单次 1s 左右 |
| `/weapi/song/enhance/player/url/v1` | `ids:"[id]", level, encodeType` | `data[0]` 含 `url/level/br/size/freeTrialInfo/fee` |
| `/weapi/song/enhance/player/url` | `ids, br` | 旧接口仍可用（匿名 128k 正常） |
| `/weapi/v6/playlist/detail` | `id, n, s` | `playlist.trackIds[]` + `playlist.tracks[]`（热歌榜 200 首全部返回） |
| `/weapi/v3/song/detail` | `c:'[{"id":1},...]'` | `songs[]`，批量 3 首正常 |
| `/weapi/song/lyric` | `id, lv:-1, kv:-1, tv:-1, rv:-1, _nmclfl:1` | `lrc.lyric`、`tlyric.lyric` |
| `/weapi/login/qrcode/unikey` | `type:3` | `{code:200, unikey}` |
| `/weapi/login/qrcode/client/login` | `key, type:3` | 顶层 `{code:801, message:"等待扫码"}`（**不是**嵌套在 message 字符串里） |
| eapi `/api/cloudsearch/pc`（对照） | 同搜索 | 匿名也可用，返回 3 首 |

### 扫码登录要点

- 当前社区实现（api-enhanced）用 **`type: 3`**；报告里写的 `type: 1` 已过时。
- 二维码内容：`https://music.163.com/login?codekey={unikey}`。
- 轮询返回顶层 `code`：800 过期 / 801 等待 / 802 已扫待确认 / 803 成功；803 时通过 `Set-Cookie` 拿 `MUSIC_U`、`__csrf` 等（待真机扫码确认一次）。

### 播放地址行为（匿名）

- 实测请求 `lossless/hires/jyeffect/jymaster` 时，服务端**自动降级**返回最高可用挡位（实测为 `exhigh/320k`），不报错；所以 1.0 不需要模仿原项目写多级尝试链，直接用 v1 请求目标音质、再按返回的 `level` 显示真实音质即可。
- 匿名可正常拿 standard / higher / exhigh 的直链并拉取音频字节。
- **VIP 歌曲**（`fee=1`）匿名返回 128k **试听片段**，带
  `freeTrialInfo: {fragmentType:-1, start:0, end:30 或 45, algData:{...}}`。
  UI 必须识别：提示“试听 30/45 秒”，且不要把它当完整曲目做无缝衔接/听歌上报。
- 直链 `http://` 与把协议换成 `https://` 后都可拉流（Range 请求返回 206、`audio/mpeg`），Android 端可统一强制 https。

## 还没测（需要登录态）

- `/weapi/user/playlist`（我的歌单）、`/weapi/song/like/get`（喜欢的音乐）
- 登录后各音质实际权限（尤其 lossless/hires）
- 803 扫码成功时的 Set-Cookie 细节、`MUSIC_U` 过期表现

测这些需要一份真实的 `MUSIC_U` Cookie，不要提交进仓库或贴进聊天。

## 给 Kotlin 实现的备忘

1. weapi 用上面的新公钥；AES 用 `AES/CBC/PKCS5Padding`，Base64 标准编码；RSA 用 `BigInteger.modPow`，输出 128 字节 hex。
2. CookieJar 保存 `MUSIC_U`、`__csrf`；每次 weapi payload 自动注入 `csrf_token`。
3. 登录态检查：`nuser/account/get` 的 `profile` 是否非空。
4. 取链统一走 `/weapi/song/enhance/player/url/v1`，检查 `freeTrialInfo` 和实际 `level`。
5. 1.0 未登录也能搜索+播放；登录解锁“我的歌单”。
