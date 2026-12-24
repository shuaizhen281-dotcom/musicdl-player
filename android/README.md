# 声轨 · Soundtrack（Android 独立版）

完全脱离电脑的 Android 音乐 App：搜索、流式播放、同步歌词、播放队列、最近播放、下载到手机，后台/锁屏/通知栏可控。四个音源（咪咕、酷我、网易云、QQ 音乐）用 Kotlin 原生重写，逻辑对齐 musicdl 2.14.2。

设计文档见 [`docs/design.md`](docs/design.md)。

## 构建

环境：JDK 17、Android SDK（platform `android-35`、build-tools `35.0.0`）。SDK 路径写在 `local.properties`（`sdk.dir=...`）。

```powershell
cd android
$env:JAVA_HOME = 'D:\Program Files\Java\jdk-17.0.1'
$env:ANDROID_HOME = 'D:\dev\android-sdk'
.\gradlew.bat assembleDebug --console=plain
```

产物：`android/app/build/outputs/apk/debug/app-debug.apk`。

> Windows 提示：若 `PATH` 中带引号（例如 `...;"C:\Program Files\Java\jdk1.8.0_202\jre\bin";...`），Gradle 测试 worker 的 `-Djava.library.path` 会被引号截断导致测试 JVM 启动失败。先在当前 PowerShell 里清理：`$env:Path = $env:Path -replace '"',''`。

## 安装到手机

1. 手机开启「开发者选项 → USB 调试」，用数据线连接，或把 APK 发到手机（微信/网盘/局域网）直接点开安装。
2. `adb install -r app\build\outputs\apk\debug\app-debug.apk`
3. 首次启动会请求「通知」权限（Android 13+）：允许后可在通知栏看到播放控制与下载进度；拒绝也能正常播放，只是没有通知栏控件。
4. Android 9 及以下会额外请求存储权限，用于把歌曲保存到 `Music/声轨/`；Android 10+ 通过 MediaStore 写入，无需权限。

## 测试

```powershell
# 离线单测：加密向量（对齐 Python 参考实现）、LRC 解析、格式化、JSON 模型
.\gradlew.bat testDebugUnitTest --console=plain

# 联网端到端：四个源真实搜索 → 解析 → Range 探测 → 歌词（默认跳过）
$env:SOUNDTRACK_LIVE = '1'
.\gradlew.bat testDebugUnitTest --tests "com.soundtrack.music.LiveSourcesTest" --console=plain
```

2026-12-19 实测：四个源各取前 3 首，12/12 解析成功并通过 Range 探测，四个源歌词均可获取。

## 结构

```
app/src/main/java/com/soundtrack/music/
├── SoundtrackApp.kt           Application：单例装配
├── MainActivity.kt            edge-to-edge 容器 + AppRoot（首页/Mini 播放器/各 Sheet）
├── data/
│   ├── model/Models.kt        Track / ResolvedAudio / LyricLine / HistoryEntry / DownloadEntry
│   ├── source/
│   │   ├── Http.kt            OkHttp 封装 + AudioProbe（Range bytes=0-1 探测真实音频）
│   │   ├── MusicSource.kt     音源接口、RateOption、JsonScan（从任意 JSON 里找音频 URL）
│   │   ├── MiguSource.kt      搜索 / listen-url v2.4（签名解密 + 降级）/ 歌词
│   │   ├── KuwoSource.kt      搜索 / 无损解析（海棠、nxinxz）/ 官方 convert_url2 / raw 歌词转换
│   │   ├── NeteaseSource.kt   搜索 / eapi 官方 / 海棠兜底 / 歌词
│   │   ├── QqSource.kt        搜索 / vkeys 逐档音质 / 多解析兜底 / 官方 vkey / 歌词
│   │   └── crypto/            KuwoCrypto（DES 变体移植）、EapiCrypto（AES-ECB）
│   └── repo/                  SettingsStore / LibraryStore / MusicRepository（并发搜索 + 缓存）
├── playback/                  PlaybackEngine（ExoPlayer + 懒解析 + 失败重解析）、PlaybackService
├── download/                  DownloadRepository（流式写 MediaStore）、DownloadService（前台通知）
├── ui/                        HomeScreen / MiniPlayer / NowPlayingSheet / Sheets / theme / components
└── util/                      Format.kt（时长/大小/速度/文件名/实体清洗）、LyricParser.kt、Quality
```

## 关键行为

