package de.gayjetlag.schule.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatTest {
    @Test fun decimals() {
        assertEquals("–", decimal(null))
        assertEquals("1,50", decimal(1.5))
        assertEquals("2,3", decimal(2.25, 1))
        assertEquals("3", decimal(3, 0))
        // toFixed works on the binary value: 1.005 is 1.00499999...
        assertEquals("1,00", decimal(1.005))
    }

    @Test fun plurals() {
        assertEquals("1 Stunde", plural(1, "Stunde", "Stunden"))
        assertEquals("0 Stunden", plural(0, "Stunde", "Stunden"))
        assertEquals("3 Stunden", plural(3, "Stunde", "Stunden"))
    }

    @Test fun placeholder() {
        assertTrue(isNoLessonPlaceholder("kein Unterricht"))
        assertTrue(isNoLessonPlaceholder("  Kein   Unterricht (Klausur)"))
        assertFalse(isNoLessonPlaceholder("keine Unterrichtsstunde"))
        assertFalse(isNoLessonPlaceholder("Mathe"))
        assertFalse(isNoLessonPlaceholder(null))
    }

    @Test fun queries() {
        assertEquals("", query("a" to null, "b" to ""))
        assertEquals("?name=a+b.pdf&draft=0", query("name" to "a b.pdf", "draft" to 0))
        assertEquals("?q=%C3%A4%26x", query("q" to "ä&x"))
    }

    @Test fun greetings() {
        assertEquals("Guten Morgen.", greeting(6))
        assertEquals("Hallo.", greeting(11))
        assertEquals("Hallo.", greeting(17))
        assertEquals("Guten Abend.", greeting(18))
    }

    @Test fun stateLabels() {
        assertEquals("Entfall" to "red", STATE_LABEL["cancelled"])
        assertEquals("Zusätzlich" to "blue", STATE_LABEL["extra"])
        assertEquals(9, STATE_LABEL.size)
    }
}
