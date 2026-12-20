package com.kusic.app.core.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackParsingTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Test
    fun parsesCloudSearchSongAndVipFlag() {
        val obj = json.parseToJsonElement(
            """{"id":66842,"name":"十年","ar":[{"name":"陈奕迅"},{"name":"另一位"}],"al":{"id":99,"name":"专辑","picUrl":"http://p1.music.126.net/a.jpg"},"dt":205423,"fee":1}"""
        ).jsonObject
        val track = parseTrack(obj)
        assertEquals(66842L, track.id)
        assertEquals("十年", track.name)
        assertEquals("陈奕迅 / 另一位", track.artists)
        assertEquals(99L, track.albumId)
        assertEquals("专辑", track.albumName)
        assertEquals("https://p1.music.126.net/a.jpg", track.coverUrl)
        assertEquals(205423L, track.durationMs)
        assertEquals(1, track.fee)
        assertTrue(track.isVip)
    }

    @Test
    fun parsesLegacySearchSongAndFeeEightIsVip() {
        val obj = json.parseToJsonElement(
            """{"id":2,"name":"legacy","artists":[{"name":"A"}],"album":{"id":3,"name":"B","picUrl":""},"duration":1000,"fee":8}"""
        ).jsonObject
        val track = parseTrack(obj)
        assertEquals("A", track.artists)
        assertEquals("B", track.albumName)
        assertEquals(1000L, track.durationMs)
        assertEquals(8, track.fee)
        assertTrue(track.isVip)
    }

    @Test
    fun feeZeroIsNotVip() {
        val obj = json.parseToJsonElement(
            """{"id":3,"name":"free","ar":[],"fee":0}"""
        ).jsonObject
        val track = parseTrack(obj)
        assertEquals(0, track.fee)
        assertFalse(track.isVip)
        assertEquals("", track.artists)
    }
}
