package com.meshcore.relay.model

object NodeOffloadPlanner {

    fun isProtectedFromPurge(
        contact: MeshContact,
        appFavoriteKeys: Set<String>,
        pinnedRepeaterKey: String?
    ): Boolean {
        if (contact.isFavorite) return true
        if (appFavoriteKeys.any { it.equals(contact.publicKeyHex, ignoreCase = true) }) return true
        if (!pinnedRepeaterKey.isNullOrBlank() && contact.publicKeyHex.equals(pinnedRepeaterKey, ignoreCase = true)) {
            return true
        }
        return false
    }

    /**
     * Selects the oldest non-favorited contacts/repeaters to offload from device memory.
     * When [force] is true (manual offload), all non-protected contacts are selected so the
     * radio keeps only favorited/pinned nodes and maximum space for discovering new ones.
     * When [force] is false (automatic offload), triggers at [thresholdPercent] and frees down to 70%.
     */
    fun selectCandidatesToOffload(
        contacts: List<MeshContact>,
        maxContacts: Int,
        thresholdPercent: Int,
        appFavoriteKeys: Set<String>,
        pinnedRepeaterKey: String?,
        force: Boolean = false
    ): List<MeshContact> {
        if (contacts.isEmpty() || maxContacts <= 0) return emptyList()
        val thresholdCount = ((maxContacts * thresholdPercent.coerceIn(50, 100)) / 100).coerceAtLeast(1)
        if (!force && contacts.size < thresholdCount) return emptyList()

        val unprotected = contacts
            .filterNot { isProtectedFromPurge(it, appFavoriteKeys, pinnedRepeaterKey) }
            .sortedBy { it.lastAdvertSec }

        if (force) {
            return unprotected
        }

        val targetCount = (maxContacts * 70) / 100
        val toRemoveCount = (contacts.size - targetCount).coerceAtLeast(0)
        if (toRemoveCount == 0) return emptyList()
        return unprotected.take(toRemoveCount)
    }
}
