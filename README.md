# 鲸歌 · WhaleBeat

<p align="center"><img src="docs/logo.png" width="200" alt="鲸歌"></p>

<p align="center">
一个用 Jetpack Compose 写的 Android TV 音乐播放器 —— 酷狗扫码登录、概念版 VIP 播放、<br>
每日推荐 / 猜你喜欢、黑胶唱片播放页、逐行歌词、局域网语音 API，还有一只会跳舞的小鲸鱼。<br>
开放局域网 API 可接入语音助手（如 Home Assistant、ESPHome Assist）做播放控制。
</p>

<p align="center">
<img src="https://img.shields.io/badge/license-GPL--3.0-blue" alt="License">
<img src="https://img.shields.io/badge/minSdk-21-green" alt="minSdk">
<img src="https://img.shields.io/badge/Kotlin-Compose-7f52ff" alt="Kotlin">
</p>

> 非官方、个人学习项目。音乐数据与音频版权归酷狗音乐所有，请勿用于商业用途。

## 截图

| 每日推荐 | 我的 |
| --- | --- |
| ![](docs/screenshots/home.jpg) | ![](docs/screenshots/library.jpg) |
| 每天零点重算的 30 首，大封面卡 + 一键播放 | 猜你喜欢卡片、账号状态、我的歌单、最近播放 |

| 播放页 | 播放队列 |
| --- | --- |
| ![](docs/screenshots/player.jpg) | ![](docs/screenshots/queue.jpg) |
| 黑胶封面、逐行滚动歌词、爱心写回酷狗「我喜欢」 | 右侧玻璃抽屉，双主题自动适配 |

| 歌单 | 歌单详情 |
| --- | --- |
| ![](docs/screenshots/playlists.jpg) | ![](docs/screenshots/playlist-detail.jpg) |
| 酷狗每日精选，封面播放量角标 | 支持分页加载，几百首也不卡 |

| 榜单 | 搜索 |
| --- | --- |
| ![](docs/screenshots/ranks.jpg) | ![](docs/screenshots/search.jpg) |
| 实时榜单 + 封面遮罩读数 | 热搜词直达，结果可翻页 |

| 设置 | |
| --- | --- |
| ![](docs/screenshots/settings.jpg) | 主题、字号、流畅模式、桌宠、歌词模糊、局域网 API，都在这一页 |

## 功能

- **酷狗扫码登录**，同步概念版 VIP 状态；会员曲库在线直放。
- **每日推荐**：每天零点重算的固定 30 首，大封面卡 + 播放全部 / 随机 / 刷新。
- **猜你喜欢**（酷狗私人 FM）：一次凑满 30 首进队列，卡片高度只有 120dp，
  正在播放时圆形唱片匀速旋转。
- **播放页**：黑胶封面、5 行滚动歌词（当前句高亮）、±10s、上下首、播放模式、
  右侧队列抽屉（浅色主题白玻璃 / 深海主题黑玻璃）。
- **爱心写回云端**：加/取消「我喜欢」直接落在酷狗账号上，红心即状态，不再弹提示。
- **歌单、榜单、歌单详情、搜索**：全部支持分页加载，搜索每页 30 首。
- **我的**：账号面板、30 张账号歌单、猜你喜欢卡、最近播放、清空。
- **桌宠**：30 段动作，10×10 精灵表（100 帧 / 10 fps / 每段 10 秒完整播放），
  待机 7–13 秒随机播一段，可在设置里关闭。
- **局域网语音 API**：监听 `8765`（占用时依次试 8769），供同网段语音助手
  搜索、播放、暂停、切歌、查队列/歌词；**可在设置里关闭**，关闭后不占端口与线程。
- **外观**：浅色 / 深海双主题、三档全局字号、流畅模式、歌词页模糊 0–100。
- 纯 Kotlin/Java，无 JNI `.so`，兼容 armeabi-v7a / ARM32 电视盒子。

## v1.4.0 更新

从 1.3.3 到 1.4.0 的主要变化。

**界面**

