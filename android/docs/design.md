# 声轨 Android 独立版 · 设计文档

日期：2026-12-19
状态：已批准，已实现（v1.0.0，debug APK 已构建；真机验收待进行）

## 1. 要做什么

一个**完全不依赖电脑**的 Android 音乐 App：在手机上直接搜索、流式播放、看歌词、管理队列、下载到手机，后台和锁屏也能控制。

和现有桌面的关系：复用品牌（声轨 · Soundtrack）、配色与交互习惯；引擎按 musicdl 2.14.2 的四个音源用 Kotlin 重写。

**成功标准**（装到真机上）

- 输入关键词，咪咕 / 酷我 / 网易云 / QQ 四个源并行出结果，搜到一条显示一条
- 点任意一条立刻出声，能拖动进度、切歌、看同步歌词
- 锁屏 / 通知栏有播放控制，切到后台、锁屏不断播
- 点下载能存到手机「音乐/声轨/」，有进度、速度、取消和已完成列表
- 断网、单个源挂掉或限流，不影响其他源

**不做**：账号登录 / VIP、歌单导入、桌面组件、投屏、iOS、连电脑模式。

## 2. 路线选择

| 路线 | 结论 | 原因 |
|---|---|---|
| A. Chaquopy 内嵌 Python + WebView | 不选 | APK 60–90MB、冷启动慢；后台播放和系统媒体控制是二等公民 |
| **B. Kotlin 原生重写（选定）** | **采用** | APK 小（约 12–18MB）、启动快、Media3 后台播放/通知栏是系统级；四个源的逻辑已逐行核对，可在 Kotlin 里实现并用 JVM 单测对齐 |
| C. 原生界面 + Python 引擎 | 不选 | 仍有 A 的体积/启动问题，还要做跨语言桥接 |

桌面版 `app.py`、`static/`、`app_desktop.py` 一律不动，Android 工程放在新目录 `android/`。

## 3. 技术选型

- 语言 / UI：Kotlin 2.0 + Jetpack Compose（Material 3），单 Activity，深色主题
- minSdk 24，target/compileSdk 34
- 网络：OkHttp 4 + `org.json` 解析（三个平台的返回格式差异大，动态 JSON 更省事）
- 播放：AndroidX Media3 `ExoPlayer` + `MediaSessionService`（后台播放、通知栏、锁屏、音频焦点、耳机拔出暂停）
- 图片：Coil（封面加载，带各源 Referer）
- 下载：OkHttp 流式下载 + 前台服务通知；API 29+ 写 MediaStore，API 24–28 写公共 Music 目录
- 持久化：SharedPreferences 存 JSON（队列、最近播放 60 条、最近搜索 4 个、音源开关、下载记录）
- 并发：协程 + `Flow`，每源独立超时（咪咕 25s、酷我 30s、QQ 25s、网易云 15s），单源失败只标该源
- 构建：Gradle 8.9 + AGP 8.5.x + JDK 17（本机已装）；本机没有 Android SDK，需要下载 command-line tools + platform-tools + platforms;android-34 + build-tools;34.0.0（约 300MB）

## 4. 四个音源怎么移植

统一模型：每个源实现 `MusicSource`，提供 `search(keyword): Flow<SearchEvent>`；先拿搜索列表，再对每条解析可播地址 + 体积/格式 + 歌词，解析一条发一条，全部带各自的 UA / Referer / Cookie。

### 4.1 咪咕（默认开）

- 搜索 `GET https://c.musicapp.migu.cn/v1.0/content/search_all.do`：headers 带 `ua: Android_migu`、`version: 6.8.8`、`channel/subchannel: 014021I`；`signature: 1` 时响应是加密的：`seed=raw[3]`，`plain[i]=(raw[4+i]+seed-key[i%len])&0xFF`，key=`Jk8qzuePiJ1qE3mDYhLQ3T73DtDoAhLP`
- 播放地址：对 `rateFormats + newRateFormats + audioFormats` 按体积降序，逐个请求 `GET https://c.musicapp.migu.cn/strategy/listen-url/h5/v2.4`（`contentId/copyrightId/resourceType/netType=01/toneFlag/scene/lowerQualityContentId`，headers `birth: h5page`、`signature: 1`），解密取 `data.url`；失败回退 `https://app.pd.nf.migu.cn/MIGUM3.0/v1.0/content/sub/listenSong.do?...`；把 `MP3_128_16_Stero` 替换成 `MP3_320_16_Stero`
- 歌词：`GET https://app.c.nf.migu.cn/MIGUM3.0/strategy/pc/listen/v1.0?...&resourceType=2&toneFlag=PQ` 取 `data.lrcUrl`

### 4.2 酷我

