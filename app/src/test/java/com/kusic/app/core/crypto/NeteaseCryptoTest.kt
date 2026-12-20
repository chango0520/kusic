package com.kusic.app.core.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NeteaseCryptoTest {

    @Test
    fun weapiReturnsValidParamsAndEncSecKey() {
        val result = NeteaseCrypto.encryptWeApi("""{"s":"test","type":1}""")
        val params = result.getValue("params")
        val encSecKey = result.getValue("encSecKey")
        assertTrue(params.isNotEmpty())
        assertEquals(256, encSecKey.length)
        assertTrue(encSecKey.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun weapiIsRandomized() {
        val a = NeteaseCrypto.encryptWeApi("""{"s":"test"}""")
        val b = NeteaseCrypto.encryptWeApi("""{"s":"test"}""")
        assertNotEquals(a.getValue("params"), b.getValue("params"))
        assertNotEquals(a.getValue("encSecKey"), b.getValue("encSecKey"))
    }

    @Test
    fun aesCbcMatchesKnownVector() {
        val out = NeteaseCrypto.aesCbcEncryptBase64(
            "hello".toByteArray(Charsets.UTF_8),
            "0CoJUm6Qyw8W8jud".toByteArray(Charsets.UTF_8)
        )
        assertEquals("+J9Q3vLzLGFuqlWFQh3T3A==", out)
    }

    @Test
    fun eapiMatchesKnownVectorAndUsesUppercaseHex() {
        val params = NeteaseCrypto.encryptEApi(
            "/api/cloudsearch/pc",
            """{"s":"test","type":1,"limit":1,"offset":0,"total":true}"""
        ).getValue("params")
        assertEquals(
            "2B5D64177AA6460FBAA3DCB1285E28954BBB4F7556E09B0FB25750F12398BB50699B9E0C5AB14A9C135E3FB6947F787F43D51C5366462117E9B221E851D77D620EBF383D8F8FCDAE42D2D519CEDCF5D9C1B5F865E0C0F565830D262C482C2C74CFD22B7BAFF256FA48DB5A462FE7E3C256800DF344ACBC79DB9BB5A9B660815E38322BC312DA1E97314C2631089A1889",
            params
        )
        assertTrue(params.all { it in '0'..'9' || it in 'A'..'F' })
    }
}
