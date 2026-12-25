package com.music.bitchord.data

/**
 * Which asset in a release this device should be offered.
 *
 * Three naming shapes exist in this repository's history, and a release has to
 * be readable by all of them at once: the plain `spool.apk` every client has
 * looked for since the first release, the `spool-v<version>_<abi>.apk` alias,
 * and the `Spool-<version>-<abi>.apk` names the December builds actually
 * shipped under. A release that matches none of them is invisible: the updater
 * finds no APK, throws, and no phone can move.
 *
 * The device's own architecture is asked for first. That is the part the plain
 * name cannot do: `spool.apk` carries one architecture, so a 32-bit phone that
 * trusts the name alone is handed a build it cannot install. An asset named for
 * the phone's ABI is the right answer whenever one exists; the plain name is
 * the fallback, not the rule.
 *
 * Ambiguity fails closed at every step: two assets claiming the same role
 * returns null rather than guessing, because a wrong pick here is an install of
 * the wrong build.
 */
object UpdateAssetSelection {

    /** One asset of a release, as much of it as the choice depends on. */
    data class Asset(val name: String, val url: String, val state: String)

    /** Architecture tokens that appear in an asset name, longest first. */
    private val ABI_TOKENS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "armeabi", "arm64", "x86")

    /**
     * The download URL for this device, or null when the release carries
     * nothing it can use.
     *
     * @param preferredName the plain name for this app, `spool.apk` for the phone.
     * @param legacyPrefix the prefix release assets have carried, `spool-`.
     * @param abis the device's supported ABIs, most preferred first.
     */
    fun select(
        assets: List<Asset>,
        preferredName: String,
        legacyPrefix: String,
        abis: List<String>,
    ): String? {
        val uploaded = assets.filter { it.state == "uploaded" }
        for (abi in abis) {
            val matches = uploaded.filter { abiOf(it.name, legacyPrefix) == abi }
            if (matches.size > 1) return null
            matches.singleOrNull()?.let { return it.url.takeIf { url -> url.isNotBlank() } }
        }
        val exact = uploaded.filter { it.name == preferredName }
        if (exact.size > 1) return null
        exact.singleOrNull()?.let { return it.url.takeIf { url -> url.isNotBlank() } }
        val universal = uploaded.filter { isUniversal(it.name, legacyPrefix) }
        if (universal.size > 1) return null
        return universal.singleOrNull()?.url?.takeIf { url -> url.isNotBlank() }
    }

    /**
     * The architecture an asset name claims, or null when it claims none.
     *
     * Both alias shapes are read: `spool-v99.0.0_arm64-v8a.apk` (underscore)
     * and `spool-2.1.17-beta7.16-arm64-v8a.apk` (hyphen). The hyphen is
     * ambiguous in principle, because a version can contain hyphens, so the
     * tokens are matched against the end of the name where they can only be an
     * architecture.
     */
    private fun abiOf(name: String, legacyPrefix: String): String? {
        val body = body(name, legacyPrefix) ?: return null
        return ABI_TOKENS.firstOrNull { body.endsWith("_$it") || body.endsWith("-$it") }
    }

    /** A build that runs anywhere: the universal alias, or an old no-ABI alias. */
    private fun isUniversal(name: String, legacyPrefix: String): Boolean {
        val body = body(name, legacyPrefix) ?: return false
        if (body.endsWith("_universal") || body.endsWith("-universal")) return true
        // The original alias was `spool-v99.0.0.apk`: a version and nothing else.
        return body.startsWith("v") && body.getOrNull(1)?.isDigit() == true &&
            ABI_TOKENS.none { body.endsWith("_$it") || body.endsWith("-$it") }
    }

    /** The name with its prefix and extension removed, lowercased; null if it is not this app's. */
    private fun body(name: String, legacyPrefix: String): String? {
        val lower = name.lowercase()
        val prefix = legacyPrefix.lowercase()
        if (!lower.startsWith(prefix) || !lower.endsWith(".apk")) return null
        return lower.removePrefix(prefix).removeSuffix(".apk")
    }
}
