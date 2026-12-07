package com.music.bitchord.data

import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * Added to the app's long-lived background scopes. Without a handler, an
 * exception escaping any `launch` in such a scope reaches the thread's default
 * handler and ends the whole process, music included. With it, that one
 * coroutine is logged and dropped; the scope's SupervisorJob keeps the rest
 * running. Cancellation never reaches a handler, and `async` results are
 * unaffected.
 */
val LoggedCoroutineFailures: CoroutineExceptionHandler = CoroutineExceptionHandler { _, failure ->
    TrackLog.w("BitChord", "background coroutine failed: ${failure.message}", failure)
}
