package app.duo.couple

import app.duo.couple.data.PairInfo
import app.duo.couple.data.PairStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairInfoTest {
    private fun pair(status: PairStatus, joiner: String = "") = PairInfo(
        id = "p", code = "ABCD2345", ownerUid = "alice",
        members = if (status == PairStatus.ACTIVE) listOf("alice", "bob") else listOf("alice"),
        memberNames = mapOf("alice" to "Alice", "bob" to "Bob"),
        status = status, joinerUid = joiner, joinerName = if (joiner.isEmpty()) "" else "Bob", activatedAtMs = 0L,
    )

    @Test
    fun ownerSeesIncomingRequestOnlyWhileAJoinerWaits() {
        assertFalse(pair(PairStatus.PENDING).isIncomingRequest("alice"))
        assertTrue(pair(PairStatus.PENDING, "bob").isIncomingRequest("alice"))
        assertFalse(pair(PairStatus.PENDING, "bob").isIncomingRequest("bob"))
    }

    @Test
    fun joinerSeesWaitingForApproval() {
        assertTrue(pair(PairStatus.PENDING, "bob").isWaitingForApproval("bob"))
        assertFalse(pair(PairStatus.PENDING, "bob").isWaitingForApproval("alice"))
    }

    @Test
    fun activePairsHaveNoPendingRequests() {
        val p = pair(PairStatus.ACTIVE, "bob")
        assertFalse(p.hasJoinRequest())
        assertEquals("bob", p.partnerOf("alice"))
        assertEquals("alice", p.partnerOf("bob"))
        assertEquals("Bob", p.nameOf("bob"))
    }

    @Test
    fun partnerOfIsNullWhenAlone() {
        assertNull(pair(PairStatus.PENDING).partnerOf("alice"))
    }

    @Test
    fun statusParsingDefaultsToPending() {
        assertEquals(PairStatus.ACTIVE, PairStatus.parse("active"))
        assertEquals(PairStatus.ENDED, PairStatus.parse("ended"))
        assertEquals(PairStatus.PENDING, PairStatus.parse("anything else"))
        assertEquals(PairStatus.PENDING, PairStatus.parse(null))
    }
}