- 顶栏顺序改为 `日推 · 正在播放 · 我的 · 歌单 · 榜单 · 搜索`，右上角为桌宠、设置、账号。
- 「我的」页瘦身：去掉「我的收藏」与三张统计卡，顶部换成紧凑版猜你喜欢卡。
- 猜你喜欢卡高度减半（96dp 唱片 + 右侧竖排按钮，整卡约 120dp），播放中唱片旋转。
- 队列抽屉双主题磨砂玻璃，复用背景模糊烤好的位图，不再每帧重算。
- 榜单封面加暗色遮罩，播放量/更新时间读数更清楚。
- 设置页重做：主题 / 字号 / 流畅模式 / 桌宠 / 歌词模糊 / 关于 / 局域网 API。

**播放与账号**

- 爱心从「本地收藏」改为写回酷狗账号的「我喜欢」，且**可以取消**：
  进播放页时会拉一份歌单索引（hash → fileid），红心显示的是服务端真实状态。
- 加/取消成功后不再弹文字提示，按钮颜色本身就是反馈。
- 猜你喜欢由单次 5 首改为连续多轮累积 30 首（按 hash 去重，连续两轮无新歌即停）。
- 歌单详情、搜索结果分页加载：歌单可翻到几百首，搜索每页 30 首并显示 `加载更多（N/总数）`。

**性能**

- 背景层重写（电视端 20–40fps 的主因）。原来每帧重建 3 个渐变 Brush、2 个 Path、
  70 颗星、18 个气泡和一条 160 段波浪。中间试过两层错误方案，都实测被推翻，记在这里免得重走：
  `drawWithCache` 只缓存对象、不省 GPU 填充（每帧仍光栅化 5 遍全屏渐变）；
  人为限帧（30/60fps）不省单帧开销，只让画面更晚出现，读数反而更差。
  最终把两层**烤成纹理**：静态背景（渐变 + 光晕 + 光柱 + 星尘）烘成半分辨率位图，
  每帧一次 `drawImage`；水波做成可水平无缝平铺的条带，每帧两次平移贴图。
  实测（2560×1600 平板）：静止 18ms → 14ms，列表滚动 17ms → 13ms，均与 1.3.3 同机对比。
- 新增「流畅模式」，关掉气泡与波浪，低配盒子再省一档。
- 桌宠按显示尺寸采样（`FilterQuality.Medium`），网卡遍历移出 composition 并缓存。

**桌宠素材**

