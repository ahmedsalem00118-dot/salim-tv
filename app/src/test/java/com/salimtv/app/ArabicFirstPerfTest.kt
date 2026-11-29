package com.salimtv.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.13.1 hotfix guard: the whole-catalog "الكل" sort must stay fast.
 *  In 2.13 isArabic compiled a Regex on every call; sorting 16k movies took
 *  seconds on the main thread and the system killed the app. */
class ArabicFirstPerfTest {

    private fun fakeCatalog(n: Int): List<Item> = (1..n).map { i ->
        val arabic = i % 3 != 0
        Item(
            kind = "vod",
            id = "id-$i",
            name = if (arabic) "فيلم عربي رقم $i" else "Some English Movie $i",
            icon = null,
            cat = "cat-${i % 40}"
        )
    }

    @Test
    fun arabicFirstSort16kItemsIsFast() {
        val list = fakeCatalog(16000)
        val t0 = System.nanoTime()
        val sorted = arabicFirst(list) { it.name }
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("arabicFirst over 16000 items took ${ms}ms")
        assertTrue("sort took ${ms}ms, must stay under 1500ms even on slow CI", ms < 1500)
    }

    @Test
    fun arabicFirstKeepsArabicFirst() {
        val sorted = arabicFirst(fakeCatalog(300)) { it.name }
        val firstLatin = sorted.indexOfFirst { !isArabic(it.name) }
        val lastArabic = sorted.indexOfLast { isArabic(it.name) }
        assertTrue(firstLatin == -1 || lastArabic < firstLatin)
        assertEquals(300, sorted.size)
    }
}
