package com.verto.ui.tasks

import kotlin.test.Test
import kotlin.test.assertEquals

class NoteLinksTest {

    private fun links(text: String) = linkRanges(text).map { text.substring(it) }

    @Test
    fun findsHttpAndHttpsLinks() {
        assertEquals(
            listOf("https://maps.app/x?q=1", "http://a.b/c"),
            links("endereço https://maps.app/x?q=1 e http://a.b/c"),
        )
    }

    @Test
    fun trailingPunctuation_staysOutOfTheLink() {
        assertEquals(listOf("https://site.com/a"), links("vê em https://site.com/a."))
        assertEquals(listOf("https://site.com/a"), links("(https://site.com/a)"))
        assertEquals(listOf("https://site.com"), links("https://site.com, depois"))
    }

    @Test
    fun plainText_hasNoLinks() {
        assertEquals(emptyList(), links("levar toalha, www sem esquema, http: nada"))
    }
}
