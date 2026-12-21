package com.kusic.app.player

import org.junit.Assert.*
import org.junit.Test
import com.kusic.app.model.Track

class HeartQueueTest {
    private fun song(i:Int) = Track(i.toLong(),"Song $i","Artist")
    @Test fun noNewSongsPreservesQueue() {
        val old = (1..4).map(::song)
        assertSame(old,extendHeartQueue(old,3,old))
        assertSame(old,extendHeartQueue(old,2,emptyList()))
    }
    @Test fun trimsHistoryButKeepsCursorAndOrder() {
        val old=(1..148).map(::song)
        val result=extendHeartQueue(old,146,(147..500).map(::song))
        assertEquals(old[146],result[32])
        assertEquals(song(148),result[33])
        assertEquals(song(149),result[34])
        assertEquals(300,result.size)
        assertEquals(result.size,result.distinctBy { it.id }.size)
    }
}
