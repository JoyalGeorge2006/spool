package com.music.bitchord.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * Whether this device has a network the system itself considers usable.
 *
 * Asked only when something has already failed, to tell two failures apart
 * that used to be reported as one: the phone being offline, and the service
 * being unreachable from a phone that is online. A name that will not resolve
 * is the usual shape of both, so the exception alone cannot say which it is.
 *
 * `NET_CAPABILITY_VALIDATED` is the half that matters. A captive portal, a
 * Wi-Fi network with no upstream, and a mobile connection that has not
 * finished attaching all report `INTERNET` while nothing can actually be
 * reached; only a validated network has been proven to carry traffic.
 *
 * Answers `true` when the system service is missing: an unknown state is not
 * evidence of being offline, and claiming so would be the same mistake in the
 * other direction.
 */
object NetworkStatus {

    fun isOnline(context: Context): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val network = runCatching { manager.activeNetwork }.getOrNull() ?: return false
        val capabilities = runCatching { manager.getNetworkCapabilities(network) }.getOrNull() ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
