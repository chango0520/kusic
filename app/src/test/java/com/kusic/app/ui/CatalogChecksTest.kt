package com.kusic.app.ui

import com.kusic.app.data.summarizeCatalog
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class CatalogChecksTest {
    private fun check(raw:String, albums:Boolean=false) = summarizeCatalog(Json.parseToJsonElement(raw).jsonObject, albums)
    @Test fun distinguishEmptyAndUnauthenticated() {
        assertTrue(check("""{"code":301}""").contains("重新登录"))
        assertTrue(check("""{"code":200,"data":[]}""").contains("0 条"))
    }
    @Test fun intelligenceReturnsIdsOrNestedDetails() {
        val result=check("""{"code":200,"data":[{"id":12345},{"songInfo":{"id":23456,"name":"private","ar":[{}],"al":{}}}]}""")
        assertTrue(result.contains("有效 ID 2"))
        assertTrue(result.contains("详情齐全 1"))
        assertFalse(result.contains("private"))
        assertFalse(result.contains("12345"))
    }
    @Test fun albumFields() {
        assertTrue(check("""{"code":200,"data":[{"id":1,"name":"A","picUrl":"B","artists":[{}]}]}""",true).contains("详情齐全 1"))
    }
}
