package com.meshcore.relay.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeOffloadPlannerTest {

    private fun contact(
        id: Int,
        type: NodeType = NodeType.CHAT,
        isFav: Boolean = false,
        lastAdvert: Long = id.toLong()
    ) = MeshContact(
        publicKeyHex = "%064x".format(id),
        prefixHex = "%012x".format(id),
        nodeType = type,
        name = "Node_$id",
        flags = if (isFav) 1 else 0,
        isFavorite = isFav,
        lastAdvertSec = lastAdvert
    )

    @Test
    fun `protects favorited contacts and repeaters but offloads unfavorited repeaters`() {
        val favRepeater = contact(1, type = NodeType.REPEATER, isFav = true, lastAdvert = 1)
        val unfavRepeater = contact(2, type = NodeType.REPEATER, isFav = false, lastAdvert = 2)
        val fwFav = contact(3, type = NodeType.CHAT, isFav = true, lastAdvert = 3)
        val appFav = contact(4, type = NodeType.CHAT, isFav = false, lastAdvert = 4)
        val oldChat1 = contact(5, type = NodeType.CHAT, lastAdvert = 5)
        val newerChat = contact(6, type = NodeType.CHAT, lastAdvert = 100)

        val all = listOf(favRepeater, unfavRepeater, fwFav, appFav, oldChat1, newerChat)
        // max=6, threshold=90% -> thresholdCount=5 -> target 70% = 4 -> remove 2 oldest unprotected
        val toOffload = NodeOffloadPlanner.selectCandidatesToOffload(
            contacts = all,
            maxContacts = 6,
            thresholdPercent = 90,
            appFavoriteKeys = setOf(appFav.publicKeyHex),
            pinnedRepeaterKey = null
        )

        assertEquals(2, toOffload.size)
        assertTrue(toOffload.any { it.publicKeyHex == unfavRepeater.publicKeyHex })
        assertTrue(toOffload.any { it.publicKeyHex == oldChat1.publicKeyHex })
        assertFalse(toOffload.any { it.publicKeyHex == favRepeater.publicKeyHex })
        assertFalse(toOffload.any { it.publicKeyHex == fwFav.publicKeyHex })
        assertFalse(toOffload.any { it.publicKeyHex == appFav.publicKeyHex })
    }

    @Test
    fun `force offload removes all non-favorite nodes regardless of threshold`() {
        val list = (1..200).map { contact(it) }
        val auto = NodeOffloadPlanner.selectCandidatesToOffload(
            contacts = list,
            maxContacts = 350,
            thresholdPercent = 90,
            appFavoriteKeys = emptySet(),
            pinnedRepeaterKey = null,
            force = false
        )
        assertTrue(auto.isEmpty())

        val forced = NodeOffloadPlanner.selectCandidatesToOffload(
            contacts = list,
            maxContacts = 350,
            thresholdPercent = 90,
            appFavoriteKeys = setOf(list[0].publicKeyHex),
            pinnedRepeaterKey = list[1].publicKeyHex,
            force = true
        )
        assertEquals(198, forced.size)
        assertFalse(forced.any { it.publicKeyHex == list[0].publicKeyHex || it.publicKeyHex == list[1].publicKeyHex })
    }
}
