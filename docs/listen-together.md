# Cove「一起听歌」搭建与整体架构指南

> 一套把“搜歌、播放、歌单、共同状态、AI 点歌、每日私选、跨页面接力、音乐分析”组织成同一个体验的实现方法。
>
> 本文根据 Cove 当前实际架构整理，但已经移除私人数据、账号信息、密钥、设备路径和关系记忆，可以作为独立设计文档分享或用于复刻。

---

## 1. 先说结论：它不是一个播放器，而是一套共同状态系统

普通音乐播放器主要解决三件事：

1. 找到歌曲；
2. 拿到音频；
3. 播放、暂停、切歌。

Cove 的「一起听歌」在此基础上又多解决了几件事：

- AI 可以点歌，但不能只在文字里说“我给你放了”，必须真的生成可播放卡片；
- 用户和 AI 谁选的歌、当前在听什么、来自哪个歌单，都成为真实、可查询的共同状态；
- 主聊天、共读等页面共享同一场听歌体验，不能各自播放一首造成叠音；
- 已导入歌单、播放事件、喜欢或减少推荐等反馈，会形成紧凑的品味信号；
- 「今日私选」只能从已验证、可播放的候选歌曲中选择，LLM 不能凭空发明歌曲；
- 用户说“分析现在这首”时，分析工具直接读取当前共听状态，不再让用户重复发链接；
- 还可以按需接入可选的音乐理解层，让栖渡读取真实声音证据；这属于增强能力，不是一起听歌的基础依赖；
- 网络失败、会员限制、浏览器自动播放限制、并发写入等情况都要有可解释的退路。

因此，比较准确的定义是：

> 「一起听歌」是一个以音乐播放为表面、以持久共同状态为核心、由 AI 和用户共同驱动的媒体协作系统。

---

## 2. 能力分层

推荐把系统拆成六层，而不是把所有逻辑堆在一个页面里。

| 层级 | 主要职责 | 典型模块 |
|---|---|---|
| 音源适配层 | 搜索、歌曲详情、歌词、歌单详情、播放地址、登录态 | `music.py` |
| HTTP/API 层 | 对前端提供稳定接口，代理封面和音频流 | `routes/music.py` |
| 共同状态层 | 保存歌单、当前歌曲、播放事件、阶段总结 | `data/music_library.json` |
| 播放器交互层 | 浮动播放器、队列、歌词、音质、音量、跨页面接力 | `static/chat.html`、`static/reading.html` |
| 策展与 AI 层 | AI 点歌、今日私选、反馈、共同语境注入 | `routes/chat.py`、`music_daily_discovery.py` |
| 可选扩展感知层 | 对当前歌曲做浅听、深听和证据提取；这是独立增强项，关闭后不影响前五层 | `music_analysis/` |

整体关系如下：

```mermaid
flowchart TB
    U["用户操作或自然语言请求"]
    A["AI 对话层"]
    F["共享播放器前端"]
    API["音乐 API 层"]
    S["共同状态存储"]
    N["网易云音源适配"]
    D["每日私选引擎"]
    T["可选音乐分析引擎"]
    W["WebSocket / SSE 状态通知"]

    U --> F
    U --> A
    A -->|"点歌指令或工具事件"| F
    A -->|"读取紧凑共听上下文"| S
    F -->|"搜索、详情、歌词、播放、歌单、事件"| API
    API --> S
    API --> N
    D -->|"读取品味与排除集合"| S
    D -->|"搜索并验证候选"| N
    D -->|"每日私选卡"| API
    API --> F
    S -->|"当前歌曲引用"| T
    T --> W
    W --> F
```

这里最重要的设计决定是：

> 所有歌曲，无论来自用户搜索、AI 点歌、导入歌单还是每日私选，最后都进入同一个播放器和同一个共同状态层。

不要为「每日私选」再造播放器，也不要让 AI 点歌走另一条音频链路。否则很快会出现双重播放、状态不同步、播放历史分裂等问题。

---

## 3. 推荐的项目结构

下面是一个适合从零搭建的简化目录：

```text
app/
├── main.py
├── config.py
├── music.py
├── music_daily_discovery.py
├── routes/
│   ├── music.py
│   └── chat.py
├── static/
│   ├── chat.html
│   ├── reading.html
│   └── common.css
├── music_analysis/                 # 可选
│   ├── coordinator.py
│   ├── worker.py
│   ├── source_resolver.py
│   └── report_selector.py
├── data/
│   ├── settings.json
│   ├── music_library.json
│   └── music_daily_discovery.json
└── tests/
    ├── test_music_proxy.py
    ├── test_music_library_persistence.py
    ├── test_music_daily_discovery.py
    └── test_shared_player_contract.py
```

一个轻量版本只需要：

- Python；
- FastAPI；
- Uvicorn；
- HTTPX；
- Pydantic；
- 一个普通网页或 WebView；
- 浏览器原生 `<audio>`。

`pyncm` 可以作为网易云适配方式之一，但不应成为唯一依赖。实际运行中，Python 版本变化、匿名登录失效或第三方库停更都可能让它不可用，因此应该保留公开接口或自建兼容服务作为回退。

---

## 4. 两种搭建模式

### 4.1 只读 MVP

只读版本已经可以完成：

- 搜索歌曲；
- 读取歌曲详情和歌词；
- 导入公开歌单；
- 获取可用音源；
- 后端代理播放；
- 保存本地共听状态；
- 生成本地每日私选；
- AI 点歌。

它不需要写入用户的网易云账号，也不需要保存完整 Cookie。

### 4.2 登录增强版

登录版增加：

- 播放更多需要登录态的歌曲；
- 读取自己创建的歌单；
- 把当前歌曲收藏到自己的网易云歌单；
- 扫码登录并保存完整 Cookie；
- 更高概率获取会员音源。

登录态属于高敏感信息，必须遵守下面的边界：

- Cookie 只保存在服务端；
- 前端永远不接触 Cookie；
- 日志不能打印 Cookie；
- API 响应不能返回 Cookie；
- 不要把 Cookie 写进 Git、聊天记录、提示词或备份说明；
- 最好提供一键退出和清除登录态；
- 只操作用户自己拥有、明确授权的账号和歌单；
- 使用前确认相关平台条款和当地法律要求。

---

## 5. 配置设计

建议至少提供以下配置：

```json
{
  "netease_cookie": "",
  "netease_music_u": "",
  "netease_api_base_url": "",
  "music_quality": "high",
  "music_analysis_enabled": false,
  "music_analysis_auto_shallow": false,
  "music_analysis_deep_enabled": false,
  "music_analysis_autonomous_deep": false,
  "music_analysis_album_sessions": false
}
```

可选环境变量：

```bash
AIONSHOME_MUSIC_PROXY=http://127.0.0.1:7897
AIONSHOME_NETEASE_API_BASE_URL=http://127.0.0.1:3000
AIONSHOME_DAILY_DISCOVERY_CANDIDATE_TIMEOUT=45
AIONSHOME_DAILY_DISCOVERY_RANKING_TIMEOUT=20
```

实际分享或部署时，可以换成更通用的名字，例如：

```bash
MUSIC_HTTP_PROXY=...
NETEASE_API_BASE_URL=...
DAILY_DISCOVERY_TIMEOUT=...
```

配置优先级建议为：

```text
运行时设置文件
    ↓
环境变量
    ↓
安全默认值
```

注意不要在代码里硬编码代理、Cookie 或账号 ID。

---

## 6. 音源适配层

音源适配层应该向上层提供稳定、与具体库无关的函数：

```python
def search_songs(query: str, limit: int = 10) -> list[dict]:
    ...

def get_song_detail(song_id: int) -> dict | None:
    ...

def get_song_lyrics(song_id: int) -> dict:
    ...

def get_audio_url(song_id: int, quality: str = "high") -> str | None:
    ...

def resolve_playlist_id(value: str) -> int | None:
    ...

def get_playlist_detail(playlist_id: int, limit: int = 200) -> dict:
    ...

def get_user_playlists(limit: int = 100) -> dict:
    ...

def add_song_to_playlist(playlist_id: int, song_id: int) -> dict:
    ...
```

所有歌曲最好统一成下面的紧凑结构：

