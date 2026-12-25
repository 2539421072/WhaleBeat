# 鲸歌 · WhaleBeat

<p align="center"><img src="docs/logo.png" width="200" alt="鲸歌"></p>

<p align="center">
一个用 Jetpack Compose 写的 Android TV 音乐播放器 —— 酷狗扫码登录、概念版 VIP 播放、<br>
每日推荐 / 猜你喜欢海报墙、KTV 点歌台、黑胶歌词页、MV 全屏刷、局域网语音 API，还有一只会跳舞的小鲸鱼。<br>
遥控器、鼠标、触屏三套操作都能用；开放局域网 API 可接入语音助手（如 Home Assistant、ESPHome Assist）做播放控制。
</p>

<p align="center">
<img src="https://img.shields.io/badge/license-GPL--3.0-blue" alt="License">
<img src="https://img.shields.io/badge/minSdk-21-green" alt="minSdk">
<img src="https://img.shields.io/badge/Kotlin-Compose-7f52ff" alt="Kotlin">
<img src="https://img.shields.io/badge/version-2.0.2-informational" alt="Version">
</p>

> 非官方、个人学习项目。音乐数据与音频版权归酷狗音乐所有，请勿用于商业用途。

## 截图

以下均来自 2560×1600 平板实机（开发包）。

| 每日推荐 | 猜你喜欢 |
| --- | --- |
| ![](docs/screenshots/v2/daily.jpg) | ![](docs/screenshots/v2/guess.jpg) |

| KTV 点歌台 | 点歌本展开 |
| --- | --- |
| ![](docs/screenshots/v2/ktv.jpg) | ![](docs/screenshots/v2/ktv-pane.jpg) |

| KTV全屏 | MV 全屏 |
| --- | --- |
| ![](docs/screenshots/v2/ktv-stage.jpg) | ![](docs/screenshots/v2/mv.jpg) |

| 歌词页 | 我的 |
| --- | --- |
| ![](docs/screenshots/v2/player.jpg) | ![](docs/screenshots/v2/library.jpg) |

| 歌单 | 榜单 |
| --- | --- |
| ![](docs/screenshots/v2/playlists.jpg) | ![](docs/screenshots/v2/ranks.jpg) |

| 搜索 | 设置 |
| --- | --- |
| ![](docs/screenshots/v2/search.jpg) | ![](docs/screenshots/v2/settings.jpg) |

## 功能

**导航**

- 左侧纵向胶囊：账号头像、日推、MV、KTV、歌词页（黑胶唱片）、歌单、榜单、搜索、设置。

**每日推荐 / 猜你喜欢**

- 两张无界海报墙铺满屏幕，海报直角、无卡片圆角，焦点卡片放大并显示歌名、歌手、进度。
- 菜单键短按或点左上角胶囊切换墙面：可见卡片原地 3D 翻面，焦点与镜头位置保持。

**KTV 点歌台**

- 70万+曲库，首次进入会同步曲库并生成本地点歌索引（应用内显示进度），约5-10分钟，之后进入很快。
- 点歌本把「酷狗歌单」和「搜索 + 首字母键盘」合成一块面板；焦点不在面板上时只在最左留一个「»」箭头。
- 搜索支持歌名、歌手名和拼音首字母；
- 右下角二维码扫码点歌：手机连同一个 Wi-Fi 扫码打开网页，就能搜曲库、点歌入队、切歌，
  和电视上的已点队列是同一份状态。
- 全屏舞台：观赏模式下上下切歌、左右 ±10 秒，OK（或触屏点一下画面）唤出控制层，
  控制层里是暂停 / 切歌 / 伴唱·原唱 / 已点 / 我的歌单。

**MV**

- 进去就是满屏视频，控制条没升起时上下键换一歌、左右 ±10 秒。
- OK（或触屏点一下画面）出控制条：歌单 / 队列 / 搜索 + 上一首 / 播放 / 下一首 + 进度与音量。
- 选一个歌单会逐首匹配 MV，匹配不到的直接跳过，不串 MV。

**歌词页**

- 黑胶封面、逐行滚动歌词（当前句高亮）、进度、音量、播放模式、队列抽屉

**播放与账号**

- 酷狗扫码登录，同步概念版 VIP 状态，会员曲库在线直放。
- 播放音质五档：最高优先 / Hi-Res / 无损优先 / 320 / 128，默认无损优先；高档拿不到自动往下降档。
- 退出面板里选「后台播放」会起一个媒体前台服务保活，通知栏留一条可点回 App 的通知。

**外观与性能**

- 浅色 / 深海两套皮肤；浅色默认背景是自带壁纸图，深色是深海动效。
- 主题背景可自定义：设置里选图，或手机扫码上传自己的图片。
- 三档全局字号、歌词页背景模糊 0–100、桌宠开关（30 段动作、100 帧精灵表）。
- 「流畅模式」关掉全部装饰动画：页面转场、卡片翻面、实时模糊、焦点缩放、首页水波；
  机器吃力的电视盒子建议开启。
