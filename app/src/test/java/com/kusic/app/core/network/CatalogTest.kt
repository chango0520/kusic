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

    @Test fun heartCandidatesPreserveRecommendedFlag() {
        val rows = Json.parseToJsonElement(
            """[{"recommended":true,"songInfo":{"id":10,"name":"New","ar":[{"id":1,"name":"A"}]}},{"recommended":false,"songInfo":{"id":11,"name":"Fav","ar":[{"id":2,"name":"B"}]}}]"""
        ).jsonArray
        val list = rows.heartCandidates()
        assertEquals(2, list.size)
        assertTrue(list[0].recommended)
        assertEquals(10L, list[0].track.id)
        assertFalse(list[1].recommended)
        assertEquals(11L, list[1].track.id)
    }

    @Test fun personalizedNewSongsFallbackToOuterCover() {
        val rows = Json.parseToJsonElement(
            """[{"picUrl":"http://example.com/outer.jpg","song":{"id":5,"name":"Song","artists":[{"id":1,"name":"Singer"}],"album":{"id":2,"name":"Alb"},"duration":180000}}]"""
        ).jsonArray
        val song = rows.personalizedNewSongs().single()
        assertEquals(5L, song.id)
        assertEquals("https://example.com/outer.jpg", song.coverUrl)
        assertEquals(180000L, song.durationMs)
    }

    @Test fun parseSuggestionExtractsEntitiesAndExcludesExactQueryKeyword() {
        val root = Json.parseToJsonElement(
            """{"code":200,"result":{"artists":[{"id":6452,"name":"周杰伦","picUrl":"http://a.jpg"}],"albums":[{"id":10,"name":"叶惠美","artist":{"id":6452,"name":"周杰伦"}}],"songs":[{"id":20,"name":"晴天","artists":[{"id":6452,"name":"周杰伦"}],"album":{"id":10,"name":"叶惠美"}}]}}"""
        ).jsonObject
        val suggestion = root.parseSuggestion("周杰伦")
        assertEquals(1, suggestion.artists.size)
        assertEquals(1, suggestion.albums.size)
        assertEquals(1, suggestion.songs.size)
        assertFalse(suggestion.keywords.contains("周杰伦"))
        assertEquals(listOf("晴天", "叶惠美"), suggestion.keywords)
    }
}