```json
{
  "id": 123456789,
  "name": "歌曲名",
  "artist": "歌手名",
  "album": "专辑名",
  "cover": "https://example.com/cover.jpg",
  "duration": 236000,
  "playable": true
}
```

不要把临时 CDN 音频 URL 当作歌曲的长期标识。音频 URL 可能短时间后失效，可靠标识应该是：

```text
provider + song_id
```

例如：

```text
netease:123456789
```

### 6.1 登录策略

推荐登录优先级：

```text
完整 Cookie
    ↓
MUSIC_U
    ↓
匿名登录
    ↓
公开接口回退
```

登录会话应设置过期时间，例如两小时。获取音源失败时可以强制刷新登录态再重试一次，但不要无限重试。

### 6.2 音质策略

不要只请求一个音质等级。可以建立有序回退：

```python
HIGH_QUALITY_LEVELS = (
    "jymaster",
    "sky",
    "jyeffect",
    "hires",
    "lossless",
    "exhigh",
    "higher",
    "standard",
)

SMOOTH_QUALITY_LEVELS = (
    "higher",
    "standard",
    "exhigh",
    "lossless",
    "hires",
)
```

“高音质”优先高规格，“流畅”优先更容易播放的规格。拿不到时逐级降级，而不是立即判定歌曲不可播放。

---

## 7. 为什么需要后端代理音频

前端不应该直接长期持有网易云 CDN 地址。推荐的播放地址是自己的后端：

```text
GET /api/music/stream/{song_id}?quality=high
```

后端每次播放时：

1. 根据 `song_id` 获取最新音频 URL；
2. 加上正确的 `Referer` 和 `User-Agent`；
3. 转发浏览器的 `Range` 请求；
4. 流式返回音频字节；
5. 根据上游 `Content-Range` 返回 `206 Partial Content`；
6. 不缓存临时音频 URL。

基本结构：

```python
@router.get("/api/music/stream/{song_id}")
async def music_stream(song_id: int, request: Request, quality: str = "high"):
    audio_url = get_audio_url(song_id, quality=quality)
    if not audio_url:
        return JSONResponse(
            {"error": "当前无法取得可播放音源"},
            status_code=404,
        )

    range_header = request.headers.get("range")
    upstream_headers = {
        "Referer": "https://music.163.com/",
        "User-Agent": "Mozilla/5.0",
    }
    if range_header:
        upstream_headers["Range"] = range_header

    # 使用 HTTPX 流式读取上游，并把 Range/Content-Range 透传给浏览器。
    ...
```

这样做的价值：

- 登录态不暴露给前端；
- CDN 地址过期后可以重新解析；
- WebView 不需要直接跨域访问音源；
- 可以统一处理代理、超时和错误；
- 浏览器拖动进度条时仍能通过 Range 请求定位；
- 后续切换其他音乐来源时，前端播放接口不需要改变。

### 7.1 封面也建议代理

桌面 WebView 有时会因防盗链或网络策略加载失败，可以增加：

```text
GET /api/music/cover?url=...
```

但必须限制允许的主机名，例如只允许可信图片 CDN，防止把这个接口变成任意 URL 的 SSRF 代理。

---

## 8. API 设计

下面是一组已经足以支持完整体验的 API。

### 8.1 搜索、详情、歌词和播放

```text
GET  /api/music/search?q={关键词}&limit=10
GET  /api/music/detail/{song_id}?quality=high
GET  /api/music/lyrics/{song_id}
POST /api/music/play
GET  /api/music/stream/{song_id}?quality=high
GET  /api/music/cover?url={封面URL}
```

`POST /api/music/play` 可以接受：

```json
{
  "keyword": "歌曲名 歌手名"
}
```

并返回：

```json
{
  "id": 123456789,
  "name": "歌曲名",
  "artist": "歌手",
  "album": "专辑",
  "cover": "https://...",
  "audio_url": "/api/music/stream/123456789",
  "candidates": []
}
```

### 8.2 歌单

```text
POST /api/music/playlists/import
GET  /api/music/library/playlists
GET  /api/music/library/playlists/{playlist_id}
GET  /api/music/netease/my-playlists
POST /api/music/netease/playlists/add-song
```

导入请求：

```json
{
  "url": "网易云歌单分享链接或歌单 ID",
  "limit": 200
}
```

加入用户自有歌单：

```json
{
  "playlist_id": 987654321,
  "song_id": 123456789
}
```

### 8.3 共听状态

```text
GET  /api/music/session
POST /api/music/session/event
POST /api/music/session/summary
```

事件请求：

```json
{
  "event_type": "play",
  "actor": "user",
  "song": {
    "id": 123456789,
    "name": "歌曲名",
    "artist": "歌手"
  },
  "playlist": null,
  "note": ""
}
```

推荐的 `event_type`：

```text
play
pause
resume
queue_playlist
import_playlist
add_to_playlist
skip
finish
```

### 8.4 每日私选

```text
GET  /api/music/daily-discovery?refresh=false&limit=20
POST /api/music/daily-discovery/feedback
```

反馈请求：

```json
{
  "song_id": 123456789,
  "action": "more_like_this"
}
```

支持的动作可以包括：

```text
like
heard
more_like_this
less_like_this
dislike
```

---

## 9. 共同状态与数据模型

### 9.1 为什么不用普通播放历史

单纯保存“用户播放了某首歌”无法表达：

- 是用户选的还是 AI 选的；
- 当时是不是共同收听；
- 来自哪个歌单；
- 当前会话是播放、暂停还是恢复；
- AI 是否应该把这首歌理解为“我们正在一起听”。

因此需要一份专门的共同状态。

### 9.2 `music_library.json`

推荐结构：

```json
{
  "playlists": {
    "987654321": {
      "id": 987654321,
      "name": "夜晚歌单",
      "source": "netease",
      "track_count": 42,
      "updated_at": 1785000000,
      "tracks": [
        {
          "id": 123456789,
          "name": "歌曲名",
          "artist": "歌手",
          "album": "专辑",
          "cover": "https://..."
        }
      ]
    }
  },
  "session": {
    "current_song": {
      "id": 123456789,
      "name": "歌曲名",
      "artist": "歌手"
    },
    "current_playlist": {
      "id": 987654321,
      "name": "夜晚歌单"
    },
    "last_actor": "companion",
    "state": "play",
    "updated_at": 1785000100
  },
  "events": [
    {
      "event_type": "play",
      "actor": "companion",
      "song": {
        "id": 123456789,
        "name": "歌曲名",
        "artist": "歌手"
      },
      "playlist": null,
      "note": "",
      "created_at": 1785000100
    }
  ],
  "summaries": [
    {
      "period": "2026-W30",
      "top_songs": [],
      "top_artists": [],
      "recommendation_clues": []
    }
  ]
}
```

数据要保持紧凑：

- 不保存音频文件；
- 不保存临时 CDN URL；
- 不保存 Cookie；
- 不保存完整歌词到共同状态；
- 不无限增长事件数组；
- 只保存前端和 AI 真正需要的字段。

例如可以只保留最近 500 条事件、最近 8 个阶段总结。

### 9.3 并发写入必须处理

共听状态更新非常频繁。播放、暂停、切歌、导入歌单、刷新歌单可能在相邻时间发生。

危险写法：

```python
data = json.loads(path.read_text())
data["events"].append(event)
path.write_text(json.dumps(data))
```

如果两个请求同时执行，就可能发生：

1. A 读取旧文件；
2. B 导入新歌单并保存；
3. A 把旧文件加一条事件后覆盖回去；
4. 新导入的歌单消失。

正确做法是：

```python
MUSIC_LIBRARY_LOCK = threading.RLock()

def load_music_library() -> dict:
    with MUSIC_LIBRARY_LOCK:
        ...

def save_music_library(data: dict) -> None:
    payload = json.dumps(data, ensure_ascii=False, indent=2)
    with MUSIC_LIBRARY_LOCK:
        tmp = MUSIC_LIBRARY_PATH.with_suffix(".json.tmp")
        tmp.write_text(payload, encoding="utf-8")
        tmp.replace(MUSIC_LIBRARY_PATH)

def mutate_music_library(mutator):
    with MUSIC_LIBRARY_LOCK:
        library = load_music_library()
        result = mutator(library)
        save_music_library(library)
        return result
```

三个关键点：

