package com.baris.screenshotvault

import com.baris.screenshotvault.core.share.Inbox
import org.junit.Assert.assertEquals
import org.junit.Test

class InboxTest {
    private val own = "com.baris.screenshotvault"

    @Test
    fun imagesOfOtherAppsAreTaken() {
        val given = listOf("content://media/external/images/media/12", "content://com.whatsapp.provider.media/item/7", "content://media/external/images/media/12")
        assertEquals(given.distinct(), Inbox.accepted(given, own))
        assertEquals(Inbox.MOST, Inbox.accepted(List(2_000) { "content://media/$it" }, own).size)
    }

    /** This app can open its own files, so whoever shares must not be able to point it at them. */
    @Test
    fun nothingLeadsIntoTheAppsOwnFiles() {
        listOf(
            "file:///data/data/com.baris.screenshotvault/databases/vault.db", "/data/data/com.baris.screenshotvault/databases/vault.db",
            "content://com.baris.screenshotvault.files/outbox/a.png", "content://0@com.baris.screenshotvault.files/outbox/a.png",
            "content://com.baris.screenshotvault/x", "content://", "content:///x", "http://example.com/a.png", "",
        ).forEach { assertEquals(it, emptyList<String>(), Inbox.accepted(listOf(it), own)) }
        assertEquals(1, Inbox.accepted(listOf("content://com.baris.screenshotvaulted/x"), own).size)
    }
}
