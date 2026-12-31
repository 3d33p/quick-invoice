package app.quickinvoice.ui

import android.view.ViewTreeObserver
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Keeps content above the keyboard, like imePadding().
 *
 * imePadding() follows the keyboard's animation, and stays at the open height for good when Android
 * never reports the end of one. This happens on Android 17, for example when the app is left while
 * the keyboard is moving. Here the height always comes from the window's current state.
 */
@Composable
fun Modifier.keyboardPadding(): Modifier {
    val view = LocalView.current
    var height by remember { mutableIntStateOf(0) }
    DisposableEffect(view) {
        // Android draws a frame after every change to the insets, so none can be missed here.
        val listener = ViewTreeObserver.OnPreDrawListener {
            val insets = ViewCompat.getRootWindowInsets(view)
            val keyboard = WindowInsetsCompat.Type.ime()
            height = if (insets?.isVisible(keyboard) == true) insets.getInsets(keyboard).bottom else 0
            true
        }
        view.viewTreeObserver.addOnPreDrawListener(listener)
        onDispose { view.viewTreeObserver.removeOnPreDrawListener(listener) }
    }
    val bottom by animateIntAsState(height, label = "keyboard")
    return windowInsetsPadding(WindowInsets(bottom = bottom.coerceAtLeast(0)))
}