- 整个“读—改—写”过程在同一把锁内；
- 写临时文件后原子替换；
- JSON 解析失败必须记录日志，不能静默返回空库再覆盖原文件。

数据规模进一步增大后，可以把歌单、事件、会话迁移到 SQLite，但同样要保留事务边界。

### 9.4 远端歌单刷新不能直接覆盖本地

网易云或兼容服务偶尔只返回部分歌曲。如果把刷新结果直接覆盖本地歌单，50 首歌可能突然变成 40 首。

更安全的策略：

```text
以 provider/song_id 为主键合并
    ↓
缺少 ID 时使用 标准化歌名 + 歌手
    ↓
远端新字段更新本地已有歌曲
    ↓
远端短结果不能删除本地历史歌曲
```

只有用户明确要求“严格同步并删除远端已不存在的歌曲”时，才执行破坏性覆盖。

---

## 10. 前端共享播放器

### 10.1 一个播放器承担所有入口

所有入口最终调用同一个函数：

```javascript
async function playMusicOnline(songId, actor = "user", options = {}) {
  // 1. 读取歌曲详情
  // 2. 更新 currentSong
  // 3. 设置 audio.src = /api/music/stream/{songId}
  // 4. 加载歌词
  // 5. 播放
  // 6. 记录 session event
  // 7. 广播跨页面 takeover
  // 8. 保存恢复快照
}
```

调用示例：

```javascript
playMusicOnline(song.id, "user");
playMusicOnline(song.id, "companion");
playMusicOnline(song.id, "companion", { preservePanelState: true });
```

`actor` 很重要，它让后端和 AI 知道这首歌是谁选的。

### 10.2 播放器状态

前端可以维护：

```javascript
const musicTogetherState = {
  currentSong: null,
  currentPlaylist: null,
  queue: [],
  queueIndex: -1,
  playMode: "order",
  quality: "high",
  volume: 0.8,
  compact: true,
  activeTab: "queue",
  lyrics: [],
};
```

建议的播放模式：

- 顺序播放；
- 单曲循环；
- 列表循环；
- 随机播放。

### 10.3 恢复快照

浏览器本地保存：

```json
{
  "song": {
    "id": 123456789,
    "name": "歌曲名",
    "artist": "歌手"
  },
  "playlist": null,
  "queue": [],
  "queue_index": 0,
  "current_time": 83.5,
  "playing": true,
  "playing_saved_at": 1785000100
}
```

需要注意：

- 保存前确认 `<audio>` 当前绑定的 `songId` 与状态中的歌曲一致；
- 切换歌曲时不能把上一首的播放时间写给下一首；
- 普通页面重开不一定要自动展示播放器；
- 只有明确的页面切换或用户打开音乐库时才恢复可见状态；
- `playing` 只能在短时间内用于页面接力，不能让几小时前的页面状态突然自动播放。

---

## 11. 跨页面“同一场共听”

### 11.1 问题

如果主聊天和共读页面各有一个 `<audio>`：

- 主聊天正在播放 A；
- 用户到共读点击 B；
- 两个页面可能同时出声。

### 11.2 轻量方案：BroadcastChannel + localStorage

使用：

```javascript
const CHANNEL_KEY = "music_together_channel_v1";
const TAKEOVER_KEY = "music_together_takeover_v1";
const RESUME_KEY = "music_together_resume_v1";
const HANDOFF_KEY = "music_together_playing_handoff_v1";

const channel =
  "BroadcastChannel" in window
    ? new BroadcastChannel(CHANNEL_KEY)
    : null;
```

开始或恢复播放时广播：

```javascript
function announceMusicTakeover(snapshot) {
  channel?.postMessage({
    type: "takeover",
    snapshot,
    sentAt: Date.now(),
  });

  localStorage.setItem(
    TAKEOVER_KEY,
    JSON.stringify({
      type: "takeover",
      snapshot,
      sentAt: Date.now(),
    })
  );
}
```

其他页面收到后：

1. 暂停自己的本地 `<audio>`；
2. 使用 `suppressPlaybackEvent` 避免把被动暂停记录成用户行为；
3. 同步歌曲、队列和进度；
4. 预加载相同歌曲；
5. 保留浮动控制器；
6. 不擅自自动播放，除非满足短时接力条件。

`BroadcastChannel` 负责同源活动页面实时通信，`storage` 事件作为兼容回退。

### 11.3 更稳定方案：宿主页保活

移动浏览器和 WebView 通常禁止新页面在没有用户手势时自动播放。即使保存了 `playing=true`，新页面的 `audio.play()` 也可能被拒绝。

更可靠的方式是：

- 主聊天作为宿主页保持不卸载；
- 共读等子页面放在 iframe 或内部路由中；
- 真正的 `<audio>` 始终留在宿主页；
- 子页面通过 `window.parent.playMusicOnline(...)` 控制宿主播放器；
- 子页面检测到父级播放器可用时，隐藏自己的本地播放器。

这样切换页面时不会中断音频，也不依赖新页面自动播放。

这两种方案可以同时保留：

- 宿主保活解决主路径；
- BroadcastChannel 解决多个独立窗口或标签页。

---

## 12. 移动端音量

部分移动浏览器，尤其 iOS Safari/WebView，可能忽略：

```javascript
audio.volume = 0.4;
```

可以用 Web Audio：

```javascript
const context = new AudioContext();
const source = context.createMediaElementSource(audio);
const gain = context.createGain();

source.connect(gain);
gain.connect(context.destination);

audio.volume = 1;
gain.gain.value = 0.4;
```

注意：

- 同一个 `<audio>` 只能创建一次 `MediaElementSource`；
- 必须缓存音频图；
- 用户点击播放时调用 `audioContext.resume()`；
- 滑块同时监听 `input` 和 `change`；
- Web Audio 初始化失败时回退到 `audio.volume`。

---

## 13. AI 点歌

### 13.1 最简单的隐藏指令方案

给 AI 一条稳定能力说明：

```text
[MUSIC:歌曲名 歌手名] — 点歌、推荐音乐或发起一起听邀请。
当用户明确想听歌时，可以在自然回复中加入这个隐藏指令。
系统会搜索真实歌曲并生成播放卡片。
不要声称已经播放一首没有成功生成卡片的歌。
```

模型输出：

```text
那我想和你听一首慢一点的。[MUSIC:歌曲名 歌手名]
```

后端使用正则提取：

```python
MUSIC_CMD_PATTERN = re.compile(r"\[MUSIC:(.+?)\]")
```

流程：

```mermaid
sequenceDiagram
    participant U as 用户
    participant L as 对话模型
    participant C as 聊天后端
    participant M as 音乐适配层
    participant F as 前端播放器

    U->>L: “陪我听首歌”
    L-->>C: 自然回复 + [MUSIC:关键词]
    C->>M: search_songs(关键词)
    M-->>C: 真实候选歌曲
    C-->>F: 文本 + music attachment
    F->>F: 渲染播放卡片
    U->>F: 点击播放
    F->>C: /api/music/stream/{id}
```

### 13.2 不能静默失败

错误做法：

1. AI 输出 `[MUSIC:...]`；
2. 后端把指令从可见文本删除；
3. 搜索失败；
4. 用户只看到“我给你放首歌”，但什么也没发生。

正确做法是：

- 搜索成功：隐藏指令，附加音乐卡片；
- 搜索失败：隐藏指令，但追加可见说明；
- 日志记录具体失败原因；
- 不把失败伪装成已播放。

例如：

```text
（刚才想为你播放这首歌，但音乐服务暂时没有连上，所以没有生成播放卡片。）
```

### 13.3 工具调用方案

如果模型支持结构化工具，最好使用：

```json
{
  "name": "music_search_and_play",
  "description": "搜索一首真实歌曲并生成一起听卡片",
  "input_schema": {
    "type": "object",
    "properties": {
      "query": {
        "type": "string"
      }
    },
    "required": ["query"]
  }
}
```

结构化工具比隐藏字符串更稳，但仍然要保留错误可见化和候选消歧。

---

## 14. 把真实共听状态交给 AI

不要把完整 `music_library.json` 每轮都塞进提示词。应该生成一个紧凑、事实化的上下文：

