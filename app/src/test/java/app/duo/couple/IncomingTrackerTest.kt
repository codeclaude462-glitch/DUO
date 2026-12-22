package app.duo.couple

import app.duo.couple.data.ChatMessage
import app.duo.couple.data.IncomingTracker
import app.duo.couple.data.MessageStatus
import app.duo.couple.data.Mood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IncomingTrackerTest {
    private fun msg(
        id: String,
        at: Long,
        from: String = "her",
        status: MessageStatus = MessageStatus.SENT,
        deleted: Boolean = false,
    ) = ChatMessage(id, from, "text $id", at, status, null, null, Mood.NONE, deleted)

    @Test
    fun showsNewPartnerMessagesAndIgnoresOwn() {
        val t = IncomingTracker("me", 0L)
        val out = t.onSnapshot(listOf(msg("a", 10), msg("b", 20, from = "me")))
        assertEquals(listOf("a"), out.map { it.id })
    }

    @Test
    fun neverRepeatsAMessage() {
        val t = IncomingTracker("me", 0L)
        val list = listOf(msg("a", 10))
        assertEquals(1, t.onSnapshot(list).size)
        assertTrue(t.onSnapshot(list).isEmpty())
    }

    @Test
    fun receiptChangesDoNotReShowAMessage() {
        val t = IncomingTracker("me", 0L)
        assertEquals(1, t.onSnapshot(listOf(msg("a", 10, status = MessageStatus.SENT))).size)
        assertTrue(t.onSnapshot(listOf(msg("a", 10, status = MessageStatus.DELIVERED))).isEmpty())
    }

    @Test
    fun ignoresReadDeletedAndAlreadySeenByTime() {
        val t = IncomingTracker("me", 100L)
        val out = t.onSnapshot(
            listOf(
                msg("old", 50),
                msg("read", 150, status = MessageStatus.READ),
                msg("gone", 160, deleted = true),
                msg("new", 170),
            ),
        )
        assertEquals(listOf("new"), out.map { it.id })
    }

    @Test
    fun firstSnapshotShowsAtMostTheLastThree() {
        val t = IncomingTracker("me", 0L)
        val out = t.onSnapshot((1..6).map { msg("m$it", it * 10L) })
        assertEquals(listOf("m4", "m5", "m6"), out.map { it.id })
    }

    @Test
    fun laterSnapshotsAreNotCapped() {
        val t = IncomingTracker("me", 0L)
        t.onSnapshot(listOf(msg("first", 1)))
        val out = t.onSnapshot((2..6).map { msg("m$it", it * 10L) } + msg("first", 1))
        assertEquals(5, out.size)
    }

    @Test
    fun resultsAreOldestFirst() {
        val t = IncomingTracker("me", 0L)
        val out = t.onSnapshot(listOf(msg("c", 30), msg("a", 10), msg("b", 20)))
        assertEquals(listOf("a", "b", "c"), out.map { it.id })
    }

    @Test
    fun aMessageOlderThanTheNewestShownIsSkippedOnLaterSnapshots() {
        val t = IncomingTracker("me", 0L)
        t.onSnapshot(listOf(msg("b", 20)))
        assertTrue(t.onSnapshot(listOf(msg("b", 20), msg("late", 15))).isEmpty())
    }
}
