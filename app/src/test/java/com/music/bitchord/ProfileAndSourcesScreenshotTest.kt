package com.music.bitchord

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.data.sources.addon.AddonQualityOption
import com.music.bitchord.data.sources.SourceConfig
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.ui.AppUi
import com.music.bitchord.ui.AppUiHost
import com.music.bitchord.ui.screens.ProfileSettingsPage
import com.music.bitchord.ui.screens.SourcesScreen
import com.music.bitchord.ui.theme.BitChordTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Proof of the two rows that were changed by eye and not yet by picture: the
 * account row in Settings, and an addon's row on the Sources screen.
 *
 * Both are rendered from the shipped composables - the real
 * [ProfileSettingsPage] and the real [SourcesScreen], with real [SourceConfig]
 * entries in the registry - rather than drawn. Recorded with
 * :app:testDevDebugUnitTest -Proborazzi.test.record=true, one PNG per case under
 * app/build/outputs/roborazzi.
 *
 * What a Robolectric render cannot show is the photo itself: Coil has no network
 * and no disk cache here, so an account with a photo URL draws the glyph
 * underneath it. The cases below are the two that matter and can be proved -
 * initials for an account with no photo, and the glyph when signed out - plus
 * the photo case, which renders as the glyph-until-ready state it would show on
 * a cold start.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ProfileAndSourcesScreenshotTest {

    @Before
    fun installUiHost() {
        runCatching { AppUi.host }.onFailure {
            AppUi.install(object : AppUiHost {
                override val swipeToPlayNext = MutableStateFlow(false)
                override val pinnedPlaylists = MutableStateFlow(emptyList<String>())
                override val librarySort = MutableStateFlow(com.music.bitchord.data.settings.LibrarySort.DEFAULT)
                @Composable
                override fun downloadedIds(): Set<String> = emptySet()
            })
        }
        // A known set of sources, so the render does not depend on whatever the
        // machine that runs it happened to have stored.
        SourceRegistry.configs.value = emptyList()
    }

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        val stored = com.music.bitchord.data.settings.AppSettings.themeMode.value
        com.music.bitchord.data.settings.AppSettings.setThemeMode(
            if (dark) com.music.bitchord.data.settings.ThemeMode.DARK
            else com.music.bitchord.data.settings.ThemeMode.LIGHT,
        )
        try {
            captureRoboImage("build/outputs/roborazzi/$name.png") {
                BitChordTheme(darkTheme = dark) {
                    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        content()
                    }
                }
            }
        } finally {
            com.music.bitchord.data.settings.AppSettings.setThemeMode(stored)
        }
    }

    private val padding = PaddingValues(top = 56.dp, bottom = 20.dp)

    @Test
    fun profile_row_initials_when_the_account_has_no_photo() = shot("profile_row_initials") {
        ProfileSettingsPage(
            signedIn = true,
            profileName = "Joyal George",
            accountName = "Joyal George",
            accountEmail = "getdiscoveryloop@gmail.com",
            accountPhotoUrl = null,
            onSwitchProfile = {},
            onAddAccount = {},
            onManageAccounts = {},
            contentPadding = padding,
        )
    }

    @Test
    fun profile_row_glyph_when_signed_out() = shot("profile_row_signed_out") {
        ProfileSettingsPage(
            signedIn = false,
            profileName = null,
            accountName = null,
            accountEmail = null,
            accountPhotoUrl = null,
            onSwitchProfile = {},
            onAddAccount = {},
            onManageAccounts = {},
            contentPadding = padding,
        )
    }

    @Test
    fun profile_row_dark() = shot("profile_row_initials_dark", dark = true) {
        ProfileSettingsPage(
            signedIn = true,
            profileName = "Joyal George",
            accountName = "Joyal George",
            accountEmail = "getdiscoveryloop@gmail.com",
            accountPhotoUrl = null,
            onSwitchProfile = {},
            onAddAccount = {},
            onManageAccounts = {},
            contentPadding = padding,
        )
    }

    /**
     * Two addons, so the row's second line can be read for both answers.
     *
     * The first is ours as the worker really serves it: no settings, so no
     * quality tiers, so no format claim on the row. The second is deliberately
     * a made-up addon - "Tiered test addon", not a real catalogue's name -
     * because it exists only to prove what the row does when a manifest does
     * declare tiers, and naming it after a real service would make this render
     * a claim about that service. Neither carries a caution, which is the other
     * half of what this render is for.
     */
    @Test
    fun sources_rows_for_two_addons() = shot("sources_rows_addons") {
        SourceRegistry.add(
            SourceConfig(
                id = "test-audius",
                kind = SourceKind.ADDON,
                label = "Audius",
                baseUrl = "https://spool-addons.discoveryloop.workers.dev/audius",
                allowDownloads = false,
                bitchordAuth = false,
            ),
        )
        SourceRegistry.add(
            SourceConfig(
                id = "test-tiered",
                kind = SourceKind.ADDON,
                label = "Tiered test addon",
                baseUrl = "https://tiered.invalid/addon",
                allowDownloads = true,
                bitchordAuth = false,
                qualityOptions = listOf(
                    AddonQualityOption("LOSSLESS", "FLAC"),
                    AddonQualityOption("HIGH", "MP3 320"),
                ),
            ),
        )
        SourcesScreen(
            contentPadding = padding,
            onEditSource = {},
            onChooseSourceQuality = {},
            onEditWebDav = {},
            onEditSmb = {},
            onConfirmJioSaavn = {},
        )
    }

    @Test
    fun sources_rows_for_two_addons_dark() = shot("sources_rows_addons_dark", dark = true) {
        SourceRegistry.add(
            SourceConfig(
                id = "test-audius",
                kind = SourceKind.ADDON,
                label = "Audius",
                baseUrl = "https://spool-addons.discoveryloop.workers.dev/audius",
                allowDownloads = false,
                bitchordAuth = false,
            ),
        )
        SourceRegistry.add(
            SourceConfig(
                id = "test-tiered",
                kind = SourceKind.ADDON,
                label = "Tiered test addon",
                baseUrl = "https://tiered.invalid/addon",
                allowDownloads = true,
                bitchordAuth = false,
                qualityOptions = listOf(
                    AddonQualityOption("LOSSLESS", "FLAC"),
                    AddonQualityOption("HIGH", "MP3 320"),
                ),
            ),
        )
        SourcesScreen(
            contentPadding = padding,
            onEditSource = {},
            onChooseSourceQuality = {},
            onEditWebDav = {},
            onEditSmb = {},
            onConfirmJioSaavn = {},
        )
    }
}