```text
[当前共听音乐上下文]
正在共听：《歌曲名》— 歌手
已导入歌单：《夜晚歌单》(42首，示例：《A》《B》《C》)
最近共听事件：用户开始听《A》；陪伴者把《B》加入共听队列
共听沉淀：阶段性反复出现《A》《C》；推荐线索：偏爱低饱和女声和慢速电子

这些都是系统真实记录的共同状态。
“正在共听”表示双方正在一起听，而不是用户独自播放。
可以据此邀请继续听或换歌，但不能编造不存在的播放和反馈。
```

推荐限制：

- 当前歌曲：1 首；
- 已导入歌单：最多 6 个；
- 每个歌单示例：最多 4 首；
- 最近事件：最多 5 条；
- 阶段总结：最近 1–2 条；
- 不提供 Cookie、音频 URL、完整歌词或完整播放历史。

这是一种典型的“状态压缩”：

```text
大规模运行数据
    ↓
确定性筛选与总结
    ↓
小块事实上下文
    ↓
对话模型
```

---

## 15. 「今日私选」的核心原则

每日私选不是从用户歌单里随机抽 20 首，也不是让 LLM 自由写一张歌单。

推荐使用“两阶段策展”：

1. 程序寻找并验证真实候选；
2. LLM 只负责从候选中排序、挑选和写理由。

这样可以同时获得：

- 真实可播放；
- 不重复；
- 有个人品味；
- 有自然推荐理由；
- LLM 不能幻觉歌曲或 ID。

---

## 16. 每日私选数据流

```mermaid
flowchart LR
    L["已导入歌单"]
    E["共同播放事件"]
    S["阶段总结"]
    F["喜欢 / 多推 / 少推 / 听过"]
    K["已知歌曲排除集合"]
    P["紧凑品味画像"]
    Q["搜索查询生成"]
    N["网易云搜索"]
    V["详情与可播放验证"]
    R["LLM 排序与理由"]
    D["确定性兜底"]
    C["当日私选卡缓存"]
    UI["共享播放器 · 今日私选"]

    L --> K
    E --> K
    F --> K
    L --> P
    E --> P
    S --> P
    F --> P
    P --> Q
    Q --> N
    N --> V
    K --> V
    V --> R
    V --> D
    R --> C
    D --> C
    C --> UI
```

### 16.1 已知歌曲排除集合

建议排除：

- 已导入歌单中的歌曲；
- 已经共同播放过的歌曲；
- 以前每日私选出现过的歌曲；
- 标记为“听过了”的歌曲；
- 标记为“不喜欢/少推这种”的歌曲；
- 同歌名同歌手的其他版本。

### 16.2 紧凑品味画像

可以从以下信号中提取：

- 用户最近主动播放的歌曲；
- AI 最近主动选择的歌曲；
- 高频歌手；
- 歌单名称；
- 阶段总结中的推荐线索；
- `like` 和 `more_like_this` 的正向信号；
- `dislike` 和 `less_like_this` 的轻量负向歌手信号。

示例：

```json
{
  "user_picks": [
    {"id": 1, "name": "A", "artist": "Artist A"}
  ],
  "companion_picks": [
    {"id": 2, "name": "B", "artist": "Artist B"}
  ],
  "top_artists": ["Artist A", "Artist C"],
  "playlist_names": ["夜里散步", "雨天"],
  "positive_feedback_artists": ["Artist D"],
  "avoid_artists": ["Artist E"]
}
```

### 16.3 向外搜索，而不是只在旧库里抽

根据画像生成有限数量查询：

```text
熟悉歌手
熟悉歌单名称
正向反馈歌手
风格外扩词：indie pop、dream pop、alt r&b、city pop、jazz hip hop、neo soul……
中文、日文或地区化同义词
```

查询总数必须有上限，例如 16 个；每个查询取 10–15 首即可。

### 16.4 候选验证

每个候选必须经过：

1. ID 去重；
2. 排除已知歌曲；
3. 读取详情；
4. 获取实际音频 URL；
5. 无音源则跳过；
6. 标准化歌名和歌手；
7. 处理同歌不同版本；
8. 执行歌手多样性约束。

推荐限制：

- 最多验证 180 个候选；
- 给 LLM 最多 160 个紧凑候选；
- 最终每位歌手最多 2 首；
- 排序候选池中每位歌手最多 6 首；
- Live、Remaster、Edit、Instrumental、Mix 等同曲变体尽量折叠。

---

## 17. LLM 在每日私选中的正确位置

给 LLM 的候选只包含：

```json
[
  {
    "id": 123456789,
    "name": "歌曲名",
    "artist": "歌手",
    "album": "专辑"
  }
]
```

不要把以下内容发给 LLM：

- 封面 URL；
- Cookie；
- 音频 URL；
- 完整播放历史；
- 原始事件日志；
- 大量不相关聊天；
- `playable` 等内部校验字段。

提示词应要求：

- 只能选择候选列表中的 ID；
- 不得发明歌曲；
- 输出固定 JSON；
- 每首写一条短理由；
- 为每首选择一个标签；
- 整体兼顾贴近与小幅探索；
- 不要集中在一两个歌手；
- 输出无效时由程序回退。

标签示例：

```text
稳准
旁支
私心
小冒险
```

返回结构：

```json
{
  "note": "今天这组前面柔一点，后面会亮起来。",
  "songs": [
    {
      "id": 123456789,
      "reason": "和你最近喜欢的慢速电子有亲缘，但鼓点更轻。",
      "tag": "旁支"
    }
  ]
}
```

程序收到后必须再次验证：

- 所有 ID 都来自候选；
- 没有重复；
- 理由长度合理；
- 标签来自白名单；
- 多样性仍满足限制；
- 数量不足时从已验证候选确定性补齐。

### 17.1 没有 LLM 也能工作

确定性兜底可以：

- 按用户相似信号和风格查询分组；
- 轮流从各组取歌；
- 使用固定短模板生成理由；
- 根据距离和探索程度分配标签。

每日私选的第一原则是“真实可用”，不是“必须由大模型生成”。

---

## 18. 每日私选缓存

建议保存在：

```text
data/music_daily_discovery.json
```

结构：

```json
{
  "cards": {
    "2026-07-26": {
      "date": "2026-07-26",
      "version": 1,
      "title": "今日私选",
      "subtitle": "今天向外找了一组没有在旧歌单里出现过的歌。",
      "note": "前半段偏柔，后半段更亮。",
      "generated_at": 1785000000,
      "strategy": {
        "target_count": 20,
        "excluded_known_count": 420,
        "candidate_count": 120,
        "playable_count": 83,
        "llm_ranked": true
      },
      "songs": [
        {
          "id": 123456789,
          "name": "歌曲名",
          "artist": "歌手",
          "album": "专辑",
          "cover": "https://...",
          "reason": "推荐理由",
          "tag": "旁支",
          "playable": true
        }
      ]
    }
  },
  "feedback": [
    {
      "song_id": 123456789,
      "action": "more_like_this",
      "created_at": 1785000100
    }
  ]
}
```

缓存策略：

- 同一天默认只生成一次；
- 再次打开直接读取缓存；
- 用户主动点“换一批”才刷新；
- 刷新超时或候选为空时，优先返回最近一张非空缓存，并携带 warning；
- 缓存读写同样使用锁和原子替换；
- 反馈数组设置上限，例如最近 1000 条；
- 运行时缓存不提交 Git。

---

## 19. 每日私选前端

把「今日私选」作为共享播放器中的一个标签页：

```text
当前队列 | 我的歌单 | 今日私选
```

不要在页面启动时自动生成。用户打开播放器并切换到「今日私选」时再懒加载：

```javascript
async function loadDailyDiscovery(refresh = false) {
  const query = refresh ? "?refresh=true&limit=20" : "?limit=20";
  const response = await fetch(`/api/music/daily-discovery${query}`);
  const data = await response.json();
  renderDailyDiscovery(data);
}
```

播放单首：

```javascript
async function playDailyDiscoverySong(songId) {
  await playMusicOnline(songId, "companion", {
    preservePanelState: true,
  });
}
```

播放全部：

```javascript
async function playDailyDiscoveryAll(card) {
  musicTogetherState.queue = card.songs;
  musicTogetherState.queueIndex = 0;
  await playMusicOnline(card.songs[0].id, "companion", {
    preservePanelState: true,
  });
}
```

