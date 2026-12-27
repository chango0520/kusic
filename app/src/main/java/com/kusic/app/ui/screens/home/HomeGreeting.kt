package com.kusic.app.ui.screens.home

import java.time.LocalDateTime

internal data class HomeGreeting(val title: String, val prompt: String)

internal fun homeGreeting(now: LocalDateTime, nickname: String?): HomeGreeting {
    val (hello, prompts) = when (now.hour) {
        in 5..10 -> "早上好" to listOf("今天想听点什么？", "用哪首歌开启今天？", "来点轻快的，醒醒神？")
        in 11..13 -> "中午好" to listOf("歇一会儿，听首歌吧。", "午休想听点什么？", "给自己留一首歌的时间。")
        in 14..17 -> "下午好" to listOf("来首歌，换个心情？", "今天想听点什么？", "要不要听点没听过的？")
        in 18..22 -> "晚上好" to listOf("今晚想听点什么？", "忙了一天，听点喜欢的吧。", "哪首歌最像今天的心情？")
        else -> "夜深了" to listOf("听首轻柔的歌吧。", "想听哪首歌说晚安？", "把音量调小一点，慢慢听。")
    }
    val name = nickname?.trim().orEmpty()
    val index = Math.floorMod(now.toLocalDate().toEpochDay() + now.hour, prompts.size.toLong()).toInt()
    return HomeGreeting(if (name.isEmpty()) hello else "$hello，$name", prompts[index])
}
