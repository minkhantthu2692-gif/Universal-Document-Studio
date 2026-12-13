package com.universaldocumentstudio.app.spike.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MyanmarTextTest {

    private val myanmar = "\u1019\u103C\u1014\u103A\u1019\u102C" // မြန်မာ
    private val stacked = "\u1000\u1039\u1000" // က္က
    private val letter = "\u1000" // က

    @Test
    fun `myanmar base letter with medial and vowel signs forms one cluster each`() {
        val clusters = MyanmarText.clusters(myanmar)

        assertEquals(listOf(TextCluster(0, 2), TextCluster(2, 4), TextCluster(4, 6)), clusters)
        assertEquals(3, MyanmarText.clusterCount(myanmar))
        assertEquals(6, myanmar.length)
        assertEquals(6, MyanmarText.codePointCount(myanmar))
    }

    @Test
    fun `virama joins the stacked consonant into one cluster`() {
        assertEquals(listOf(TextCluster(0, 3)), MyanmarText.clusters(stacked))
        assertEquals(1, MyanmarText.clusterCount(stacked))
    }

    @Test
    fun `latin combining mark stays with its base`() {
        val decomposed = "e\u0301"

        assertEquals(listOf(TextCluster(0, 2)), MyanmarText.clusters(decomposed))
    }

    @Test
    fun `zero width space starts a new cluster`() {
        val text = "$letter\u200B$letter"

        assertEquals(listOf(TextCluster(0, 1), TextCluster(1, 2), TextCluster(2, 3)), MyanmarText.clusters(text))
        assertEquals(3, MyanmarText.clusterCount(text))
        assertEquals(1, MyanmarText.zeroWidthCount(text))
    }

    @Test
    fun `zero width non joiner attaches to the previous cluster without joining the next`() {
        val text = "$letter\u200C$letter"

        assertEquals(listOf(TextCluster(0, 2), TextCluster(2, 3)), MyanmarText.clusters(text))
        assertEquals(2, MyanmarText.clusterCount(text))
        assertEquals(1, MyanmarText.zeroWidthCount(text))
    }

    @Test
    fun `zero width joiner keeps emoji sequences together`() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"

        assertEquals(1, MyanmarText.clusterCount(family))
        assertEquals(2, MyanmarText.zeroWidthCount(family))
    }

    @Test
    fun `regional indicator pairs form one cluster`() {
        val flag = "\uD83C\uDDF2\uD83C\uDDF2"

        assertEquals(1, MyanmarText.clusterCount(flag))
    }

    @Test
    fun `empty text has no clusters`() {
        assertTrue(MyanmarText.clusters("").isEmpty())
        assertEquals(0, MyanmarText.clusterCount(""))
        assertEquals(0, MyanmarText.zeroWidthCount(""))
    }

    @Test
    fun `cluster snapping moves interior offsets to the surrounding boundaries`() {
        assertEquals(0, MyanmarText.snapToClusterStart(myanmar, 1))
        assertEquals(2, MyanmarText.snapToClusterEnd(myanmar, 1))
        assertEquals(2, MyanmarText.snapToClusterStart(myanmar, 2))
        assertEquals(2, MyanmarText.snapToClusterEnd(myanmar, 2))
        assertEquals(2, MyanmarText.snapToClusterStart(myanmar, 3))
        assertEquals(4, MyanmarText.snapToClusterEnd(myanmar, 3))
        assertEquals(6, MyanmarText.snapToClusterStart(myanmar, 99))
        assertEquals(0, MyanmarText.snapToClusterEnd(myanmar, -4))
    }

    @Test
    fun `selection snapping widens to whole clusters and rejects empty selections`() {
        assertEquals(TextCluster(0, 4), MyanmarText.snapSelection(myanmar, 1, 3))
        assertEquals(TextCluster(2, 4), MyanmarText.snapSelection(myanmar, 3, 2))
        assertEquals(TextCluster(0, 2), MyanmarText.snapSelection(myanmar, 0, 1))
        assertNull(MyanmarText.snapSelection(myanmar, 2, 2))
        assertNull(MyanmarText.snapSelection(myanmar, 4, 4))
    }

    @Test
    fun `script runs separate myanmar from latin and absorb common characters`() {
        val mixed = "$letter abc"
        val runs = MyanmarText.scriptRuns(mixed)

        assertEquals(2, runs.size)
        assertEquals(TextScript.MYANMAR, runs[0].script)
        assertEquals(TextScript.LATIN, runs[1].script)
        assertEquals(0, runs[0].start)
        assertEquals(mixed.length, runs[1].end)
    }

    @Test
    fun `script classification covers myanmar extensions and common characters`() {
        assertEquals(TextScript.MYANMAR, MyanmarText.scriptOf(0x1000))
        assertEquals(TextScript.MYANMAR, MyanmarText.scriptOf(0xAA60))
        assertEquals(TextScript.MYANMAR, MyanmarText.scriptOf(0xA9E0))
        assertEquals(TextScript.LATIN, MyanmarText.scriptOf('A'.code))
        assertEquals(TextScript.COMMON, MyanmarText.scriptOf(' '.code))
        assertEquals(TextScript.OTHER, MyanmarText.scriptOf(0x4E00))
        assertEquals(TextScript.COMMON, MyanmarText.scriptOf(0x200B))
    }

    @Test
    fun `normalization composes the decomposable myanmar letter`() {
        val decomposed = "\u1025\u102E"
        val composed = "\u1026"

        assertEquals(composed, MyanmarText.normalizeNfc(decomposed))
        assertEquals(decomposed, MyanmarText.normalizeNfd(composed))
        assertEquals(1, MyanmarText.normalizeNfc(decomposed).length)
        assertEquals(1, MyanmarText.clusterCount(MyanmarText.normalizeNfc(decomposed)))
    }
}