- **播放服务与通知栏**：`PlaybackEngine` 启动时通过 `MediaController` 绑定 `PlaybackService`，Media3 据此注册会话、生成媒体通知并把服务提升为前台服务；播放中不依赖 `startForegroundService` 裸启动（那会在约 5–10 秒后触发系统 `ForegroundServiceDidNotStartInTimeException` 闪退）。通知栏固定提供「上一首 / 播放暂停 / 下一首」三个按钮：上一首/下一首是自定义会话命令，直接驱动 `PlaybackEngine` 的队列；耳机线控、蓝牙和系统媒体的切歌命令也通过 `onPlayerCommandRequest` 映射到同一队列。
- **切歌不中断前台状态**：当前曲目结束前约 400ms 预切到下一首（并提前缓存下一首地址），避免 ExoPlayer 停在 `STATE_ENDED` 导致服务退出前台；息屏后台自动连播也不受影响。
- **崩溃日志**：未捕获异常会写入应用私有目录 `last_crash.txt`，下次打开「设置 → 诊断 → 上次崩溃日志」可一键复制；同时输出到 logcat 的 `SoundtrackCrash` tag。
- **配色（1.0.4「薄荷晨雾」）**：浅色清新主题——雾白青底 `#F2F9F6`、纯白卡片、松墨绿文字 `#16332C`，主色薄荷绿 `#10A882`（文字用深翡翠 `#0A8068`），青蓝 `#0D9A93`、珊瑚 `#E86F55`、天蓝 `#3A8FE0`、蜜黄 `#C4881C` 做四音源与点缀；状态栏/导航栏改用深色图标，启动图标同步换成薄荷底四色声波。
- **播放页歌词**：歌词为默认主舞台（歌词 / 封面 / 队列三段切换）；当前行居中、主色高亮带柔光、翻译行次级字号；上下渐隐遮罩；手动滑动后暂停跟随，5 秒后自动回到当前行，期间显示「回到当前」按钮；点击任意歌词行跳转；加载中为骨架占位，无歌词可一键重试。
- **低开销刷新**：播放进度独立为 `PlaybackProgress` 流（250ms），只有进度条、歌词当前行、Mini 播放器进度线订阅它；整页、列表、封面不再随进度重绘。
- **播放页状态栏切换**：播放页右上角的全屏按钮可即时隐藏/显示系统状态栏（默认隐藏，可上滑临时唤出），选择会记住；「设置 → 外观 → 播放页隐藏状态栏」是同一个开关。关闭播放页时状态栏自动恢复。
- **音源开关**：默认只开咪咕；其余三个在首页芯片或设置里随时开关，切换后自动重跑当前搜索。
- **懒解析**：搜索只拿元数据；点播/下载时才解析真实地址，`AudioProbe` 只请求前 2 字节验证是音频（拒绝 HTML/JSON 错误页），结果缓存 12 分钟；播放报错时强制重解析一次。
- **音质徽标**：按实际拿到的文件判定（FLAC/WAV/APE → SQ；MP3/M4A ≥ 250kbps → HQ），无损请求降级成 MP3 不会被标成 SQ。
- **下载**：保存到系统「音乐/声轨/」（`RELATIVE_PATH = Music/声轨`，API 29+），有进度/速度/取消/重试/移除，完成后可直接离线播放；同一时间可并行多个任务。
- **播放**：Media3 `MediaSessionService` 提供通知栏/锁屏/耳机控制；切歌、上一首、随机、单曲/列表循环、拖动进度、歌词自动定位并点击跳转。
- **缓存与持久化**：队列、最近 60 条播放历史、已完成下载、音源开关、音质偏好、最近搜索全部 JSON 存在 SharedPreferences。

## 已知限制

- 未登录/VIP 限制以平台实际返回为准：需要付费的音质会回退到可用的 MP3 或解析失败并提示。
- 第三方解析接口（海棠、nxinxz、vkeys、hk0cc 等）可能失效；代码里按顺序多路兜底，单路失效不影响整体。
- 歌词为纯 LRC/翻译合并展示，不含逐字歌词动画。
- 仅构建了 debug APK；release 签名与上架未包含。
- 没有真机/模拟器环境做 UI 截图级验证，界面与交互需在手机上实测确认。

## 版本记录

- **1.0.4**（versionCode 5）：全新「薄荷晨雾」浅色清新配色（含启动图标、状态栏/导航栏深色图标、弹窗与底栏适配）；已包含 1.0.3 的通知栏「上一首 / 下一首」修复。
- **1.0.3**（versionCode 4）：通知栏/锁屏固定显示「上一首 / 播放暂停 / 下一首」；上一首、下一首改用自定义会话命令驱动应用内队列（ExoPlayer 单曲播放列表不会上报“可切下一首”，导致之前没有下一首按钮）；耳机线控 / 蓝牙切歌命令同步接入队列。
- **1.0.2**（versionCode 3）：新增播放页状态栏显示/隐藏切换（播放页右上角全屏按钮 + 设置 → 外观开关，持久化，退出播放页自动恢复）；状态栏/导航栏图标固定浅色，系统浅色模式下不再看不清。
- **1.0.1**（versionCode 2）：修复播放数秒后闪退（补齐 MediaController 连接，使 Media3 正常进入前台并显示媒体通知）；切歌前预解析/预切歌避免前台状态中断；播放页与歌词重做（歌词主舞台、居中高亮、渐隐、手动浏览暂停跟随、点击跳转、骨架/重试）；进度流拆分降低重组开销；新增崩溃日志记录与设置页查看/复制。
- **1.0.0**（versionCode 1）：首个可用版本。
