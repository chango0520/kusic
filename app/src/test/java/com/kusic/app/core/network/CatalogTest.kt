package com.kusic.app.core.network

import com.kusic.app.model.Track
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
    @Test fun cachedLegacyTrackHasNoInventedArtists() {
        val old = Json.decodeFromString<Track>("""{"id":1,"name":"a","artists":"b"}""")
        assertTrue(old.artistRefs.isEmpty())
    }
    @Test fun nestedRecommendationsUseSongIdAndKeepDistinctArtists() {
        val rows = Json.parseToJsonElement("""[{"id":44,"songInfo":{"id":2,"name":"A","ar":[{"name":"B","id":6},{"name":"B","id":7}]}},{"id":2,"name":"A"},{"id":3}]""").jsonArray
        val song = rows.tracks().single()
        assertEquals(2L,song.id)
        assertEquals(listOf(6L,7L),song.artistRefs.map { it.id })
    }
    @Test fun collectionTimeIsNotReleaseYear() {
        val album = Json.parseToJsonElement("""{"id":2,"name":"A","subTime":1234567890000,"artist":{"id":1,"name":"B"}}""").jsonObject.card()!!
        assertEquals("B",album.subtitle)
    }
}
