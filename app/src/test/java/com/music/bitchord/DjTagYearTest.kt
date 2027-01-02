package com.music.bitchord

import com.music.bitchord.dj.yearFromTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The year rule the DJ's decade sets stand on.
 *
 * A tag is trusted only when it is four digits that make a year a decade set could mean. A guessed
 * year is worse than no year: a decade set built on one puts the wrong songs in it and never says so.
 * Pure JVM, no Android, because the rule is the whole point and it should be provable without a phone.
 */
class DjTagYearTest {

    @Test
    fun `a four digit year is taken as it stands`() {
        assertEquals(2021, yearFromTag("2021"))
        assertEquals(1994, yearFromTag("1994"))
    }

    @Test
    fun `a full date yields its year`() {
        assertEquals(2021, yearFromTag("2021-03-04"))
        assertEquals(2007, yearFromTag(" 2007 "))
    }

    @Test
    fun `nonsense yields nothing rather than a guess`() {
        assertNull(yearFromTag(null))
        assertNull(yearFromTag(""))
        assertNull(yearFromTag("0"))
        assertNull(yearFromTag("abcd"))
        assertNull(yearFromTag("1899"))
        assertNull(yearFromTag("3000"))
    }
}
