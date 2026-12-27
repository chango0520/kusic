package com.kusic.app.ui

import com.kusic.app.data.AppTheme
import com.kusic.app.ui.screens.home.homeGreeting
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HomeAppearanceTest {
    private val morning = LocalDateTime.of(2026, 1, 1, 8, 0)

    @Test fun nicknameIsOptionalAndTrimmed() {
        assertEquals("早上好，小云", homeGreeting(morning, " 小云 ").title)
        assertEquals("早上好", homeGreeting(morning, " ").title)
        assertEquals("早上好", homeGreeting(morning, null).title)
    }

    @Test fun promptsStayStableWithinHourAndRotateAcrossDays() {
        val prompt = homeGreeting(morning, null).prompt
        assertEquals(prompt, homeGreeting(morning.plusMinutes(59), "小云").prompt)
        assertNotEquals(prompt, homeGreeting(morning.plusDays(1), null).prompt)
    }

    @Test fun timeOfDayBoundaries() {
        val expected = mapOf(0 to "夜深了", 5 to "早上好", 11 to "中午好", 14 to "下午好", 18 to "晚上好", 23 to "夜深了")
        expected.forEach { (hour, title) -> assertEquals(title, homeGreeting(morning.withHour(hour), null).title) }
    }

    @Test fun dynamicColorRequiresAndroid12() {
        assertEquals(listOf(AppTheme.ROSE, AppTheme.BLUE), AppTheme.available(30))
        assertEquals(AppTheme.entries, AppTheme.available(31))
    }
}
