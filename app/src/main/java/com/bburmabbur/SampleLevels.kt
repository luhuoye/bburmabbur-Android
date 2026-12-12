package com.bburmabbur

object SampleLevels {
    data class Level(val key: String, val emoji: String, val name: String, val color: Int, val lo: Int, val hi: Int?)

    val LEVELS = listOf(
        Level("zero", "⚫", "灰色", 0xFF8C8C8C.toInt(), 0, 0),
        Level("red", "🔴", "红色", 0xFFFF4D4F.toInt(), 1, 9),
        Level("orange", "🟡", "橙黄", 0xFFFAAD14.toInt(), 10, 29),
        Level("green", "🟢", "绿色", 0xFF52C41A.toInt(), 30, 49),
        Level("blue", "🔵", "蓝色", 0xFF1890FF.toInt(), 50, 99),
        Level("purple", "🟣", "紫色", 0xFF722ED1.toInt(), 100, null),
    )

    fun forCount(n: Int): Level {
        val c = n.coerceAtLeast(0)
        for (lv in LEVELS) {
            if (lv.hi == null) {
                if (c >= lv.lo) return lv
            } else if (c in lv.lo..lv.hi) return lv
        }
        return LEVELS[0]
    }

    fun label(lv: Level): String = when {
        lv.hi == null -> "${lv.emoji}≥${lv.lo}"
        lv.lo == 0 -> "${lv.emoji}0份"
        else -> "${lv.emoji}${lv.lo}-${lv.hi}"
    }
}
