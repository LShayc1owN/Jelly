package dev.jelly.toolbox.hook

import android.view.View
import android.view.ViewGroup

internal fun View.visibleTree(): Sequence<View> = sequence {
    if (!isShown) return@sequence
    yield(this@visibleTree)
    if (this@visibleTree is ViewGroup) {
        for (index in 0 until childCount) {
            yieldAll(getChildAt(index).visibleTree())
        }
    }
}
