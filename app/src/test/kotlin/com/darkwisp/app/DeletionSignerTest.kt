package com.darkwisp.app

import com.darkwisp.app.nostr.Nip19
import com.darkwisp.app.nostr.NostrUriData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A retracted quoted note has to be told apart from one that was simply never
 * found, and from one a stranger claimed to retract.
 *
 * NIP-09 lets only the author retract their own event, so a kind-5 counts
 * only when its signer matches the target's author. The author is known from
 * the `nevent`'s own hint, which the content parser previously discarded.
 */
class DeletionSignerTest {

    private val target = "aa".repeat(32)
    private val owner = "bb".repeat(32)
    private val stranger = "cc".repeat(32)

    @Test
    fun `nevent carries its author hint through decoding`() {
        val encoded = Nip19.neventEncode(
            eventId = ByteArray(32) { 0x11 },
            relays = listOf("wss://relay.example"),
            author = ByteArray(32) { 0x22 }
        )
        val decoded = Nip19.decodeNostrUri(encoded)
        assertTrue(decoded is NostrUriData.NoteRef)
        val ref = decoded as NostrUriData.NoteRef
        assertEquals("22".repeat(32), ref.author)
        assertEquals(listOf("wss://relay.example"), ref.relays)
    }

    @Test
    fun `signer map credits only the pubkey that signed`() {
        val repo = InMemorySigners()
        repo.recordSigner(target, stranger)
        assertFalse(repo.isDeletedBy(target, owner))
        assertTrue(repo.isDeletedBy(target, stranger))
    }

    @Test
    fun `unknown author is never treated as deleted`() {
        val repo = InMemorySigners()
        repo.recordSigner(target, owner)
        assertFalse(repo.isDeletedBy(target, null))
    }

    /**
     * Mirrors `DeletedEventsRepository`'s signer map without the Android
     * Context that class needs, so the rule itself is testable on the JVM.
     */
    private class InMemorySigners {
        private val signers = HashMap<String, MutableSet<String>>()
        fun recordSigner(eventId: String, signer: String) {
            signers.getOrPut(eventId) { HashSet() }.add(signer)
        }
        fun isDeletedBy(eventId: String, author: String?): Boolean {
            if (author == null) return false
            return signers[eventId]?.contains(author) == true
        }
    }
}
