package vad.dashing.tbox.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneBookLookupTest {
    private val book = listOf(
        PhoneContact("Ivan Petrov", "100"),
        PhoneContact("Ivan Petrov", "101"),
        PhoneContact("Petr Ivanov", "102"),
        PhoneContact("Ёлка", "103"),
        PhoneContact("Anna-Maria", "104"),
        PhoneContact("", "105"),
        PhoneContact("Ivan Petrov", "100"),
    )

    @Test
    fun normalize_foldsYoAndPunctuation() {
        assertEquals("елка", PhoneBookLookup.normalize("  Ёлка! "))
        assertEquals("anna maria", PhoneBookLookup.normalize("Anna-Maria"))
    }

    @Test
    fun search_ranksExactThenWordsThenPrefixThenContains() {
        val exact = PhoneBookLookup.search(book, "ivan petrov", 10)
        assertEquals("exact", exact.first.first().match)
        assertEquals(2, exact.second)

        val words = PhoneBookLookup.search(book, "petrov ivan", 10)
        assertTrue(words.first.any { it.match == "words" || it.match == "exact" })
        assertEquals("words", words.first.first { it.number == "100" }.match)

        val prefix = PhoneBookLookup.search(book, "iv pe", 10)
        assertTrue(prefix.first.any { it.match == "prefix" })

        val contains = PhoneBookLookup.search(book, "van", 10)
        assertTrue(contains.first.any { it.match == "contains" })
    }

    @Test
    fun search_skipsEmptyNamesAndHonorsLimit() {
        val result = PhoneBookLookup.search(book, "ivan", 1)
        assertEquals(1, result.first.size)
        assertTrue(result.second >= 1)
        assertFalse(result.first.any { it.name.isEmpty() })
    }

    @Test
    fun models_toStringHidesPersonalData() {
        val contact = PhoneContact("Secret Name", "79990001122")
        val call = PhoneCallLogEntry("Secret Name", "79990001122", 1, 1L)
        val match = PhoneLookupMatch("Secret Name", "79990001122", "exact")
        val request = PhoneLookupRequest("Secret Name", 5)
        listOf(contact.toString(), call.toString(), match.toString(), request.toString()).forEach { text ->
            assertFalse(text.contains("Secret"))
            assertFalse(text.contains("7999"))
        }
    }
}
