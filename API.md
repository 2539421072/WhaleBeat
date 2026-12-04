# 鲸歌局域网 API

鲸歌启动时会在 **8765** 端口开启 HTTP API，供同一局域网内的语音助手/自动化工具调用。
监听状态由「设置 → 局域网语音 API」控制：关掉即释放端口并退出监听线程，
重启后保持关闭状态；打开后立即恢复监听，地址与 Token 不变。

- 默认地址：`http://<电视IP>:8765`（8765 被占用时依次尝试 8769）
- 电视 IP、Token 可以在「设置 → 局域网语音 API → 地址与 Token」里看到。
- Token 保存在本机 `whale_api` SharedPreferences，首次启动自动生成。
- 除 `/api/v1/ping` 外，所有请求都要带：
  - `X-Whale-Token: <token>` 请求头，或
  - `?token=<token>` 查询参数。

> 这是面向可信局域网的工具接口。不要把 8765 端口直接映射到公网。

## 快速测试

```bash
curl "http://192.168.1.50:8765/api/v1/ping"

curl -H "X-Whale-Token: YOUR_TOKEN" \
     "http://192.168.1.50:8765/api/v1/status"

curl -G -H "X-Whale-Token: YOUR_TOKEN" \
     --data-urlencode "q=安和桥" \
     --data "limit=10" \
     "http://192.168.1.50:8765/api/v1/search"
```

## 接口

### `GET /api/v1/ping`

无需 Token，用于发现设备。

```json
{
  "ok": true,
  "service": "whale-beat",
  "version": "1.3.3"
}
```

### `GET /api/v1/status`

返回当前播放状态、当前歌曲、队列。

```json
{
  "ok": true,
  "ip": "192.168.1.50",
  "port": 8765,
  "playing": true,
  "buffering": false,
  "positionMs": 19300,
  "durationMs": 251000,
  "index": 0,
  "queueSize": 8,
  "current": {
    "id": "...",
    "hash": "...",
    "albumAudioId": 123456,
    "albumId": 456,
    "title": "安和桥",
    "artist": "宋冬野",
    "album": "安和桥北",
    "durationMs": 251000,
    "coverUrl": "https://...",
    "privilege": 0
  },
  "queue": [ ... ]
}
```

`current` 可能为 `null`；`queue` 是歌曲对象数组。

### `GET /api/v1/search?q=<关键词>&limit=30`

搜索歌曲。`limit` 范围 1–50。

```json
{
  "ok": true,
  "query": "安和桥",
  "songs": [
    {
      "id": "...",
      "hash": "....",
      "albumAudioId": 123456,
      "albumId": 456,
      "title": "安和桥",
      "artist": "宋冬野",
      "album": "安和桥北",
      "durationMs": 251000,
      "coverUrl": "https://...",
      "privilege": 0
    }
  ]
}
```

### `POST /api/v1/play`

播放一首歌。支持两种方式：

**按搜索词播放：**

```json
{
  "query": "宋冬野 安和桥",
  "index": 0
}
```

服务端会搜索 `query`，把结果作为播放队列，从 `index` 开始播放。

**直接播放搜索结果中的对象：**

```json
{
  "song": {
    "hash": "...",
    "albumAudioId": 123456,
    "albumId": 456,
    "title": "安和桥",
    "artist": "宋冬野",
    "album": "安和桥北",
    "durationMs": 251000,
    "coverUrl": "https://...",
    "privilege": 0
  }
}
```

返回 `accepted: true` 表示已提交给播放器，随后用 `/status` 查询实际播放状态。
调用 `/play` 后，电视端会自动切换到「正在播放」页。

### `POST /api/v1/control`

```json
{ "action": "toggle" }
{ "action": "play" }
{ "action": "pause" }
{ "action": "next" }
{ "action": "previous" }
{ "action": "seek", "positionMs": 60000 }
```

### `GET /api/v1/queue`

返回当前队列和当前索引。

### `GET /api/v1/lyrics`

返回当前歌曲歌词：

```json
{
  "ok": true,
  "lyrics": [
    { "timeMs": 0, "text": "..." },
    { "timeMs": 12000, "text": "..." }
  ]
}
```

