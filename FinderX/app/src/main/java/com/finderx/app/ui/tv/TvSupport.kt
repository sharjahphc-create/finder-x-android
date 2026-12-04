package com.finderx.app.ui.tv

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.KeyEvent
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object DeviceProfile {
    fun isTv(context: Context): Boolean {
        val uiMode = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        if (uiMode?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true
        }
        val pm = context.packageManager
        val hasLeanback = pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        val hasTouchscreen = pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
        return hasLeanback && !hasTouchscreen
    }
}

val LocalIsTv = staticCompositionLocalOf { false }

enum class TvFocusArea {
    SIDEBAR,
    TOOLBAR,
    CONTENT
}

@Stable
class TvFocusController {
    private val areaRequesters = TvFocusArea.entries.associateWith { LinkedHashMap<String, FocusRequester>() }
    private val lastFocusedKey = mutableMapOf<TvFocusArea, String>()
    var currentArea: TvFocusArea by mutableStateOf(TvFocusArea.CONTENT)
        private set

    fun register(area: TvFocusArea, key: String, requester: FocusRequester) {
        areaRequesters.getValue(area)[key] = requester
    }

    fun unregister(area: TvFocusArea, key: String) {
        areaRequesters.getValue(area).remove(key)
    }

    fun markFocused(area: TvFocusArea, key: String) {
        currentArea = area
        lastFocusedKey[area] = key
    }

    fun requestAreaFocus(area: TvFocusArea): Boolean {
        val map = areaRequesters.getValue(area)
        val preferredKey = lastFocusedKey[area]
        if (preferredKey != null) {
            val preferred = map[preferredKey]
            if (preferred != null && runCatching { preferred.requestFocus() }.isSuccess) {
                currentArea = area
                return true
            }
        }
        for (requester in map.values) {
            if (runCatching { requester.requestFocus() }.isSuccess) {
                currentArea = area
                return true
            }
        }
        return false
    }
}

val LocalTvFocusController = staticCompositionLocalOf<TvFocusController?> { null }

object TvDimensions {
    val overscanHorizontal = 48.dp
    val overscanVertical = 27.dp
    val sidebarWidth = 308.dp
    const val ICON_SCALE = 1.3f
}

fun Dp.tvScaled(isTv: Boolean): Dp = if (isTv) (value * TvDimensions.ICON_SCALE).dp else this

fun Modifier.tvFocusRing(
    shape: Shape = RoundedCornerShape(10.dp),
    borderWidth: Dp = 2.5.dp,
    area: TvFocusArea? = null,
    focusKey: String? = null,
    scaleOnFocus: Float = 1.02f,
    addFocusable: Boolean = false
): Modifier = composed {
    val isTv = LocalIsTv.current
    if (!isTv) return@composed this

    val controller = LocalTvFocusController.current
    val requester = remember(area, focusKey) { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }

    if (controller != null && area != null && focusKey != null) {
        DisposableEffect(controller, area, focusKey) {
            controller.register(area, focusKey, requester)
            onDispose { controller.unregister(area, focusKey) }
        }
    }

    val ringColor: Color = MaterialTheme.colorScheme.primary
    val outerGlow: Color = Color.White.copy(alpha = 0.85f)

    this
        .then(if (area != null && focusKey != null) Modifier.focusRequester(requester) else Modifier)
        .onFocusChanged { state ->
            isFocused = state.isFocused || state.hasFocus
            if (state.isFocused && controller != null && area != null && focusKey != null) {
                controller.markFocused(area, focusKey)
            }
        }
        .then(if (addFocusable) Modifier.focusable() else Modifier)
        .graphicsLayer {
            val s = if (isFocused) scaleOnFocus else 1f
            scaleX = s
            scaleY = s
        }
        .then(
            if (isFocused) {
                Modifier
                    .border(borderWidth + 1.dp, outerGlow, shape)
                    .border(borderWidth, ringColor, shape)
            } else {
                Modifier
            }
        )
}

fun Modifier.tvDialogInitialFocus(enabled: Boolean = true): Modifier = composed {
    val isTv = LocalIsTv.current
    if (!isTv || !enabled) return@composed this
    val requester = remember { FocusRequester() }
    LaunchedEffect(enabled) {
        runCatching { requester.requestFocus() }
    }
    this.focusRequester(requester)
}

fun Modifier.tvItemKeys(
    isTv: Boolean,
    onOpenMenu: () -> Unit,
    onQuickLook: (() -> Unit)? = null,
    onToggleSelect: (() -> Unit)? = null
): Modifier = if (!isTv) {
    this
} else {
    composed {
        var longHoldTriggered by remember { mutableStateOf(false) }
        this
            .onPreviewKeyEvent { keyEvent ->
                val native = keyEvent.nativeKeyEvent
                val code = native.keyCode
                val isConfirmKey = code == KeyEvent.KEYCODE_DPAD_CENTER ||
                    code == KeyEvent.KEYCODE_ENTER ||
                    code == KeyEvent.KEYCODE_NUMPAD_ENTER
                val isToggleSelectKey = code == KeyEvent.KEYCODE_SPACE ||
                    code == KeyEvent.KEYCODE_X ||
                    code == KeyEvent.KEYCODE_BUTTON_X
                when {
                    keyEvent.type == KeyEventType.KeyDown && isToggleSelectKey && onToggleSelect != null -> {
                        onToggleSelect()
                        true
                    }
                    keyEvent.type == KeyEventType.KeyDown &&
                        (code == KeyEvent.KEYCODE_MENU || (code == KeyEvent.KEYCODE_BUTTON_X && onToggleSelect == null)) -> {
                        onOpenMenu()
                        true
                    }
                    keyEvent.type == KeyEventType.KeyDown &&
                        code == KeyEvent.KEYCODE_INFO && onQuickLook != null -> {
                        onQuickLook()
                        true
                    }
                    keyEvent.type == KeyEventType.KeyDown && isConfirmKey && native.repeatCount >= 3 -> {
                        if (!longHoldTriggered) {
                            longHoldTriggered = true
                            onOpenMenu()
                        }
                        true
                    }
                    keyEvent.type == KeyEventType.KeyUp && isConfirmKey && longHoldTriggered -> {
                        longHoldTriggered = false
                        true
                    }
                    else -> false
                }
            }
            .onKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown &&
                    keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BOOKMARK
                ) {
                    onOpenMenu()
                    true
                } else {
                    false
                }
            }
    }
}