- 崩溃时在后台写崩溃日志文件。

**局域网语音 API**

- 启动即监听 `8765`（占用时依次试 8769），供同网段语音助手搜索、播放、暂停、切歌、查队列 / 歌词；
  可在设置里关闭，关闭后不占端口与线程。

## 2.0 更新

从 1.6.0 到 2.0 的主要变化。

**界面**

- 顶栏改成左侧纵向胶囊导航，歌词页收进黑胶唱片入口。
- 每日推荐 / 猜你喜欢改成无界海报墙，两张墙可互相切换。
- KTV 页从「MV 里的一个模式」重做成独立的点歌台：点歌本、已点队列、扫码点歌、全屏舞台。
- 「我的」页的账号卡做成歌单墙里的一张卡，只保留同步 / 退出两个按钮。
- 搜索页改纯白搜索框，移除热搜推荐。
- 设置页新增主题背景自定义与播放音质五档，移除崩溃日志入口。

**交互**

- 激活胶囊按钮不再自动跳焦点；普通页按返回键不再切页，改为提示后弹出退出选项。
- 点歌状态跨 KTV 页进出保留，App 关闭才清空。
- 触屏适配：全屏视频点一下画面等效按 OK；KTV 左侧箭头可点按展开；全屏舞台中间的暂停键可直接点按。

**2.0.1 / 2.0.2 修掉的问题**

- 已点抽屉焦点被锁在「收起」；歌单内无法回到上一级歌单列表；设置页行首按左键跳到下一行。
- 电视上 KTV 页底部进度条被裁掉；「我的」页账号卡「退出」按钮被挤成两行。
- 连续换壁纸不生效；浅色与深海卡片透明度不统一；深色皮肤 + 自定义壁纸时「我的」页多一层黑幕；
  深色皮肤激活按钮白字看不清；搜索页焦点乱跳。

## 设备要求与性能建议

**最低配置**（能跑，建议按「调优建议」关掉装饰）

- Android 5.0（API 21）及以上，ARM32 / ARM64 都可安装
- 1.5 GB RAM 以上
- 1280×720 及以上输出

**推荐配置**

- Android 9（API 28）及以上
- 2 GB RAM 以上
- 四核 A53 / A55 @ 1.5 GHz 或更强
- 1080p 输出（4K 面板也能跑，但全屏动画的填充率开销明显更高）

**调优建议**

- 4K 老芯片或 1.5–2 GB RAM 的机器：开「流畅模式」，关「桌宠」
- 不接语音助手：关「局域网语音 API」，少一个常驻线程
- 想更顺：电视输出固定 1080p，图像模式选「游戏 / 低延迟」


## 安装

从 [Releases](https://github.com/2539421072/WhaleBeat/releases) 下载 APK，或用 ADB：

```bash
adb install -r app-release.apk
```

- 包名 `com.whalebeat.tv`，可与开发包 `com.whalebeat.tv.dev` 共存
- 当前版本 `2.0.2`（versionCode 26），minSdk 21 / targetSdk 34
- 内置 FFmpeg 软解库（`libavcodec` / `libavutil` / `libswresample`，armeabi-v7a 与 arm64-v8a 各一份），
  用于 KTV 视频的 MP2 音轨解码；除此之外没有别的 native 库
- 首次启动到「我的」页扫码登录；未登录也能浏览榜单与搜索
- 第一次进 KTV 页会同步曲库并生成点歌索引，等进度走完再点歌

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
2. 歌单同步为只读：可浏览、可播放，电视端不支持增删歌单。
3. 「后台播放」只是媒体前台服务保活 + 一条可点回 App 的通知，没有 MediaSession 传输控件，
   通知栏 / 锁屏上不能直接暂停切歌。
4. KTV 首次进入要同步曲库并生成点歌索引，平板几十秒，电视盒子上明显更久（应用内会显示进度）。
5. KTV 曲库匹配靠歌名 / 歌手归一化，个别酷狗歌单条目可能匹配不到，会提示「曲库没找到」。
6. 触屏展开 KTV 点歌本后，收起要靠返回键或系统返回手势（点按会把焦点带进面板）。
7. 桌宠只是本地精灵帧动画，不含聊天、拖动、互动。
8. 局域网 API 走明文 HTTP，Token 明文存放在 SharedPreferences，只应在可信局域网内开启。
9. 2.0 的电视端帧率、内存曲线尚未系统重测；KTV 视频播放帧率依赖盒子解码能力。

## 许可

本项目以 **GNU General Public License v3.0** 发布，全文见 [LICENSE](LICENSE)。

第三方素材与参考实现的署名、许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
桌宠动画来自 [PC2005-cloud/dsh-pet](https://github.com/PC2005-cloud/dsh-pet)（MIT）。
