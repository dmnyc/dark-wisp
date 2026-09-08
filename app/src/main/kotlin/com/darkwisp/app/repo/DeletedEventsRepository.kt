package com.darkwisp.app.repo

import android.content.Context
import android.content.SharedPreferences
import com.darkwisp.app.nostr.NostrEvent

class DeletedEventsRepository(private val context: Context, pubkeyHex: String? = null) {
    private var prefs: SharedPreferences =
        context.getSharedPreferences(prefsName(pubkeyHex), Context.MODE_PRIVATE)

    private var deletedIds = HashSet<String>()
    private var deletedAddresses = HashSet<String>()
    /**
     * target event id -> pubkeys that signed a kind-5 naming it.
     *
     * [isDeleted] answers "was this retracted" for the places that already
     * filter deleted events, and it trusts whatever recorded the id. That
     * can't tell an author retracting their own note from a stranger naming
     * someone else's. Keeping the signer lets a caller that knows the
     * target's author demand a match — see [isDeletedBy].
     *
     * Session-scoped on purpose: it exists to explain a note that failed to
     * render, so it doesn't need to outlive the process.
     */
    private val requestSigners = HashMap<String, MutableSet<String>>()

    init {
        loadFromPrefs()
    }

    fun markDeleted(eventId: String) {
        if (deletedIds.add(eventId)) saveIdsToPrefs()
    }

    fun isDeleted(eventId: String): Boolean = deletedIds.contains(eventId)

    /** Record which pubkey signed a kind-5 naming [eventId]. */
    fun recordSigner(eventId: String, signer: String) {
        requestSigners.getOrPut(eventId) { HashSet() }.add(signer)
    }

    /**
     * Whether [author] retracted [eventId] — the strict NIP-09 reading, for
     * callers that already know the target's author.
     *
     * False when the author is unknown: an unattributable kind-5 proves
     * nothing, and treating it as proof would let anyone blank out someone
     * else's note by publishing one.
     */
    fun isDeletedBy(eventId: String, author: String?): Boolean {
        if (author == null) return false
        return requestSigners[eventId]?.contains(author) == true
    }

    /** Mark an addressable event coordinate as deleted. Coord format: "kind:pubkey:dTag". */
    fun markDeletedAddress(coord: String) {
        if (deletedAddresses.add(coord)) saveAddressesToPrefs()
    }

    fun markDeletedAddress(kind: Int, pubkey: String, dTag: String) =
        markDeletedAddress(addressCoord(kind, pubkey, dTag))

    fun isAddressDeleted(coord: String): Boolean = deletedAddresses.contains(coord)

    fun isAddressDeleted(kind: Int, pubkey: String, dTag: String): Boolean =
        deletedAddresses.contains(addressCoord(kind, pubkey, dTag))

    /** Check whether an event should be treated as deleted. For addressable events (30000-39999),
     *  derive the coord from the event's own d-tag. */
    fun isEventDeleted(event: NostrEvent): Boolean {
        if (deletedIds.contains(event.id)) return true
        if (event.kind in 30000..39999) {
            val dTag = event.tags.firstOrNull { it.size >= 2 && it[0] == "d" }?.get(1) ?: ""
            return deletedAddresses.contains(addressCoord(event.kind, event.pubkey, dTag))
        }
        return false
    }

    fun clear() {
        deletedIds = HashSet()
        deletedAddresses = HashSet()
        requestSigners.clear()
        prefs.edit().clear().apply()
    }

    fun reload(pubkeyHex: String?) {
        clear()
        prefs = context.getSharedPreferences(prefsName(pubkeyHex), Context.MODE_PRIVATE)
        loadFromPrefs()
    }

    private fun saveIdsToPrefs() {
        prefs.edit()
            .putStringSet("deleted_event_ids", deletedIds.toSet())
            .apply()
    }

    private fun saveAddressesToPrefs() {
        prefs.edit()
            .putStringSet("deleted_event_addresses", deletedAddresses.toSet())
            .apply()
    }

    private fun loadFromPrefs() {
        prefs.getStringSet("deleted_event_ids", null)?.let { deletedIds = HashSet(it) }
        prefs.getStringSet("deleted_event_addresses", null)?.let { deletedAddresses = HashSet(it) }
    }

    companion object {
        fun addressCoord(kind: Int, pubkey: String, dTag: String): String = "$kind:$pubkey:$dTag"

        private fun prefsName(pubkeyHex: String?): String =
            if (pubkeyHex != null) "wisp_deleted_events_$pubkeyHex" else "wisp_deleted_events"
    }
}