- 搜索 `GET http://www.kuwo.cn/search/searchMusicBykeyWord`（`client=kt&ft=music&strategy=2012&vipver=1&pn/rn&all=kw`），读 `abslist[]`；缺元信息时 `GET https://m.kuwo.cn/newh5/singles/songinfoandlrc?musicId=`
- 播放地址（无损优先，依序试）：
  1. `music.nxinxz.com/kw.php?id=&level=lossless|exhigh|standard&type=json`
  2. `musicapi.haitangw.net/music/kw.php?...`
  3. `music.xcloudv.top/php/kuwo_backup_source.php`（POST `action=url&songid=&yz=5`）
  4. 官方 MP3：`http://mobi.kuwo.cn/mobi.s?f=kuwo&q=<encryptquery>`，`query=user=0&corp=kuwo&source=kwplayer_ar_5.1.0.0_B_jiakong_vh.apk&p2p=1&type=convert_url2&sig=0&format=mp3&rid={id}`；`encryptquery` 是 musicdl 里的 DES 变体（`kuwoutils.py` 的 `bittransform/des64`），Kotlin 逐行移植，用 Python 生成测试向量校验
- 歌词：`http://newlyric.kuwo.cn/newlyric.lrc?<buildlyricsparams>`，xor `yeelion` + zlib inflate + gb18030 + raw lrc 转换

### 4.3 网易云

- 搜索 `POST https://music.163.com/api/cloudsearch/pc`（`s/type=1/limit/offset`），带 `Referer: https://music.163.com/`
- 播放地址：官方 eapi `POST https://interface3.music.163.com/eapi/song/enhance/player/url/v1`，按 `jymaster→jyeffect→sky→hires→lossless→dolby→exhigh→standard` 依次尝试。eapi 加密：`md5("nobody" + path + "use" + json + "md5forencrypt")` → 拼 `path-36cd479b6b5-json-36cd479b6b5-digest` → AES-128-ECB（key `e82ckenh8dichen8`）→ hex
- 未登录官方常拿不到地址：按 musicdl 的第三方列表挑 3–5 个简单的做兜底（xingmian / haitangw 等），每个 8 秒超时
- 歌词：`POST https://interface3.music.163.com/api/song/lyric`
- 现状备注：桌面版实测网易云 35 秒超时 0 条；手机端给短超时并清晰显示「无结果」，不拖累别的源

### 4.4 QQ 音乐

- 搜索 `POST https://u.y.qq.com/cgi-bin/musicu.fcg`，body 是 `{"comm":{...}, "music.search.SearchCgiService.DoSearchForQQMusicMobile":{module,method,param}}`；`comm` 含 `cv/v=13020508`、`ct=11`、`tmeAppID=qqmusic`、`uid=3931641530`、`QIMEI36`（先尝试官方 qimei 接口，失败就用 musicdl 的兜底常量 `6c9d3cd110abca9b16311cee10001e717614`）；`param` 含 `searchid=randomsearchid()`、`query`、`search_type=0`、`num_per_page`、`page_num`、`highlight=1`、`grp=1`
- 播放地址（未登录）：`CgiGetVkey` → `POST https://u.y.qq.com/cgi-bin/musicu.fcg`，`{"music.vkey.GetVkey.UrlGetVkey":{...filename:[f"{prefix}{mid}{mid}{ext}"]...}}`，`comm.ct=19`，取 `data.midurlinfo[0].purl` 拼 `https://isure.stream.qqmusic.qq.com/`
- 无损 FLAC：走 musicdl 第三方列表前面的几个（xcvts / xingmian 等）兜底
- 歌词：`GET https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=...&format=json`，base64 解码
- QQ 的 `sign` 只在加密端点用，本方案不走加密端点，不需要移植

### 4.5 公共逻辑

- 音频探测：对候选 URL 发 `Range: bytes=0-1`，从 `Content-Type / Content-Length` 判格式与体积，快速丢弃失效链接
- 播放/下载请求带对应源 headers；地址 403/过期时自动重解析一次
- 歌词统一清洗成 LRC 文本，App 端解析成时间轴行

## 5. 工程结构（`android/`）

```
android/
  settings.gradle.kts, build.gradle.kts, gradle.properties, gradlew(.bat), gradle/wrapper
  docs/design.md                 本文档
  app/build.gradle.kts
  app/src/main/AndroidManifest.xml
  app/src/main/java/com/soundtrack/music/
    App.kt
    data/model/        Track, Quality, SourceId, LyricLine, DownloadTask
    data/source/       MusicSource, MiguSource, KuwoSource, NeteaseSource, QqSource, AudioProbe, Http
    data/source/crypto/ KuwoCrypto, EapiCrypto
    data/repo/         SearchRepository, LibraryStore, DownloadRepository
    playback/          PlayerService, PlayerController, QueueManager
    ui/theme/          Color, Type, Theme
    ui/                HomeScreen, NowPlayingSheet, QueueSheet, DownloadSheet, SettingsSheet, MiniPlayer, components/
  app/src/test/java/...          JVM 单测（加密向量、解析、URL 构造）
```

## 6. 手机界面设计

沿用桌面的「暖色聆听室」：近黑暖底、米白字、金杏色只给“正在播放 / 主操作”。手机上把专辑封面作为唯一的视觉主角，其他都收着。

