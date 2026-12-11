package dev.jelly.toolbox

import android.app.Activity
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.Switch

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<View>(R.id.page).setOnApplyWindowInsetsListener { view, insets ->
            val edges = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            view.setPadding(edges.left, edges.top, edges.right, edges.bottom)
            insets
        }

        val preferences = JellyConfig.preferences(this)
        bindSwitch(R.id.scroll_to_top_switch, JellyConfig.KEY_SCROLL_TO_TOP, preferences)
        bindSwitch(R.id.force_top_switch, JellyConfig.KEY_FORCE_TOP, preferences)
        bindSwitch(R.id.avoid_refresh_switch, JellyConfig.KEY_AVOID_REFRESH, preferences)
    }

    private fun bindSwitch(viewId: Int, key: String, preferences: SharedPreferences) {
        findViewById<Switch>(viewId).apply {
            isChecked = preferences.getBoolean(key, false)
            setOnCheckedChangeListener { _, checked ->
                preferences.edit().putBoolean(key, checked).apply()
            }
        }
    }
}
