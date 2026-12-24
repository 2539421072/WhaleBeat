package com.whalebeat.tv.data

/**
 * 播放音质档位。
 *
 * [candidates] 是按「从高到低」排好的接口 quality 参数链：请求时从第一档开始拿，
 * 拿不到播放地址就自动往下降，直到成功为止——这就是「高档拿不到自动降档」。
 *
 * 参数取值来自酷狗 tracker / v5 接口的 quality 字段：
 * `viper_clear`（蝰蛇超清）、`hires`、`flac`、`high`（无损）、`320`、`128`。
 * 母带（`viper_tape`）接口返回的是需要转码的流，本项目没有转码能力，所以没有放进「最高优先」。
 */
enum class AudioQuality(
    val key: String,
    val label: String,
    val candidates: List<String>,
) {
    Best("best", "最高优先", listOf("viper_clear", "hires", "flac", "high", "320", "128")),
    HiRes("hires", "Hi-Res", listOf("hires", "viper_clear", "flac", "320", "128")),
    Lossless("lossless", "无损优先", listOf("flac", "high", "320", "128")),
    Q320("320", "320", listOf("320", "128")),
    Q128("128", "128", listOf("128")),
    ;

    companion object {
        /** 默认档位：无损优先。 */
        val DEFAULT: AudioQuality = Lossless

        fun fromKey(key: String?): AudioQuality =
            values().firstOrNull { it.key == key } ?: DEFAULT
    }
}
