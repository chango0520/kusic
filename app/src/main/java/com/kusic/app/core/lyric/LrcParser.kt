package com.kusic.app.core.lyric

import com.kusic.app.model.LyricLine

object LrcParser {

    private val TIME_TAG = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parse(lrc: String?, tlyric: String?): List<LyricLine> {
        val mainList = parseSingle(lrc, isTranslation = false)
        if (mainList.isEmpty()) return emptyList()
        val transList = parseSingle(tlyric, isTranslation = true)
        if (transList.isEmpty()) return mainList

        var tIdx = 0
        return mainList.map { m ->
            while (tIdx < transList.size && transList[tIdx].timeMs < m.timeMs - 400L) {
                tIdx++
            }
            var bestIndex = -1
            var bestDiff = Long.MAX_VALUE
            var j = tIdx
            while (j < transList.size && transList[j].timeMs <= m.timeMs + 400L) {
                val diff = kotlin.math.abs(transList[j].timeMs - m.timeMs)
                if (diff < bestDiff) {
                    bestDiff = diff
                    bestIndex = j
                }
                j++
            }
            if (bestIndex >= 0) {
                m.copy(translation = transList[bestIndex].text)
            } else {
                m
            }
        }
    }

    fun parseSingle(raw: String?, isTranslation: Boolean): List<LyricLine> {
        if (raw.isNullOrBlank()) return emptyList()
        val result = mutableListOf<LyricLine>()
        for (line in raw.lines()) {
            if (line.isBlank()) continue
            val matches = TIME_TAG.findAll(line).toList()
            if (matches.isEmpty()) continue
            val text = line.replace(TIME_TAG, "").trim()
            if (text.isEmpty()) continue
            if (isTranslation && (text == "//" || text == "/")) continue
            for (match in matches) {
                val min = match.groupValues[1].toLong()
                val sec = match.groupValues[2].toLong()
                val frac = match.groupValues[3]
                val ms = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLong() * 100L
                    2 -> frac.toLong() * 10L
                    else -> frac.take(3).toLong()
                }
                result.add(
                    LyricLine(
                        timeMs = min * 60_000L + sec * 1000L + ms,
                        text = text
                    )
                )
            }
        }
        return result.sortedBy { it.timeMs }
    }
}
