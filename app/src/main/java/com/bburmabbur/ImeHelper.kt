package com.bburmabbur

import org.json.JSONArray
import kotlin.random.Random

object ImeHelper {
    private val codePoints = (0xA000..0xA48C).toList()
    private val yiChars = codePoints.map { String(Character.toChars(it)) }

    fun isYi(ch: String): Boolean {
        if (ch.isEmpty()) return false
        val cp = ch.codePointAt(0)
        return cp in 0xA000..0xA48C
    }

    fun extractYi(text: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (cp in 0xA000..0xA48C) sb.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return sb.toString()
    }

    fun randomPhrases(n: Int = 40, minLen: Int = 2, maxLen: Int = 6): MutableList<String> {
        val list = mutableListOf<String>()
        repeat(n) {
            val len = Random.nextInt(minLen, maxLen + 1)
            list.add((1..len).joinToString("") { yiChars.random() })
        }
        return list
    }

    fun parseTxtCorpus(text: String): List<String> {
        return text.lineSequence()
            .map { extractYi(it.trim()) }
            .filter { it.isNotEmpty() }
            .toList()
    }

    fun countComplete(drawings: Map<String, List<JSONArray>>): Int {
        var n = 0
        for (cp in codePoints) {
            val hex = String.format("%04X", cp)
            val list = drawings[hex] ?: continue
            if (list.any { it.length() > 0 }) n++
        }
        return n
    }

    fun isUnlocked(drawings: Map<String, List<JSONArray>>): Boolean =
        countComplete(drawings) >= 1165

    fun suggestMore(drawings: Map<String, List<JSONArray>>, limit: Int = 15): List<String> {
        val zero = mutableListOf<String>()
        val one = mutableListOf<String>()
        for (cp in codePoints) {
            val hex = String.format("%04X", cp)
            val list = drawings[hex] ?: emptyList()
            val nonempty = list.count { it.length() > 0 }
            val ch = String(Character.toChars(cp))
            when (nonempty) {
                0 -> zero.add(ch)
                1 -> one.add(ch)
            }
        }
        return (zero + one).take(limit)
    }

    fun matchChar(
        strokes: List<YiStroke>,
        drawings: Map<String, List<JSONArray>>,
        candidate: String? = null
    ): Pair<String, Float> {
        val pool = if (candidate != null) listOf(candidate) else yiChars
        var bestCh = "?"
        var bestSim = 0f
        for (ch in pool) {
            val hex = String.format("%04X", ch.codePointAt(0))
            val list = drawings[hex] ?: continue
            for (arr in list) {
                if (arr.length() == 0) continue
                val sample = (0 until arr.length()).map { YiStroke.fromJson(arr.getJSONObject(it)) }
                val sim = DataExporter.strokesSimilarity(strokes, sample)
                if (sim > bestSim) {
                    bestSim = sim
                    bestCh = ch
                }
            }
        }
        return bestCh to bestSim
    }
}
