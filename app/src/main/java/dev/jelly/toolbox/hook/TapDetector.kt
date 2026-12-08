package dev.jelly.toolbox.hook

internal class TapDetector {
    private data class Down(
        val pointerId: Int,
        val time: Long,
        val x: Float,
        val y: Float,
        val slopSquared: Float,
        val longPressTimeout: Long,
    ) {
        fun matches(pointerId: Int, x: Float, y: Float): Boolean {
            val dx = x - this.x
            val dy = y - this.y
            return this.pointerId == pointerId && dx * dx + dy * dy <= slopSquared
        }
    }

    private var down: Down? = null
    val tracking: Boolean get() = down != null

    fun start(
        pointerId: Int,
        time: Long,
        x: Float,
        y: Float,
        slop: Float,
        longPressTimeout: Long,
        allowsTap: (Float, Float) -> Boolean,
    ) {
        down = if (allowsTap(x, y)) Down(pointerId, time, x, y, slop * slop, longPressTimeout)
        else null
    }

    fun move(pointerId: Int, x: Float, y: Float) {
        if (down?.matches(pointerId, x, y) == false) cancel()
    }

    fun finish(
        pointerId: Int,
        time: Long,
        x: Float,
        y: Float,
        allowsTap: (Float, Float) -> Boolean,
    ): Boolean {
        val start = down
        cancel()
        return start != null &&
            time - start.time in 0 until start.longPressTimeout &&
            start.matches(pointerId, x, y) &&
            allowsTap(x, y)
    }

    fun cancel() {
        down = null
    }
}
