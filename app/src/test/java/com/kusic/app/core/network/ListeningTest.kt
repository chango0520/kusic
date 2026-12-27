package com.kusic.app.core.network

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ListeningTest {
    @Test fun startAndFinishAreDifferentEvents() {
        val start = playbackLog(42, 123, null)
        assertEquals("startplay", start.getValue("action").jsonPrimitive.content)
        val data = start.getValue("json").jsonObject
        assertEquals("id=123", data.getValue("content").jsonPrimitive.content)
        assertFalse("time" in data)
        val play = playbackLog(42, 0, 31)
        assertEquals("play", play.getValue("action").jsonPrimitive.content)
        val body = play.getValue("json").jsonObject
        assertEquals(31, body.getValue("time").jsonPrimitive.int)
        assertEquals(42, body.getValue("id").jsonPrimitive.int)
        assertEquals("", body.getValue("sourceId").jsonPrimitive.content)
    }

    @Test fun recentUsesNestedSongsAndKeepsMostRecentOccurrence() {
        val root = Json.parseToJsonElement("""{"data":{"list":[
            {"id":123,"data":{"id":2,"name":"first"}}, {"data":null}, {},
            {"data":{"id":3,"name":"second"}}, {"data":{"id":2,"name":"duplicate"}},
            {"data":{"id":0,"name":"invalid"}}]}}""").jsonObject
        assertEquals(listOf("first", "second"), root.recentTracks().map { it.name })
    }

    @Test fun unknownSubscriptionDoesNotMeanUnsubscribed() {
        assertNull(buildJsonObject {}.subscription())
        assertNull(buildJsonObject { put("isSub", -1) }.subscription())
        assertEquals(true, buildJsonObject { put("isSub", true) }.subscription())
        assertEquals(false, buildJsonObject { put("isSub", 0) }.subscription())
    }
}