- 从 [dsh-pet](https://github.com/PC2005-cloud/dsh-pet) 的 WebM 重新导出：
  源 640×360、10.04 秒 / 24fps，按 10fps 抽满 100 帧，拼成 10×10、单元格 120×144 的透明表。
- 早期版本只装了前 50 帧，每段动作播到 5 秒就被切回待机；现在 100 帧整段播完，
  速度与源一致。重制脚本见 `tools/make_pet.py`。

**局域网 API**

- 补上 CORS 预检（`OPTIONS` 返回 204），网页端语音助手才真正连得上。
- 端口被占用时在 8765–8769 之间依次尝试，不再死循环。
- `/api/v1/play` 修正重复曲目的队列定位。
- 新增设置项「局域网语音 API」开关：关闭即释放端口、退出监听线程，重启后保持关闭。

## 设备要求与性能建议

**最低配置**（能跑，但建议按下面的「调优建议」关掉装饰）

- Android 5.0（API 21）及以上，ARM32 / ARM64 都可安装
- 1.5 GB RAM 以上
- 1280×720 及以上输出

**推荐配置**

- Android 9（API 28）及以上
- 2 GB RAM 以上
- 四核 A53 / A55 @ 1.5 GHz 或更强
- 1080p 输出（4K 面板也能跑，但全屏动画的填充率开销明显更高）

**实测参考**

测试机：7T632_V58F（MStar MT9633 四核，4K 面板，1.7 GB RAM，Android 9），
`dumpsys gfxinfo` 采样，首页静置 10 秒。

| 版本 / 设置 | 10 秒帧数 | 帧耗时 p50 | CPU |
| --- | --- | --- | --- |
| 1.3.3 默认 | 154（≈15 fps） | 150 ms | 45–51% |
| 1.4.0 默认 | 609（≈61 fps） | 26–30 ms | 78–100% |
| 1.4.0 开「流畅模式」+ 关桌宠 + 关 API | **0（画面静止不重绘）** | — | 0% |
| 1.4.0 开「流畅模式」，滚动列表 | — | 57 ms | — |

1.4.0 相比 1.3.3：帧率约 4 倍、PSS 内存降 39%（205 → 125 MB）、Graphics 降 78%（157 → 35 MB）、
冷启动快 42%（8.5 → 4.9 秒）。

要注意的是，默认的水波动画在这台 4K 老芯片上会把单核跑满（实测偶发把 adb 连接挤掉），
开「流畅模式」后静止时 CPU 归零、滚动约 17 fps，属于可用范围。滚动掉帧主要来自列表项的
图片、圆角与阴影，与水波动画无关。

**调优建议**

- 4K 老芯片或 1.5–2 GB RAM 的机器：开「流畅模式」，关「桌宠」
- 不接语音助手：关「局域网语音 API」，少一个常驻线程
- 想更顺：电视输出固定 1080p，图像模式选「游戏 / 低延迟」

## 安装

从 [Releases](https://github.com/2539421072/WhaleBeat/releases) 下载 APK，或用 ADB：

```bash
adb install -r WhaleBeat-TV-1.4.0-armeabi-v7a.apk
```

- 包名 `com.whalebeat.tv`，可与开发包 `com.whalebeat.tv.dev` 共存
- 版本 `1.4.0`（versionCode 20），minSdk 21 / targetSdk 34
- 无 native `.so`，`primaryCpuAbi=null`，ARM32 / ARM64 盒子都能装
- 首次启动到「搜索」页右上角扫码登录；未登录也能浏览榜单与搜索

## 构建

要求 JDK 17、Android SDK 34。

```bash
git clone https://github.com/2539421072/WhaleBeat.git
cd WhaleBeat
./gradlew assembleRelease
```

配置签名（可选，不配则用 debug 签名）：

```bash
cp keystore.properties.example keystore.properties
# 填 storeFile / storePassword / keyAlias / keyPassword
```

`keystore.properties`、`*.jks`、`local.properties` 不入库。

## 局域网 API

App 启动即监听 `8765`（可在设置里关闭）。地址与 Token 在「设置 → 局域网语音 API →
地址与 Token」里全屏大字显示，另附一条可直接复制的 curl 示例。

```bash
curl "http://<电视IP>:8765/api/v1/status?token=<TOKEN>"
curl -X POST "http://<电视IP>:8765/api/v1/play?token=<TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{"song":{"id":"32042828","hash":"8909E1809908CD8E3BF6CF95D98B93F0",
       "albumAudioId":149740480,"albumId":960399,"title":"稻香","artist":"周杰伦",
       "album":"魔杰座","durationMs":223000,"coverUrl":"","privilege":10,"source":"search"}}'
```

完整协议（搜索、播放、暂停、切歌、队列、歌词、MV、音量）见 [API.md](API.md)。

## 已知边界

1. VIP 播放依赖账号本身的概念版 VIP；风控 / 验证码无法绕过。
2. 歌单同步为只读：可浏览、可播放，电视端暂不支持增删歌单。
3. 未实现后台 `MediaSessionService`，按 Home 键离开后播放会随 Activity 停止。
4. 桌宠只是本地精灵帧动画，不含聊天、拖动、互动。
5. 局域网 API 走明文 HTTP，Token 明文存放在 SharedPreferences，只应在可信局域网内开启。
6. 焦点驱动滚动：没有可聚焦控件的区块可能滚不到。1.4.0 修了「我的」页，其余页面仍在逐页验收。
7. 长时间连续播放（2 小时以上）的内存与帧率曲线尚未测；启动、静置与滚动的单次数据见「设备要求与性能建议」。

## 许可

本项目以 **GNU General Public License v3.0** 发布，全文见 [LICENSE](LICENSE)。

第三方素材与参考实现的署名、许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
桌宠动画来自 [PC2005-cloud/dsh-pet](https://github.com/PC2005-cloud/dsh-pet)（MIT）。