- **色板**：底 `#0C0A09`；面板 `#131010`；正文 `#F5EFE7`；次要 `#A89E94`；弱 `#6D6560`；金 `#E9B872`；浅金 `#F6D09A`；点缀 `#E08D7A`；渐变 `135° #F6D09A → #E9B872 → #D98D6A`
- **字体**：中文用系统黑体（Roboto + Noto Sans CJK），标题 700、曲名 16sp；时间/体积/编号用等宽数字；不引入额外字体
- **首页（搜索）**：
  ```
  ┌──────────────────────────────┐
  │ ▮▮▮ 声轨            ↓下载  ⚙ │  ← 透明状态栏，氛围模糊封面打底
  │ ┌──────────────────────────┐ │
  │ │ 🔍 搜歌曲、艺人、专辑  ⏎ │ │  ← 大胶囊搜索框
  │ └──────────────────────────┘ │
  │ [咪咕 8] [酷我 8] [QQ 8] [网易云] │  ← 可横滑芯片，带每源计数
  │ 最近： 周杰伦  晴天  …        │
  │ ▶ 播放全部 · 24 首           │
  │ ┌────┬──────────────────┬──┐ │
  │ │封面│ 圣诞星 (feat…)   │SQ│ │  ← 52dp 圆角封面 / 曲名 / 歌手·专辑
  │ │    │ 周杰伦 · 圣… 3:02 │↓ │ │
  │ └────┴──────────────────┴──┘ │
  │              …               │
  ├──────────────────────────────┤
  │ [封面] 曲名        ▶  ⏭      │  ← 常驻迷你播放条（细进度线）
  └──────────────────────────────┘
  ```
  - 单击行立即播放；行尾 `↓` 直接下载；长按弹出「下载 / 加入队列 / 下一首播放」
  - 每源搜索中显示骨架行，源结束芯片显示条数或「×」
  - 空状态：「搜一首歌，或者试试最近搜过的」；无结果：「换个关键词，或打开更多音源」
- **全屏播放页**（点迷你条上滑弹出）：
  ```
  ┌──────────────────────────────┐
  │ ⌄                            │
  │        ╭────────────╮        │
  │        │  放大的封面  │        │  ← 约 76% 宽，28dp 圆角，背后同图氛围光
  │        ╰────────────╯        │
  │  圣诞星 (feat. 杨瑞代)        │
  │  周杰伦 · 咪咕  [SQ] [↓]     │
  │  1:42 ●──────────────── 3:02 │  ← 大拖拽滑块
  │      ⤨    ⏮    ▶    ⏭    ↻   │  ← 金色圆形主播放键
  │  ┌────────────────────────┐  │
  │  │ 歌词 / 播放队列  两个页签 │  │  ← 歌词行自动居中滚动，点行跳转
  │  └────────────────────────┘  │
  └──────────────────────────────┘
  ```
- **队列 / 最近播放**：底部弹层，两个页签；当前曲目金色高亮，行尾 × 删除或切「下一首播放」；最近播放显示「3 分钟前」和是否无损
- **下载**：底部弹层；每项是曲名 + 进度条 + 已下载/总大小 + 速度；完成项显示保存路径和「播放」；失败显示原因和「重试」
- **设置**：音源开关（默认只开咪咕，和桌面一致）、下载音质偏好（无损优先 / 标准 MP3）、清空历史、版本号
- **手机细节**：全部触控目标 ≥ 48dp；edge-to-edge + 手势导航栏 insets；键盘弹出不遮搜索框；系统返回先收播放页再退 App；播放按钮带轻微缩放和触感反馈；遵循「减弱动态效果」；仅深色主题

## 7. 验证方式

1. **JVM 单测**：用 Python 现算的向量核对酷我 DES 加密、网易云 eapi 加密、QQ body 构造、LRC 解析
2. **实网测试**：JVM 里直连四个源，各搜「周杰伦」至少拿到 1 条带可播放 URL 的结果并实际下载前 64KB（本机实测咪咕 8 / 酷我 8 / QQ 8 条可用，网易云超时，已按预期隔离）
3. **构建**：`gradlew assembleDebug` 出 APK，检查包名、图标、权限、明文域名白名单
4. **真机**：本机没有真机和模拟器，需要你装到手机上跑一遍，把问题发我，我再修

## 8. 风险与应对

- **第三方兜底接口不稳定**：每个只给短超时，失败自动换下一个；全部失败就回退官方 MP3
- **网易云大概率搜不出**：隔离超时，界面明确显示该源无结果
- **HTTP 明文**（酷我搜索/歌词/mobi）：`networkSecurityConfig` 只对这几个域名放行
- **没有真机可测 UI**：Compose 代码按 Material 3 规范写，构建产物交给你真机验收；必要时后续加截图测试
- **版权**：仅供学习研究，不内置任何账号 Cookie；未登录能拿到的音质为准
