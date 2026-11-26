package it.tvlauncher.home.cast

import it.tvlauncher.home.cast.protocol.Frame
import it.tvlauncher.home.cast.protocol.FrameType
import it.tvlauncher.home.cast.sender.ClientQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClientQueueTest {
    private var keyRequests = 0
    private fun queue(capacity: Int = 4) = ClientQueue(capacity) { keyRequests++ }

    private fun key(pts: Long) = Frame(FrameType.Video, Frame.FLAG_KEY, pts)
    private fun delta(pts: Long) = Frame(FrameType.Video, 0, pts)
    private fun audio(pts: Long) = Frame(FrameType.Audio, 0, pts)

    private fun drain(q: ClientQueue): List<Frame> = generateSequence { q.poll() }.toList()

    @Test
    fun newViewerSkipsDeltaFramesUntilAKeyframe() {
        val q = queue()
        q.offer(delta(1))
        q.offer(delta(2))
        q.offer(key(3))
        q.offer(delta(4))
        assertEquals(listOf(3L, 4L), drain(q).map { it.ptsUs })
    }

    @Test
    fun audioAndConfigPassBeforeTheKeyframe() {
        val q = queue()
        q.offer(Frame(FrameType.VideoConfig, 0, 0))
        q.offer(audio(1))
        assertEquals(listOf(FrameType.VideoConfig, FrameType.Audio), drain(q).map { it.type })
    }

    @Test
    fun aSlowViewerLosesItsBacklogAndWaitsForAKeyframe() {
        val q = queue(capacity = 3)
        q.offer(key(1))
        q.offer(delta(2))
        q.offer(delta(3))
        q.offer(delta(4)) // full: backlog dropped, a keyframe is requested
        assertEquals(1, keyRequests)
        q.offer(delta(5)) // still waiting for a keyframe
        assertEquals(emptyList<Long>(), drain(q).map { it.ptsUs })
        q.offer(key(6))
        q.offer(delta(7))
        assertEquals(listOf(6L, 7L), drain(q).map { it.ptsUs })
    }

    @Test
    fun aKeyframeThatArrivesWhenFullIsKept() {
        val q = queue(capacity = 2)
        q.offer(key(1))
        q.offer(delta(2))
        q.offer(key(3)) // full, but it is exactly what the viewer needs
        assertEquals(listOf(3L), drain(q).map { it.ptsUs })
        q.offer(delta(4))
        assertEquals(listOf(4L), drain(q).map { it.ptsUs })
    }

    @Test
    fun closedQueueAcceptsNothing() {
        val q = queue()
        q.close()
        q.offer(key(1))
        assertNull(q.poll())
    }

    @Test
    fun emptyQueueTimesOut() {
        assertNull(queue().take(10))
    }
}
