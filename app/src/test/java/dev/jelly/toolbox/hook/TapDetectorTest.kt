package dev.jelly.toolbox.hook

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TapDetectorTest {
    private val detector = TapDetector()
    private val clearBar: (Float, Float) -> Boolean = { _, _ -> true }
    private val barWithIsland: (Float, Float) -> Boolean = { x, y ->
        x >= 0 && x < 400 && y >= 0 && y < 32 && (x < 180 || x >= 220)
    }

    @Test
    fun tapsOnEitherSideOfIslandAreAcceptedOnce() {
        for (x in listOf(20f, 150f, 360f)) {
            start(x = x, allowsTap = barWithIsland)
            detector.move(7, x + 2, 13f)
            assertTrue(finish(x = x, allowsTap = barWithIsland))
            assertFalse(finish(x = x, allowsTap = barWithIsland))
        }
    }

    @Test
    fun swipeRemainsRejectedEvenWhenPointerReturnsToStart() {
        start()
        detector.move(7, 30f, 55f)
        detector.move(7, 29f, 14f)
        assertFalse(finish())
    }

    @Test
    fun releasePastTouchSlopWithoutAMoveIsRejected() {
        start()
        assertFalse(finish(x = 70f))
    }

    @Test
    fun longPressIsRejectedAtPlatformTimeout() {
        start()
        assertFalse(finish(time = 600))
    }

    @Test
    fun cancelOrAdditionalPointerRejectsTheRestOfTheSequence() {
        start()
        detector.cancel()
        assertFalse(finish())

        start()
        detector.move(8, 28f, 12f)
        assertFalse(finish())
    }

    @Test
    fun downOrUpInsideIslandBlocksTheTap() {
        start(x = 182f, allowsTap = barWithIsland)
        assertFalse(finish(x = 179f, allowsTap = barWithIsland))

        start(x = 178f, allowsTap = barWithIsland)
        assertFalse(finish(x = 181f, allowsTap = barWithIsland))
    }

    @Test
    fun lossOfBoundaryDuringAGestureBlocksTheTap() {
        start()
        assertFalse(finish(allowsTap = { _, _ -> false }))
    }

    @Test
    fun downOutsideTheStatusBarCannotBeRescuedByTheRelease() {
        start(x = -1f, allowsTap = barWithIsland)
        assertFalse(finish(x = 2f, allowsTap = barWithIsland))
    }

    private fun start(x: Float = 28f, allowsTap: (Float, Float) -> Boolean = clearBar) {
        detector.start(7, 100, x, 12f, 8f, 500, allowsTap)
    }

    private fun finish(
        x: Float = 28f,
        time: Long = 250,
        allowsTap: (Float, Float) -> Boolean = clearBar,
    ): Boolean = detector.finish(7, time, x, 12f, allowsTap)
}
