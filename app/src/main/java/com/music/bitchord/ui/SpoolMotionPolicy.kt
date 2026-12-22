package com.music.bitchord.ui

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.WindowRecomposerFactory
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import com.music.bitchord.data.settings.AppSettings

/** Application-wide Compose motion policy, including new sheets and dialogs. */
internal object SpoolMotionPolicy {
    // Snapshot state, not a volatile field: the drawn artwork reads this to
    // decide whether it may move, and it has to hear about a change to the
    // system setting the moment it lands, not on the next page load.
    private var systemScale by mutableStateOf(1f)
    private var installed = false

    internal fun effectiveScale(reduceMotion: Boolean, system: Float): Float =
        if (reduceMotion) 0f else system.takeIf { it.isFinite() && it >= 0f } ?: 1f

    /**
     * Whether anything the app draws may move: the listener's own reduce-motion
     * switch and the phone's animation scale, together. A phone set to no
     * animations freezes the drawn covers where they are.
     */
    val motionAllowed: Boolean
        get() = effectiveScale(AppSettings.reduceAnimation.value, systemScale) > 0f

    @OptIn(InternalComposeUiApi::class)
    fun install(context: Context) {
        if (installed) return
        installed = true
        val app = context.applicationContext
        fun updateScale() {
            systemScale = Settings.Global.getFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
        updateScale()
        // Process-lifetime observer, holding only the application context. There
        // is no settings-provider lookup on animation frames and no activity leak.
        app.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = updateScale()
            },
        )
        val motion = object : MotionDurationScale {
            override val scaleFactor: Float
                get() = effectiveScale(AppSettings.reduceAnimation.value, systemScale)
        }
        WindowRecomposerPolicy.setFactory(WindowRecomposerFactory { root ->
            root.createLifecycleAwareWindowRecomposer(coroutineContext = motion)
        })
    }
}
