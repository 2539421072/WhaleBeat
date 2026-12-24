---
version: 2
slug: "com-whalebeat-tv-ui-screens-ktvscreen-kt-92be1cb4"
primary_target: "app/src/main/java/com/whalebeat/tv/ui/screens/KtvScreen.kt"
related_targets: []
---

# KTV 点歌台重设计 · Surface Brief

Scope: `app/src/main/java/com/whalebeat/tv/ui/screens/KtvScreen.kt` 的 KtvPicker 点歌台及配套行 / 键盘 / 操作按钮组件。
Mode: Operate（家庭客厅大屏点歌任务）。
Audience: 遥控器操作的平板 / TV 用户，观看距离 1.5–3 米。
Job: 搜歌 / 点歌 / 看当前 KTV 预览 / 从酷狗歌单选歌加入已点 / 扫码点歌。
Proof: 真实酷狗歌单、真实当前 KTV 预览视频、真实已点队列与二维码。
Constraints: 保留全部交互与功能区位置关系；视频 16:9；白色半透明磨砂玻璃；不得恢复已删标题文案；不实现音效模块。

## Direction contract（v2 · 第二次否决后整体换世界）

- **THESIS:** 点歌台是「点歌本 × 封面色彩剧场」：整页没有固定主题色，颜色由当前 KTV 歌曲的封面决定；列表是点歌本条目而不是卡片墙；中央画面之外只留文字与一条进度线。
- **OWN-WORLD:** 封面取色（HSV 12 色相桶加权 + 饱和 / 亮度归一化，按 URL 缓存，换歌平滑过渡，取不到时六色轮稳定回退）驱动强调色 / 焦点色 / 进度色 / 描边 / 两团径向光晕；白色半透明磨砂玻璃侧栏与抽屉（与主页胶囊同款，硬约束）；左右栏收窄到 246dp；视频下方改为无卡片的海报式大字（曲号 + 30sp 超粗歌名 + 4dp 进度线）。
- **STORY:** 用户第一眼看到中央 16:9 KTV 画面和它下方的大歌名，整页色温跟着这首歌走；向左在点歌本式的曲号列表里搜歌、敲键盘，向右按序号挑酷狗歌单，右上切歌 / 伴唱原唱 / 已点，右下扫码；焦点走到哪里，哪里用当前歌曲的强调色点亮。
- **FIRST VIEWPORT:** 左 246dp 白色磨砂「曲号列表 + 7 列键盘」通高面板；中央自适应宽 16:9 视频（accent 描边），上方一排操作胶囊，下方海报式信息区（`No.xxxxx`、30sp 歌名、歌手、进度线、右侧「下一首」）；右 246dp 酷狗歌单面板（序号 01/02…）+ 二维码小卡；背景为封面高斯模糊 + 轻遮罩（底部压暗）+ 左上 / 右下两团 accent 光晕。
- **FORM:** 不再保留任何「三栏等宽卡片墙 + 底部信息卡」的做法；`seed: none (pinned)` — 用户原话「抛弃之前定下的主题基调，重新发挥想象重新设计UI」。impeccable 方向抽取脚本 `concept-seed --scope direction --mode operate` 因 telemetry 提问未获答复而拒绝运行（exit 2，USAGE_QUESTION_FIRST），方向由 assistant 直接定稿并实现。
- **FINISH:** `"unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance"`

Open decisions: 用户是否接受「封面取色」这一世界（第二次否决后的新方向，尚未验收）；impeccable telemetry 开关（Yes / Show me what you'd share first / No, opt out）仍未回答，若回答可用 `impeccable.cmd telemetry on|off` 保存后重跑方向抽取。
