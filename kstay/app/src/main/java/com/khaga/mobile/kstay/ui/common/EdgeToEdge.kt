package com.khaga.mobile.kstay.ui.common

import android.graphics.Rect
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

/**
 * From Android 15 (targetSdk 35) a window always draws behind the status bar and
 * the navigation bar, and `android:statusBarColor` / `android:navigationBarColor`
 * are ignored. Nothing allowed for that, so the toolbar title sat under the status
 * bar and the bottom navigation labels under the gesture bar.
 *
 * The rule here: the bar that owns a system strip pads itself by that inset, so
 * its own background fills the strip while its content stays clear of it. The
 * padding set in the layout is kept as the baseline, and the listener is
 * idempotent, so re-applying on a configuration change does not stack padding.
 */
fun View.padForSystemBars(
    top: Boolean = false,
    bottom: Boolean = false,
    sides: Boolean = true,
) {
    val base = Rect(paddingLeft, paddingTop, paddingRight, paddingBottom)
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, windowInsets ->
        val insets = windowInsets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
        )
        view.updatePadding(
            left = base.left + if (sides) insets.left else 0,
            top = base.top + if (top) insets.top else 0,
            right = base.right + if (sides) insets.right else 0,
            bottom = base.bottom + if (bottom) insets.bottom else 0,
        )
        // Passed on unchanged: siblings still need their own insets.
        windowInsets
    }
    ViewCompat.requestApplyInsets(this)
}