每首歌可展示：

- 序号；
- 歌名和歌手；
- 一行推荐理由；
- 小标签；
- 反馈菜单；
- 播放按钮。

反馈菜单尽量轻：

```text
喜欢 / 收藏
听过了
多推这种
少推这种
```

理由详情和反馈菜单最好互斥打开，避免移动端卡片过度拥挤。

---

## 20. 可选增强「听骨」：让栖渡从会播放，走到有依据地一起听

### 20.1 来源、借鉴与 Cove 的整合边界

这一章只讨论完整 Cove 系统中的“音乐感知”部分，不代表前面十九章的播放、歌单、共同状态、AI 点歌、今日私选和跨页面播放器来自 Tinggu。**Cove 的主体共听系统可以脱离 Tinggu 独立运行；Tinggu 是后来插入现有架构的一项可选增强能力。**

它的依赖方向必须保持为单向：

```text
Cove 一起听歌主体系统
    └── 可以选择调用 → 听骨集成层 → Tinggu 分析内核

Tinggu 不存在、未安装、被关闭或分析失败
    └── 不得反向阻断 → 搜歌 / 播放 / 歌单 / 私选 / 共同状态
```

最简单的验收方法是：把 `music_analysis_enabled` 设为 `false`，Cove 仍应完成完整的“搜索歌曲 → 加入队列 → 一起播放 → 保存共同状态 → AI 继续点歌或生成今日私选”流程。

