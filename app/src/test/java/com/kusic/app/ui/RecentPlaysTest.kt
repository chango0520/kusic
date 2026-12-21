package com.kusic.app.ui
import com.kusic.app.data.recentFirst
import com.kusic.app.model.Track
import org.junit.Assert.*
import org.junit.Test
class RecentPlaysTest {
    @Test fun boundedNewestFirstById() {
        val old = (1L..30L).map { Track(it,"song","artist") }
        val updated = recentFirst(old,old.last().copy(name="new"))
        assertEquals(30,updated.size)
        assertEquals("new",updated.first().name)
        assertEquals(30,updated.distinctBy { it.id }.size)
        assertEquals(30,recentFirst(old,Track(31L,"more","artist")).size)
    }
}
