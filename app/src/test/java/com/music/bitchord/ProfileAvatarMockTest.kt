package com.music.bitchord

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers.Pixel7
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.ui.components.AccountAvatar
import com.music.bitchord.ui.screens.RowDivider
import com.music.bitchord.ui.screens.SettingsGroup
import com.music.bitchord.ui.screens.SettingsPageTitle
import com.music.bitchord.ui.screens.SettingsRow
import com.music.bitchord.ui.screens.SpoolSettingsSurface
import com.music.bitchord.ui.theme.BitChordTheme
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Mocks for a picture on every account row - drawn, not built.
 *
 * Two screens, the same treatment: Switch profile, which lists the profiles a
 * login carries, and Manage accounts, which lists the logins themselves. Each
 * row gets the account's own YouTube picture as a circle to the left of the
 * name, with the app's existing initials disc as the fallback when there is no
 * picture, and Add account drawn beside them so the list reads as one thing.
 *
 * The rows here are the real [SettingsRow], [SettingsGroup] and [AccountAvatar]
 * the pages use; only the page around them is a copy, because the pages do not
 * have the avatar yet. Nothing here ships.
 *
 * A test cannot fetch a network photo, so a row that has one draws a stand-in
 * disc: on device that circle is the account's real picture. A row without one
 * shows the real fallback, which is what he will actually see for a brand
 * account whose picture was never captured.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = Pixel7)
class ProfileAvatarMockTest {

    @get:Rule val compose = createComposeRule()

    private fun str(id: Int): String =
        ApplicationProvider.getApplicationContext<Context>().getString(id)

    @Test fun switchProfileLight() = shot(dark = false, managing = false)

    @Test fun switchProfileDark() = shot(dark = true, managing = false)

    @Test fun manageAccountsLight() = shot(dark = false, managing = true)

    @Test fun manageAccountsDark() = shot(dark = true, managing = true)

    private fun shot(dark: Boolean, managing: Boolean) {
        val name = if (managing) "manage_accounts_avatar" else "switch_profile_avatar"
        captureRoboImage(
            "build/outputs/roborazzi/${name}_${if (dark) "dark" else "light"}.png",
        ) {
            BitChordTheme(darkTheme = dark) {
                SpoolSettingsSurface {
                    if (managing) ManageAccountsMock() else SwitchProfileMock()
                }
            }
        }
    }

    /** The account's picture, or the app's own initials disc when it has none. */
    @Composable
    private fun RowAvatar(name: String, hasPicture: Boolean) {
        if (hasPicture) {
            // Stand-in for a real photo: a test cannot load one. On device this
            // is AsyncImage over the account's own avatar URL.
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF6E8BB5), Color(0xFF3D5A80), Color(0xFF243B53)),
                        ),
                    ),
            )
        } else {
            AccountAvatar(name = name, photoUrl = null, signedIn = true, size = 32.dp)
        }
        Spacer(Modifier.width(16.dp))
    }

    @Composable
    private fun SwitchProfileMock() {
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .testTag("switch-profile-mock"),
        ) {
            SettingsPageTitle(str(R.string.acct_switch_profile))
            SettingsGroup(header = "joyal.george@gmail.com", eyebrow = true, topSpacing = 0.dp) {
                SettingsRow(
                    iconTile = false,
                    showIconInDetail = true,
                    iconContent = { RowAvatar("Joyal George", hasPicture = true) },
                    title = "Joyal George",
                    subtitle = "@joyalgeorge",
                    trailing = {
                        Text(stringResource(R.string.selected), color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.width(6.dp))
                        Text("✓", color = MaterialTheme.colorScheme.onSurface)
                    },
                )
                RowDivider()
                SettingsRow(
                    iconTile = false,
                    showIconInDetail = true,
                    iconContent = { RowAvatar("Spool Music", hasPicture = false) },
                    title = "Spool Music",
                    subtitle = "@spoolmusic",
                )
            }
            SettingsGroup(header = "joyal@spool.app", eyebrow = true) {
                SettingsRow(
                    iconTile = false,
                    showIconInDetail = true,
                    iconContent = { RowAvatar("Joyal Studio", hasPicture = true) },
                    title = "Joyal Studio",
                    subtitle = str(R.string.brand_account),
                )
            }
            SettingsGroup {
                SettingsRow(title = str(R.string.add_account))
            }
            Spacer(Modifier.size(24.dp))
        }
    }

    @Composable
    private fun ManageAccountsMock() {
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .testTag("manage-accounts-mock"),
        ) {
            SettingsPageTitle(str(R.string.manage_accounts))
            SettingsGroup(header = "joyal.george@gmail.com", eyebrow = true, topSpacing = 0.dp) {
                SettingsRow(
                    iconTile = false,
                    showIconInDetail = true,
                    iconContent = { RowAvatar("Joyal George", hasPicture = true) },
                    title = "Joyal George",
                    subtitle = str(R.string.current_account),
                )
                RowDivider()
                SettingsRow(title = str(R.string.acct_remove_account), onClick = {})
            }
            SettingsGroup(header = "joyal@spool.app", eyebrow = true) {
                SettingsRow(
                    iconTile = false,
                    showIconInDetail = true,
                    iconContent = { RowAvatar("Spool Music", hasPicture = false) },
                    title = "Spool Music",
                    subtitle = str(R.string.acct_saved_account),
                )
                RowDivider()
                SettingsRow(title = str(R.string.acct_remove_account), onClick = {})
            }
            SettingsGroup {
                SettingsRow(title = str(R.string.add_account))
            }
            Spacer(Modifier.size(24.dp))
        }
    }
}
