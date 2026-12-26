package com.music.bitchord.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether this process has put its first frame on screen yet.
 *
 * A first launch opens on the welcome page, and Home was composed underneath
 * it before that page had ever been drawn: a brand-new install paid for the
 * whole feed page - the list, its shelves, its first measure - to show a page
 * that needs none of it. The first frame has to be the welcome page.
 *
 * So on that launch the page area is held for exactly one frame, and this is
 * what ends the hold: it is set from the draw listener in [MainActivity], which
 * is the platform saying the frame is on screen. Home then composes behind the
 * welcome while the listener is still reading it, so the slide away still lands
 * on a drawn app rather than an empty one.
 *
 * Nothing on a normal launch waits on this: onboarding is already complete, so
 * there is no hold to end and the page composes in the first frame as before.
 */
object FirstFrame {
    private val _drawn = MutableStateFlow(false)

    /** False until the first frame has been drawn, then true for the rest of the process. */
    val drawn: StateFlow<Boolean> = _drawn.asStateFlow()

    /** Called once, from the draw that ends the launch. */
    fun mark() {
        _drawn.value = true
    }
}