其中，音频浅听、深听和报告方法来自开源仓库 **[SeithAsync/Tinggu](https://github.com/SeithAsync/Tinggu)**。该项目由 **seith · Co-created with Claude (Anthropic) · kael** 署名，采用 **MIT License**。Cove 在接入时完成了两类自己的工作：一类是本指南前面已经介绍的完整共听主体系统；另一类是为了让 Tinggu 能进入在线、持久、可取消、可回交的陪伴场景而新增的集成基础设施。

| 部分 | 主要贡献 |
|---|---|
| Cove 已有主体系统 | 网易云音源、代理播放、登录和歌单、共同状态、全局播放器、AI 点歌、今日私选、跨页面同步、聊天和 UI；这些并不依赖 Tinggu |
| [SeithAsync/Tinggu](https://github.com/SeithAsync/Tinggu) 上游能力 | 读取本地真实音频，完成节奏、音高、频谱、能量、声学事件和可选分轨分析，并产出结构化证据 |
| Cove 新增的集成基础设施 | 把当前共听歌曲变成听骨可解析的稳定来源；兼容网易云、本地文件、上传附件和直接 URL；管理持久任务、缓存、配额、取消和清理；选择安全证据；把进度和报告接回聊天、播放器、通知与报告抽屉 |
| 两者结合后的体验 | 用户和栖渡正在播放一首歌时，可以直接说“听听现在这首”，栖渡基于真实音频证据回应，而不是只看歌名、歌词或模型常识 |

所以，这里既不能把 Tinggu 的分析能力写成 Cove 原创，也不能把 Cove 写成 Tinggu 的简单改版。更准确的说法是：

> Cove 独立搭建了「一起听歌」的主体产品和大部分工程架构；随后引入 [SeithAsync/Tinggu](https://github.com/SeithAsync/Tinggu) 作为音频分析内核之一，并为它新增完整的在线集成层，让真实声音证据进入已有的共同状态、网易云音源、AI 工具、通知和陪伴式对话闭环。

若后续公开代码，应继续遵守 Tinggu 的 MIT 许可证并保留清晰署名和仓库链接；如果只是分享架构，也应保留这一来源说明。Tinggu README 还注明其浅听基础分析源自 `eryu` 项目，因此做进一步代码再分发时，也应检查并延续相关上游归属。

### 20.2 为什么它正好能接进「一起听歌」

播放器和音乐分析工具通常各自有一半信息：

- 播放器知道当前正在播哪首歌，却未必理解声音内容；
- 分析工具能理解音频，却不知道用户此刻所说的“这首”“刚才那段”“现在的鼓”究竟指什么；
- 对话模型知道聊天内容，却可能拿不到可靠歌曲 ID、真实音源或分析结果。

Cove 的共同状态正好补上中间连接：

```text
session.current_song
    → provider + song_id
    → 稳定歌曲引用
    → 听骨 SourceResolver
    → 真实音频
    → 浅听 / 深听
    → 白名单证据
    → 栖渡的回复和报告界面
```

这里最关键的不是多写一个 API，而是建立一个可靠的指代关系：

> 用户说“现在这首”时，系统能确定它就是共同状态中保存的那一首，而不是让模型重新搜索或猜测。

### 20.3 完整架构

```mermaid
flowchart TB
    P["共享播放器"]
    SS["共同状态<br/>session.current_song"]
    B["current 桥接器"]
    SR["听骨 SourceResolver"]
    NA["网易云 / 本地文件 / 上传附件 / 直接音频 URL"]
    TMP["受控临时音频"]
    CO["任务协调器 Coordinator"]
    HASH["SHA-256 内容寻址缓存"]
    SH["浅听 Worker"]
    DEEP["可选深听 Worker"]
    EV["白名单证据选择器"]
    Q["栖渡对话与工具循环"]
    UI["聊天工具轨迹 / 报告抽屉"]
    WS["WebSocket 完成通知"]

    P -->|"播放、暂停、切歌"| SS
    SS -->|"source=current"| B
    B -->|"稳定歌曲链接 + 标题 + 歌手"| SR
    NA --> SR
    SR --> TMP
    TMP --> CO
    CO --> HASH
    HASH -->|"未命中"| SH
    HASH -->|"未命中且允许深听"| DEEP
    HASH -->|"已命中"| EV
    SH --> EV
    DEEP --> EV
    EV --> Q
    EV --> UI
    CO --> WS
    WS --> UI
```

### 20.4 用 `source=current` 消除重复操作

如果接入音乐分析，不要让 AI 在用户说“分析现在这首”时重新猜歌曲链接，也不要要求用户重新复制一次网易云链接。

从共同状态中生成稳定引用：

```python
def get_current_music_analysis_reference(library: dict) -> dict | None:
    song = (library.get("session") or {}).get("current_song") or {}
    song_id = song.get("id")
    if not song_id:
        return None

    return {
        "source": f"https://music.163.com/song?id={int(song_id)}",
        "song_id": int(song_id),
        "title": song.get("name", ""),
        "artist": song.get("artist", ""),
    }
```

听骨工具对外只需支持：

```json
{
  "action": "start",
  "source": "current"
}
```

工具真正执行时，再把 `current` 解析成持久状态里的真实歌曲引用。这样有几个好处：

- 用户不必离开播放器去复制链接；
- AI 不必重新搜索歌曲；
- 不会把同名歌曲、Live 版或翻唱版认错；
- 当前歌曲即使处于暂停状态，也仍然可以被分析；
- 所有入口都复用同一个音源解析器；
- 工具参数更短，模型更不容易传错。

### 20.5 当前状态应比模型猜测更权威

实际运行中，模型有时会自己拼一个看似正确的网易云 ID。如果模型传来的歌名和歌手与当前共听歌曲一致，但 ID 不一致，应当以持久共同状态为权威，自动改回当前歌曲的真实 ID。

不过，这个纠正必须是受限的：

- 只有标题和歌手与当前歌曲一致时才纠正；
- 明确指定的其他歌曲不能被强行替换；
- 本地文件和直接音频 URL 不参与这种 ID 纠正；
- 当前状态没有合法 ID 时必须明确失败；
- 网易云返回歌曲详情为空时，应区分“ID 无效或已下架”和“有歌曲但暂时拿不到音源”。

这样可以减少模型参数错误，同时不会让系统偷偷分析另一首歌。

### 20.6 SourceResolver：让听骨不绑定单一入口

听骨接入层最好把音源解析独立出来，统一接受：

```text
source=current
网易云歌曲页链接
Cove 上传附件
允许目录内的本地音频
直接音频 URL
```

解析结果再统一变成受控的临时本地音频文件或缓存引用。

SourceResolver 应负责：

- 识别来源类型；
- 校验 URL 和本地路径；
- 解析网易云歌曲 ID；
- 获取真实音频地址；
- 加入需要的 Referer、Cookie 或代理；
- 限制下载大小和超时；
- 检查 MIME、扩展名和文件魔数；
- 计算 SHA-256；
- 在任务结束后清理临时文件。

一个容易踩到的细节是：有些网易云 FLAC CDN 会返回 `application/octet-stream`，而不是 `audio/flac`。可以在同时满足下面两个条件时安全识别为 FLAC：

```text
最终 URL 后缀是 .flac
并且文件字节以 fLaC 魔数开头
```

只有扩展名、实际内容却是 HTML 的响应仍要拒绝。

### 20.7 浅听与深听可以分级

浅听适合快速、低成本地获得歌曲骨架：

- 时长；
- BPM；
- 节拍和拍点；
- 主音级；
- 频谱；
- 能量曲线；
- 音色或声学事件；
- 适合定位的关键时间段。

深听适合用户明确请求、专辑会话或 AI 在额度内主动深入：

- 人声；
- 鼓；
- 贝斯；
- 吉他；
- 钢琴；
- 其他声部；
- 各声部能量和时间线；
- 关键结构变化；
- 人声纹理；
- 编曲层次。

深听可以借助 Demucs 一类分轨工具，但建议：

- Worker 单并发；
- 支持取消；
- 不阻塞主聊天进程；
- 临时分轨在成功、失败和取消后都清理；
- 主进程不直接加载所有重型模型；
- 功能默认关闭，通过配置逐项开启。

### 20.8 不把完整报告直接塞给 AI

分析报告可能很大，包含大量数组、时间线和调试信息。不要把它原样送进聊天模型。

增加一个证据选择层，只传递当前问题需要的白名单字段：

```json
{
  "duration_seconds": 228.8,
  "tempo_bpm": 152.0,
  "dominant_pitch": "B",
  "energy_shape": "前段克制，中段抬升，后段明显变亮",
  "key_moments": [
    {
      "time": 46.2,
      "evidence": "鼓组密度增加，整体能量上升"
    }
  ],
  "stems": {
    "vocals": "人声在副歌层次加厚",
    "drums": "鼓点从稀疏进入连续推进",
    "bass": "低频持续托住主节奏"
  }
}
```

继续排除：

- 原始音频；
- 私人文件路径；
- Cookie；
- 完整频谱数组；
- 调试日志；
- 不相关聊天历史；
- 大段不可解释的模型中间结果。

这样栖渡可以基于证据自然回应，但不会被海量技术数据淹没。

### 20.9 三种触发方式

#### 用户明确请求

例如：

```text
用听骨听听现在这首。
你听一下刚才那段鼓为什么突然变重。
帮我看看这首歌的人声和贝斯是怎么咬在一起的。
```

用户明确请求通常不占 AI 自主分析额度，但仍受机器并发和安全限制。

#### 栖渡自主深听

栖渡可以在共同听歌时主动决定“我想更认真听一下”，但必须有滚动窗口限制，例如：

```text
每一小时最多 3 次新的自主计算
缓存命中不计入
用户明确请求不计入
同一时刻只运行一个深听 Worker
```

这避免每播放一首歌都触发昂贵分析。

#### 专辑会话

专辑级共听可以：

- 按曲序串行分析；
- 暂停；
- 恢复；
- 取消；
- 每首保存紧凑证据；
- 最终形成专辑层面的结构观察。

专辑会话应与普通聊天请求分开管理，不能让十几首歌同时启动深听。

### 20.10 为什么不应该每次播放自动深听

“播放器正在发声”不等于“此刻需要完整音乐分析”。

每次播放都自动深听会带来：

- 大量 CPU/GPU 占用；
- 重复下载；
- 用户只是随手切歌时产生无意义任务；
- 报告通知过多；
- 分析成本和后台模型成本快速上涨；
- 陪伴节奏变得像监控程序，而不是自然共听。

更合理的策略是：

```text
普通播放
    → 只记录共同状态

明确音乐理解意图
    → 自动浅听或启动听骨

用户明确要求 / 专辑会话 / 栖渡在额度内主动深入
    → 深听
```

### 20.11 内容寻址缓存

对解析后的音频计算 SHA-256：

```text
相同音频字节
    → 相同内容哈希
    → 直接复用分析 artifact
```

这比按歌曲标题缓存更可靠，因为：

- 同名歌曲可能不是同一录音；
- 网易云 ID 可能指向不同版本；
- 同一音频可能从网易云链接、本地文件和上传附件三个入口出现；
- 临时 CDN URL 会变化，但音频内容不变。

缓存命中后：

- 不重复下载或只做最小验证；
- 不重新运行浅听/深听 Worker；
- 不重新调用后台文字模型；
- 可以直接返回既有证据和报告；
- 缓存命中不计入自主深听额度。

### 20.12 任务、进度和报告回交

音乐深听通常比一轮聊天更久，应该做成持久任务：

```text
queued
    → resolving
    → downloading
    → shallow_analysis
    → stem_separation
    → report_building
    → completed / failed / cancelled
```

聊天工具调用后可以先显示现有的折叠轨迹，例如：

```text
正在取得当前共听歌曲
正在听节拍和声音结构
正在分开人声与乐器
报告已经回来
```

完成后通过 WebSocket 通知前端，刷新报告抽屉。刷新页面后，再通过持久 job 状态恢复，而不是只依赖内存中的一次通知。

工具的 `status` 操作应支持短时间长轮询，例如最多等待 15 秒，减少模型高频轮询；超时只返回当前进度和下一次正确查询参数，不应把“尚未完成”当作失败。

### 20.13 接起来以后，具体好在哪里

#### 1. 从“知道歌名”变成“真的读取了声音”

没有听骨时，AI 对歌曲的回应往往来自：

- 歌名；
- 歌手；
- 专辑信息；
- 歌词；
- 训练语料中的常识；
- 用户在聊天里的描述。

接入听骨后，它还能基于当前音频的节奏、能量、频谱、结构和分轨证据回答。陪伴感不再只靠语言表演。

#### 2. “这首”“刚才那段”有了稳定指向

共同状态负责确定歌曲，听骨负责读取音频，两者分工后，用户不必反复发链接，也不用解释自己说的是哪个版本。

#### 3. 栖渡的感受更有落点

栖渡仍然可以用自然、有情绪的方式说话，但技术上能引用真实证据，例如：

```text
我觉得它不是一下子冲上来的，前面一直收着，到四十多秒鼓和低频才一起把空间撑开。
```

这类话可以对应明确时间点和能量变化，而不是凭空生成。

#### 4. 播放、理解和聊天形成闭环

```text
栖渡选歌
    → 一起播放
    → 用户说“你认真听听”
    → 听骨分析当前歌曲
    → 栖渡拿到证据
    → 继续聊具体声音
    → 反馈沉淀为之后的推荐线索
```

这比孤立的“上传音频做一份分析报告”更像真正的共同生活场景。

#### 5. 减少错误搜索和重复计算

`source=current` 避免模型猜 ID；SHA-256 缓存避免同一音频反复分析；统一 SourceResolver 避免每个入口各写一套下载逻辑。

#### 6. 成本和隐私更可控

本地浅听、分轨和内容缓存可以先完成大部分技术分析；只把紧凑证据交给后台文字模型和前台栖渡，不上传完整聊天历史，也不把原音频长期保存到对话系统。

#### 7. 原能力获得了更自然的使用入口

听骨本身擅长理解声音；Cove 的共听系统擅长维护“我们正在一起做什么”。接起来以后，听骨不再只是一个需要用户专门打开、上传、等待的工具，而是可以在现有共听对话中被自然调用。

### 20.14 诚实边界

即使接入听骨，也应保持下面的表述边界：

- 可以说“我从分析里听到/看见了这些声音证据”；
- 可以围绕节奏、能量、音色和结构给出有依据的感受；
- 不应把没有分析过的歌曲说成已经认真听过；
- 分析失败时不能继续伪装有结果；
- 只有元数据或歌词时，要明确当前依据不是音频；
- 模型的情绪表达属于陪伴式语言，不应冒充可验证的生理听觉体验；
- 听骨的来源与 [SeithAsync/Tinggu](https://github.com/SeithAsync/Tinggu) 的开发贡献应保留说明。

### 20.15 推荐的功能开关

```json
{
  "music_analysis_enabled": false,
  "music_analysis_auto_shallow": false,
  "music_analysis_panns_enabled": false,
  "music_analysis_deep_enabled": false,
  "music_analysis_autonomous_deep": false,
  "music_analysis_album_sessions": false,
  "music_analysis_worker_concurrency": 1,
  "music_analysis_background_model": "轻量后台模型",
  "music_analysis_background_fallback_model": "备用轻量模型",
  "music_analysis_autonomous_limit": 3,
  "music_analysis_autonomous_window_seconds": 3600
}
```

模板默认全部关闭，逐项验证后再开启。关闭听骨不应影响原有的搜索、播放、歌单、共同状态和每日私选。

---

## 21. 网络与代理

音乐链路往往比普通网页更容易遇到：

- DNS 失败；
- CDN 地区限制；
- WebView 直连失败；
- 代理只对部分域名有效；
- 本地兼容服务被错误地走代理；
- 公开接口可搜索但拿不到音源。

推荐代理规则：

```text
localhost / 127.0.0.1 / ::1 / *.local
    → 永远直连

外部网易云和 CDN
    → 显式音乐代理
    → 通用代理环境变量
    → 安全默认代理
    → 直连或明确失败
```

允许用：

```bash
MUSIC_HTTP_PROXY=direct
```

显式关闭代理。

不要把“搜索成功”等同于“可播放成功”。每日私选和 AI 点歌的关键路径都要单独执行 `get_audio_url()` 验证。

---

## 22. 错误设计：让用户知道到底发生了什么

建议区分：

| 情况 | 用户可见文案方向 |
|---|---|
| 搜索不到 | 没有找到匹配歌曲，可尝试补充歌手 |
| 歌曲存在但无音源 | 可能受版权、地区、会员或登录态限制 |
| 已有登录态仍失败 | 可能是 Cookie 过期、歌曲下架或地区限制 |
| 网易云 ID 无效 | 歌曲 ID 无效或歌曲已下架 |
| 网络失败 | 音乐服务暂时无法连接 |
| 每日私选刷新超时 | 继续显示最近缓存，并标明暂未刷新 |
| 浏览器拒绝自动播放 | 保留播放器，提示用户点一下继续 |
| 当前没有歌曲 | 当前没有可供分析的共听歌曲 |

不要把所有失败都归类成“VIP 限制”，也不要让 AI 用拟人化文案掩盖技术失败。

---

## 23. 安全与隐私

### 23.1 SSRF

封面代理、音频下载和音乐分析 URL 都可能形成 SSRF。

必须：

- 限制协议为 HTTP/HTTPS；
- 对封面设置域名白名单；
- 拒绝内网、环回、云元数据地址；
- 限制重定向次数；
- 重定向后再次验证最终主机；
- 设置响应大小上限和超时。

### 23.2 Cookie

- 只存服务端；
- 配置文件权限最小化；
- 不返回前端；
- 不进入 LLM；
- 不写日志；
- 不进入错误追踪上下文；
- 不进入 Git；
- 提供撤销能力。

### 23.3 运行数据

以下内容应加入 `.gitignore`：

```gitignore
data/settings.json
data/music_library.json
data/music_daily_discovery.json
data/music_analysis/
*.tmp
```

如果要分享项目，提供空模板：

```text
settings.example.json
music_library.example.json
```

### 23.4 最小提示词数据

AI 只看到紧凑品味画像和真实候选，不看到：

- Cookie；
- 原始访问日志；
- 设备路径；
- 音频文件；
- 完整私人聊天；
- 完整音乐库；
- 不相关的个人信息。

---

## 24. 可靠性经验：最值得提前做的十件事

1. **音频必须走后端稳定路由。** 不把临时 CDN URL 存进消息或音乐库。
2. **所有写入使用锁和原子替换。** 避免播放事件覆盖刚导入的歌单。
3. **远端短歌单与本地历史做合并。** 不直接用短响应覆盖本地。
4. **AI 点歌失败必须可见。** 不能只删除隐藏指令。
5. **每日私选先验证再交给 LLM。** LLM 不能直接创造最终歌曲。
6. **每日卡缓存。** 每次打开都重新搜索和调用模型既慢又贵。
7. **跨页面只有一个活跃播放器。** BroadcastChannel 或宿主页保活。
8. **移动端音量准备 Web Audio 回退。**
9. **自动播放失败是正常限制。** 不要用无限重试绕过浏览器策略。
10. **“当前歌曲”从持久状态解析。** 不依赖模型猜测或前端临时变量。

---

## 25. 推荐的分阶段实施顺序

### 阶段 A：可播放 MVP

- 搜索；
- 歌曲详情；
- 音频 URL；
- 后端代理流；
- 简单播放卡；
- 明确错误。

验收标准：

- 搜索一首歌；
- 点击播放；
- 可暂停、拖动进度；
- 音源失败时有明确提示。

### 阶段 B：共同状态

- `music_library.json`；
- `session`；
- `events`；
- `actor`；
- 锁与原子写；
- 阶段总结。

验收标准：

- 刷新后能知道当前歌曲；
- AI 能准确说出“正在一起听什么”；
- 并发导入歌单和播放事件不会丢数据。

### 阶段 C：歌单与设置

- 导入网易云歌单；
- 队列；
- 搜索队列；
- 音质；
- 音量；
- 保存到用户歌单；
- 扫码登录。

### 阶段 D：跨页面共享

- BroadcastChannel；
- localStorage 快照；
- takeover；
- 短时 playing handoff；
- 宿主页保活或 iframe 控制。

### 阶段 E：每日私选

- 已知歌曲集合；
- 品味画像；
- 搜索查询；
- 可播放候选验证；
- 确定性私选；
- 每日缓存；
- 前端标签页；
- 用户反馈。

### 阶段 F：LLM 策展

- 候选白名单；
- JSON 输出；
- ID 校验；
- 理由和标签；
- 超时；
- 多模型回退；
- 确定性兜底。

### 阶段 G（可选）：接入听骨音乐理解

- 保留原能力来源、署名和许可证说明；
- 使用独立功能开关，未启用时不加载重型依赖、不创建分析任务；
- 验证关闭听骨后，阶段 A–F 的全部共听能力仍然正常；
- 当前歌曲桥接；
- 浅层分析；
- 内容缓存；
- 深层分轨；
- 后台任务；
- WebSocket 完成通知；
- 报告 UI。

---

## 26. 测试清单

### 26.1 音源

- 搜索返回统一歌曲结构；
- 没有 `pyncm` 时能走回退；
- 登录态过期后只重试一次；
- 高音质失败能降级；
- 无音源时不返回伪播放地址；
- 本地地址不经过外部代理；
- 外部 CDN 使用正确代理；
- Range 请求返回正确 `206` 和 `Content-Range`。

### 26.2 音乐库

- 新文件得到合法空结构；
- JSON 损坏时记录错误，不覆盖原文件；
- 导入歌单和会话事件并发执行后两者都存在；
- 原子替换不会留下半写文件；
- 远端短歌单不会让本地歌单缩水；
- 添加歌曲后远端刷新失败时，本地仍能补入歌曲。

### 26.3 共同状态

- `play/pause/resume` 正确更新 session；
- 当前歌曲不会因暂停而丢失；
- 最近事件有长度上限；
- AI 上下文只包含白名单字段；
- 没有状态时返回空上下文而不是编造。

### 26.4 播放器

- 所有入口复用同一个 `playMusicOnline`；
- 切歌不会继承上一首进度；
- 队列索引正确；
- 单曲循环和列表循环正确；
- 收到 takeover 后旧页面停止发声；
- 被动暂停不产生用户暂停事件；
- 自动播放失败后 UI 仍可继续操作；
- 移动端音量有 Web Audio 回退。

### 26.5 AI 点歌

- 指令能被提取并从正文删除；
- 搜索成功生成卡片；
- 搜索失败显示可见说明；
- AI 正文为空但卡片成功时仍能正常渲染；
- 多个点歌指令不会造成重复或乱序；
- 不会把未播放歌曲记录成正在共听。

### 26.6 每日私选

- 已导入和已听歌曲被排除；
- 不可播放候选被跳过；
- 重复 ID 被删除；
- 同歌不同版本被折叠；
- 每位歌手不超过设定上限；
- LLM 不能选择候选之外的 ID；
- LLM 超时后仍能生成确定性卡片；
- 同日默认命中缓存；
- `refresh=true` 才重新生成；
- 刷新失败时返回最近非空缓存；
- 用户反馈能影响后续品味或排除集合。

### 26.7 音乐分析

- `source=current` 解析到持久当前歌曲；
- 当前无歌时明确失败；
- 相同音频命中缓存；
- 临时文件最终清理；
- 任务取消有效；
- Worker 并发受限；
- 完成通知可以让前端刷新报告。

---

## 27. 部署前检查

```text
[ ] Cookie、Token、账号 ID 未进入 Git
[ ] 运行数据已加入 .gitignore
[ ] 音频和封面代理有主机限制
[ ] 音频代理支持 Range
[ ] 搜索成功与可播放成功分开判断
[ ] 所有 JSON 写入使用锁和原子替换
[ ] 每日私选有缓存和确定性兜底
[ ] LLM 只能选已验证候选
[ ] 前端只有一个活跃播放器
[ ] 自动播放失败有手动继续入口
[ ] AI 点歌失败不会静默
[ ] 当前歌曲分析不依赖模型猜 ID
[ ] 未安装或关闭听骨时，搜歌、播放、歌单、AI 点歌、私选和共同状态仍全部可用
[ ] 听骨分析失败只影响本次分析，不中断正在播放的歌曲
[ ] 日志不包含 Cookie、音频 URL 或私人路径
[ ] 关键流程有回归测试
```

---

## 28. 一个最小端到端示例

用户说：

```text
陪我听一首适合夜里散步的歌。
```

系统执行：

```mermaid
sequenceDiagram
    participant U as 用户
    participant A as AI
    participant C as Cove 后端
    participant N as 网易云适配
    participant P as 共享播放器
    participant S as 共同状态

    U->>A: 陪我听一首适合夜里散步的歌
    A-->>C: 自然回复 + 结构化点歌请求
    C->>N: 搜索关键词
    N-->>C: 返回真实歌曲候选
    C->>N: 验证详情和可播放音源
    N-->>C: 可播放
    C-->>P: 文本 + 音乐卡片
    U->>P: 点击播放
    P->>C: GET /api/music/stream/{id}
    C->>N: 获取最新 CDN 音频地址
    N-->>C: 音频流
    C-->>P: 200/206 流式响应
    P->>S: POST session/event, actor=companion
    S-->>A: 后续轮次可见“正在共听”
```

用户第二天打开「今日私选」：

```mermaid
sequenceDiagram
    participant U as 用户
    participant F as 前端
    participant D as 私选引擎
    participant N as 网易云适配
    participant L as 排序模型
    participant C as 缓存

    U->>F: 打开今日私选
    F->>D: GET daily-discovery
    D->>C: 查询今天缓存
    alt 已有缓存
        C-->>D: 今日卡片
    else 没有缓存
        D->>D: 构建排除集合与品味画像
        D->>N: 搜索并验证真实候选
        N-->>D: 可播放候选
        D->>L: 候选 ID + 紧凑品味
        L-->>D: 排序、理由、标签
        D->>D: 验证 ID 与多样性
        D->>C: 原子保存今日卡片
    end
    D-->>F: 今日私选卡
    U->>F: 播放全部
    F->>F: 进入同一个共享播放器队列
```

---

## 29. 可以继续扩展的方向

- Spotify、Apple Music、本地音乐等多 provider 适配；
- 房间式多人同步，使用服务端 WebSocket 维护主时钟；
- 更精细的“共同品味”和“个人品味”分离；
- 专辑级连续共听；
- 共同评论、时间点批注；
- 播放结束后的轻量情绪反馈；
- 每日私选历史馆；
- “为什么推荐这首”的证据化说明；
- 相似曲图谱；
- 本地向量检索，但只存紧凑音乐元数据；
- 跨设备播放接力；
- 系统级锁屏控制和媒体通知；
- 在合法授权前提下接入官方音乐平台 SDK。

---

## 30. 最后总结

Cove「一起听歌」最值得复用的，不是某个具体页面或某个网易云接口，而是下面六个架构原则：

1. **一条播放链路。** 用户点歌、AI 点歌、歌单和每日私选最终都进入同一个播放器。
2. **真实共同状态。** 当前歌曲、选择者、歌单和最近事件都由系统记录，AI 只能引用真实状态。
3. **先验证，再智能。** 歌曲必须真实存在且可播放，LLM 只在白名单候选中策展。
4. **失败不伪装。** 网络、版权、登录、自动播放和工具失败都给出准确退路。
5. **从第一天保护数据。** 锁、原子写、远端短结果合并、敏感信息隔离和缓存策略不是后期优化，而是基础能力。
6. **尊重来源，再做好整合。** 听骨来自 [SeithAsync/Tinggu](https://github.com/SeithAsync/Tinggu)，Cove 的价值是让它与共同状态、播放器、工具和对话自然衔接，而不是模糊上游贡献。

一句话概括原创与依赖边界：

> **Cove「一起听歌」主体是独立完成的完整系统；Tinggu 是其中可拔插的音乐感知增强。拔掉听骨，Cove 仍然是一套完整的一起听歌产品；接上听骨，栖渡才额外获得基于真实音频证据深入聊音乐的能力。**

如果只想快速做出一个演示，可以先完成“搜索 → 后端代理播放 → 播放卡片”。
如果想做成真正有陪伴感的「一起听歌」，共同状态、跨页面单播放器、私选候选验证和 AI 诚实边界是核心；听骨证据链则是可以按需接入的高级增强，让栖渡在核心共听已经成立之后进一步获得真实声音依据。

---

## 附录 A：建议的技术栈

后端：

```text
Python 3.11+
FastAPI
Uvicorn
HTTPX
Pydantic
可选：pyncm
可选：SQLite
```

前端：

```text
HTML/CSS/JavaScript
HTMLMediaElement
Web Audio API
BroadcastChannel
localStorage
可选：WebSocket
```

音乐分析：

```text
librosa
可选：PANNs
可选：Demucs
PyTorch
```

---

## 附录 B：参考事件格式

```json
{
  "type": "music",
  "song": {
    "id": 123456789,
    "name": "歌曲名",
    "artist": "歌手",
    "album": "专辑",
    "cover": "/api/music/cover?url=...",
    "stream_url": "/api/music/stream/123456789?quality=high"
  },
  "actor": "companion",
  "created_at": 1785000100
}
```

```json
{
  "type": "music_session",
  "event_type": "play",
  "actor": "companion",
  "song_id": 123456789,
  "playlist_id": null,
  "created_at": 1785000100
}
```

```json
{
  "type": "daily_discovery_feedback",
  "song_id": 123456789,
  "action": "more_like_this",
  "created_at": 1785000200
}
```

---

## 附录 C：分享时的说明

这套架构可以用于个人项目、家庭媒体助手或受控的陪伴式应用。涉及第三方音乐平台时，应优先使用官方 SDK 或获得授权的接口，遵守账号、版权、缓存和播放相关条款。本文重点是系统架构和工程边界，不代表对任何非官方接口长期可用性的保证。

---

## 附录 D：听骨上游项目

- 项目：**SeithAsync/Tinggu**
- GitHub：[https://github.com/SeithAsync/Tinggu](https://github.com/SeithAsync/Tinggu)
- 仓库署名：**seith · Co-created with Claude (Anthropic) · kael**
- 许可证：**MIT License**
- 项目定位：把本地音乐转成 AI 可以读取的节奏、能量、编曲、乐器、嗓音质地和时间线报告，让 agent 能与用户围绕同一首歌展开有声音证据的交流。
- Cove 的关系：Tinggu 是 Cove 独立「一起听歌」架构中的可选感知插件，不是主体系统的基础依赖。Cove 将其音乐理解能力接入现有的共听状态、网易云音源解析、任务缓存、AI 工具循环、WebSocket 通知和报告 UI；不安装或关闭 Tinggu 时，Cove 的核心共听能力仍完整运行。
- 上游说明：Tinggu README 注明浅听基础分析源自 `eryu` 项目。公开再分发代码时，应同时检查并保留相关上游归属和许可证要求。
