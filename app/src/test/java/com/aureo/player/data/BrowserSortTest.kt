package com.aureo.player.data

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.Mockito

class BrowserSortTest {

    // Uri is irrelevant to sorting; a mock provides a non-null instance the comparator ignores.
    private val uri: Uri = Mockito.mock(Uri::class.java)

    private fun dir(name: String, modified: Long) =
        BrowserEntry(name, uri, isDirectory = true, lastModified = modified)

    private fun file(name: String, modified: Long) =
        BrowserEntry(name, uri, isDirectory = false, extension = "flac", lastModified = modified)

    private val entries = listOf(
        file("banana.flac", modified = 300),
        dir("Zulu", modified = 100),
        file("apple.flac", modified = 200),
        dir("alpha", modified = 400),
    )

    private fun sortedNames(order: SortOrder) =
        entries.sortedWith(comparatorFor(order)).map { it.name }

    @Test
    fun `name ascending puts folders first then files, case-insensitive`() {
        assertEquals(listOf("alpha", "Zulu", "apple.flac", "banana.flac"), sortedNames(SortOrder.NAME_ASC))
    }

    @Test
    fun `name descending reverses within folders and files but keeps folders first`() {
        assertEquals(listOf("Zulu", "alpha", "banana.flac", "apple.flac"), sortedNames(SortOrder.NAME_DESC))
    }

    @Test
    fun `date newest first, folders still before files`() {
        // folders by modified desc: alpha(400) > Zulu(100); files: banana(300) > apple(200)
        assertEquals(listOf("alpha", "Zulu", "banana.flac", "apple.flac"), sortedNames(SortOrder.DATE_NEW))
    }

    @Test
    fun `date oldest first`() {
        // folders by modified asc: Zulu(100) < alpha(400); files: apple(200) < banana(300)
        assertEquals(listOf("Zulu", "alpha", "apple.flac", "banana.flac"), sortedNames(SortOrder.DATE_OLD))
    }
}