## MV / 视频

### `POST /api/v1/mv/play`

原生 App 内播放一个 MV/视频。

```json
{
  "url": "https://.../video.mp4",
  "title": "安和桥 MV"
}
```

- 传直接的 MP4/HLS/WebM 地址时，`MvPlayerActivity` 用系统 `VideoView`
  在本机硬解播放。
- 传一个 HTML 视频页时，页面无法被 `VideoView` 直接解码，App 会自动回退到
  内置 WebView 打开该页。
- 这个接口适合语音助手云端先解析出最终视频地址，再调用。
- 视频正常播放结束时，MV 页面会自动关闭并返回鲸歌。

### `POST /api/v1/open`

```json
{ "url": "https://www.kugou.com/mv/xxxx.html" }
```

用系统 `ACTION_VIEW` 交给电视上的浏览器/视频 App。

语音助手工具可以按能力选择：

- 有直链 MP4/HLS → `tv_play_mv`
- 只有网页 → `tv_open_mv`（`/open`）

## 错误格式

```json
{ "ok": false, "error": "q is required" }
```

- `401`：Token 错误
- `400`：参数错误、无搜索结果、播放器未就绪
- 所有错误都返回 JSON，不会返回 HTML。

## 语音助手工具设计

建议把工具拆成 5 个，而不是让模型直接拼 URL：

| 工具 | 调用 |
| --- | --- |
| `tv_search_song` | `GET /api/v1/search?q=...` |
| `tv_play_song` | `POST /api/v1/play` `{query,index}` |
| `tv_control` | `POST /api/v1/control` `{action}` |
| `tv_status` | `GET /api/v1/status` |
| `tv_play_mv` | `POST /api/v1/mv/play` `{url,title}` |
| `tv_open_mv` | `POST /api/v1/open` `{url}` |

OpenAI function schema 示例：

```json
[
  {
    "type": "function",
    "function": {
      "name": "tv_play_song",
      "description": "在客厅电视的鲸歌播放器上搜索并播放一首歌",
      "parameters": {
        "type": "object",
        "properties": {
          "query": { "type": "string", "description": "歌名、歌手或歌名+歌手" },
          "index": { "type": "integer", "description": "从 0 开始，默认 0" }
        },
        "required": ["query"]
      }
    }
  },
  {
    "type": "function",
    "function": {
      "name": "tv_control",
      "description": "控制电视播放器",
      "parameters": {
        "type": "object",
        "properties": {
          "action": {
            "type": "string",
            "enum": ["play", "pause", "toggle", "next", "previous"]
          }
        },
        "required": ["action"]
      }
    }
  },
  {
    "type": "function",
    "function": {
      "name": "tv_open_mv",
      "description": "在电视上打开一个 MV 视频页",
      "parameters": {
        "type": "object",
        "properties": { "url": { "type": "string" } },
        "required": ["url"]
      }
    }
  }
]
```

### 推荐对话流程

1. 用户：“我想在电视上听宋冬野的安和桥。”
2. 模型调用 `tv_play_song({query:"宋冬野 安和桥", index:0})`。
3. 电视开始播放；模型再调用 `tv_status()` 确认 `playing=true`。
4. 用户：“下一首。” → `tv_control({action:"next"})`。
5. 用户：“我想看这首歌的 MV。” → 云端先解析 MV URL，再调用
   `tv_open_mv({url:"..."})`，或等待后续原生 `/mv/play` 接口。

## 实现说明

- 服务端：`app/src/main/java/com/whalebeat/tv/api/ApiServer.kt`
- App 启动时在 `MainActivity.onCreate` 里 attach `KuGouClient` / `PlayerManager`，
  并按设置项 `api_enabled`（默认开）决定是否 `ApiServer.start()`。
- 服务端是纯 Java `ServerSocket`，无额外依赖；JSON 使用 Android 自带 `org.json`。
- 播放/暂停/切歌等操作会 post 到主线程执行，HTTP 线程只负责解析和返回。
- 搜索走现有 `KuGouClient.search`，继承登录态、VIP 和音源逻辑。
