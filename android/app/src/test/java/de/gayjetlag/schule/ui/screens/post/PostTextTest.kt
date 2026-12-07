package de.gayjetlag.schule.ui.screens.post

import de.gayjetlag.schule.net.dto.InboxLetter
import de.gayjetlag.schule.net.dto.InboxThread
import de.gayjetlag.schule.net.dto.ThreadInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

// Expected values come from post.js run in Node (de-DE Intl).
class PostTextTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun render(text: String) = linkParts(text).joinToString("") { if (it.url != null) "[${it.url}]" else it.text }

    @Test fun links() {
        assertEquals("Siehe [https://example.org/a?b=1&c=2].", render("Siehe https://example.org/a?b=1&c=2."))
        assertEquals("([http://x.de/test])!", render("(http://x.de/test)!"))
        assertEquals("\"[https://q.de/x]\" und <[https://y.de]>", render("\"https://q.de/x\" und <https://y.de>"))
        assertEquals("kein link http:// hier", render("kein link http:// hier"))
        assertEquals("[https://a.de/(b])", render("https://a.de/(b)"))
        assertEquals("Zeile 1\n[https://a.de]\nZeile 3", render("Zeile 1\nhttps://a.de\nZeile 3"))
        assertEquals(listOf(TextPart("ohne Link")), linkParts("ohne Link"))
        assertEquals(emptyList<TextPart>(), linkParts(""))
    }

    @Test fun times() {
        val now = Instant.parse("2025-12-08T10:00:00Z")
        assertEquals("Mi., 03.12. · 14:05", messageTime("2025-12-03T14:05:00+01:00", now, berlin))
        assertEquals("Mi., 03.12.25 · 14:05", messageTime("2025-12-03T14:05:00+01:00", Instant.parse("2026-01-02T10:00:00Z"), berlin))
        assertEquals("So., 07.12. · 09:00", messageTime("2025-12-07T08:00:00Z", now, berlin))
        assertEquals("", messageTime("", now, berlin))
        assertEquals("", messageTime(null, now, berlin))
        assertEquals("", messageTime("kaputt", now, berlin))
    }

    @Test fun sizes() {
        assertEquals("", fileSize(0))
        assertEquals("512 B", fileSize(512))
        assertEquals("1023 B", fileSize(1023))
        assertEquals("1 KB", fileSize(1024))
        assertEquals("2 KB", fileSize(1536))
        assertEquals("2 MB", fileSize(2096728))
        assertEquals("1 MB", fileSize(1048576))
        assertEquals("1,3 MB", fileSize(1310720))
        assertEquals("1.234,5 MB", fileSize(1294467072))
    }

    @Test fun counter() {
        assertNull(countLabel(0))
        assertNull(countLabel(2499))
        assertEquals("2.500 / 3.000", countLabel(2500))
        assertEquals("3.000 / 3.000", countLabel(3000))
    }

    @Test fun threadTexts() {
        assertEquals("Von Frau A an Klasse 9b", threadMeta(ThreadInfo(sender = "Frau A", recipients = "Klasse 9b")))
        assertEquals("an Klasse 9b", threadMeta(ThreadInfo(recipients = "Klasse 9b")))
        assertEquals("", threadMeta(ThreadInfo()))
        assertEquals("Klasse 9b", sendTo(ThreadInfo(sender = "Frau A", recipients = "Klasse 9b")))
        assertEquals("Frau A", sendTo(ThreadInfo(sender = "Frau A")))
        assertEquals("Frau A · Hallo", threadSub(InboxThread(sender = "Frau A", preview = "Hallo")))
        assertEquals("Frau A", threadSub(InboxThread(sender = "Frau A")))
        assertEquals("/thread/12%20a/file/34/x_y-1", filePath("12 a", "34", "x_y-1"))
    }

    @Test fun letterTexts() {
        val letter = InboxLetter(sender = "Schulleitung", sent_at = "2026-12-07T09:30:00+01:00", deadline = "2026-12-14")
        assertEquals("Schulleitung · Mo 07.12.", letterMeta(letter))
        assertEquals("Antwort bis Mo 14.12.", letterDeadline(letter))
        assertNull(letterDeadline(letter.copy(deadline = "")))
        assertNull(letterDeadline(letter.copy(deadline = null)))
        assertEquals("Schulleitung", letterMeta(letter.copy(sent_at = "")))
        assertEquals(
            5,
            unreadTotal(
                listOf(InboxThread(unread = 2), InboxThread(unread = 1), InboxThread()),
                listOf(InboxLetter(unread = true), InboxLetter(unread = true), InboxLetter()),
            ),
        )
    }
}
