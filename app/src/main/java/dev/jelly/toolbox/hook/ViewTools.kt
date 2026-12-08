package dev.jelly.toolbox.hook

import android.annotation.SuppressLint
import android.app.Activity
import android.view.View
import java.lang.reflect.Method

@SuppressLint("DiscouragedApi") // IDs belong to the host APK rather than Jelly.
internal fun Activity.resolveId(name: String): Int =
    resources.getIdentifier(name, "id", packageName)

internal fun View.ancestors(): Sequence<View> =
    generateSequence(parent as? View) { view -> view.parent as? View }

internal fun View.hasSuperclass(name: String): Boolean =
    generateSequence<Class<*>>(javaClass) { it.superclass }.any { it.name == name }

internal fun Class<*>.publicMethod(name: String, vararg parameters: Class<*>): Method? =
    try {
        getMethod(name, *parameters)
    } catch (_: NoSuchMethodException) {
        null
    }
