# 鲸歌 · 电视音乐播放器

一个用 Jetpack Compose 写的 Android TV 音乐播放器，支持酷狗扫码登录、概念版 VIP
播放、账号歌单同步、黑/白两套主题，以及 `dsh-pet` 桌宠动画。开放局域网api接口，
可接入语音助手如ha官方的esphome asisst进行播放控制。

> 非官方、个人学习项目。音乐数据与音频版权归酷狗音乐所有。

## v1.3.3 界面调整

- **黑白两套主题**：默认浅色；深色为纯黑/深灰，强调色不再使用品牌蓝。
- **移除旧角色主题文案和徽章**：包括首页副标题、播放器标题、底部署名、
  角色徽章、旧鲸鱼 Logo。应用只保留普通音乐播放器视觉。
- **桌宠替换**：推荐页去掉原来的大卡片，改为与「正在播放」同款的右上角小桌宠；
  正在播放、歌单、榜单、搜索页顶栏也都有。共 30 个动作，包含「吃白饭」
  「舞狮头」「吃Token」；待机时显示静止站立形象，每隔 7–13 秒随机播放
  一段动作，动作本身 10 fps。
- **标签顺序**：`推荐 · 正在播放 · 歌单 · 榜单 · 搜索 · 我的`。
- **播放器**：去掉码率浮标和唱片中心白色音符；右侧队列与返回箭头顶部对齐，
  每首歌带封面。
- **歌词**：5 行滚动显示；当前句蓝色高亮，已唱/未唱在浅色主题为黑色、
  深色主题为白色。
- **原生 MV**：新增 `MvPlayerActivity`，支持直接视频 URL 的原生解码；
  API 新增 `/api/v1/mv/play`，视频播放结束自动关闭返回。
- **API 联动界面**：语音助手调用 `/api/v1/play` 播放音乐时，电视端自动切到
  「正在播放」页。
- **收藏保持本地**：按你的要求，不改为同步酷狗“我喜欢”，收藏仍保存在本机。

## 功能

- 酷狗扫码登录、概念版 VIP 状态同步。
- 搜索、歌单、榜单、歌单详情、账号歌单同步。
- 在线播放：lite 播放链路优先，失败回退移动端音源。
- 播放器：进度、±10s、上一首/下一首、收藏、5 行歌词、右侧队列。
- 本机收藏 / 最近播放。
- 黑/白主题，右上角切换，持久化。
- 纯 Kotlin/Java，无 JNI `.so`，兼容 armeabi-v7a ARM32 电视盒子。
- **局域网语音 API**：App 启动后自动监听 `8765` 端口，供同网段语音助手
  搜索、播放、暂停、切歌、查询队列/歌词。完整协议见 [API.md](API.md)。

## 桌宠素材

- 项目：[PC2005-cloud/dsh-pet](https://github.com/PC2005-cloud/dsh-pet)
- 素材：从该项目 `assets/webm/` 中选取 30 段动作，按 10×10 帧、10 fps
  转成透明 WebP sprite sheet；待机使用静止帧。保留原项目 MIT License。
- 具体署名与许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 构建

要求 JDK 17、Android SDK 34。

```bash
git clone https://github.com/2539421072/WhaleBeat.git
cd WhaleBeat
./gradlew assembleRelease
```

构建前准备签名（可选；不配置时会用 debug 签名）：

```bash
cp keystore.properties.example keystore.properties
# 编辑 storeFile / storePassword / keyAlias / keyPassword
```

`keystore.properties`、`*.jks`、`local.properties` 都不入库。

Release 页面提供：

```
WhaleBeat-TV-1.3.3-armeabi-v7a.apk
WhaleBeat-source-v1.3.3.zip
```

- 包名：`com.whalebeat.tv`
- 版本：`1.3.3` (versionCode 9)
- minSdk 21 / targetSdk 34
- ABI：`primaryCpuAbi=null`，无 native `.so`，兼容 armeabi-v7a / ARM32 电视盒子
- SHA-256：`b4b94c8bc37fb99dd841a7ff83142e529f9835c1ee26a22ba5d4bdd900a7de71`

## 已知边界

1. VIP 播放依赖酷狗账号本身的有效概念版 VIP；风控/验证码无法绕过。
2. 收藏按当前版本保持本机存储，不写入云端“我喜欢”。
3. 歌单同步为只读：可浏览/播放，暂不支持在电视端增删歌单。
4. 未实现后台 MediaSessionService。
5. 桌宠动画为本地 sprite 帧，不再包含聊天、拖动、互动等额外桌宠功能。





