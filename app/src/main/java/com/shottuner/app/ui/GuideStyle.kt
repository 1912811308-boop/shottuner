package com.shottuner.app.ui

/**
 * 取景参考线样式（v1.4.0）。
 *
 * 持久化存 `name`（`shottuner_prefs` 的 `guide_style`），所以**不要改枚举名**——
 * 改了等于把老用户的设置重置回默认。文案见 [label]。
 */
enum class GuideStyle(val label: String) {
    THIRDS("三分"),
    GOLDEN("黄金分割"),
    DIAGONAL("对角线"),
    CENTER("中心十字");

    companion object {
        /** 解析持久化字符串；不认识（旧版本/手改）一律回三分，不抛异常 */
        fun parse(raw: String?): GuideStyle = values().firstOrNull { it.name == raw } ?: THIRDS
    }
}
