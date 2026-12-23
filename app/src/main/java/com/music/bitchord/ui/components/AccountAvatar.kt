package com.music.bitchord.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import coil3.compose.AsyncImage
import com.music.bitchord.ui.icons.SfIcons

/**
 * The signed-in listener, as a face.
 *
 * The photo is the real one from the account, drawn as a circle wherever the
 * account is shown, at whatever size the row needs. Three things it must not
 * do: leave a hole while the photo is on its way, flash a placeholder every
 * time the app starts, and look broken when there is no photo at all.
 *
 * So the circle underneath is always something: the person glyph while the
 * photo loads and whenever nobody is signed in, and initials on a tint picked
 * from the name when the account genuinely has no photo. The photo is drawn on
 * top of it, so the moment it arrives it covers the glyph instead of the row
 * resizing around a placeholder. Coil keeps it on disk, which is why the
 * second start shows the face immediately and never flashes.
 */
@Composable
fun AccountAvatar(
    name: String?,
    photoUrl: String?,
    signedIn: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val initials = rememberInitials(name)
    // The photo is the account's, so it is drawn whenever there is one: the
    // signed-in flag can still be false on the frame the account arrives, and
    // gating the photo on it showed a glyph over a face the app already had.
    val hasPhoto = !photoUrl.isNullOrBlank()
    // Initials are the fallback for a signed-in account with no photo; the
    // glyph is what a signed-out row shows, since there is nobody to name.
    val tint = if (signedIn && initials.isNotEmpty()) tintFor(name.orEmpty()) else null

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(tint ?: MaterialTheme.colorScheme.surfaceContainerHigh)
            .semantics { testTag = "account-avatar" },
        contentAlignment = Alignment.Center,
    ) {
        if (tint != null) {
            Text(
                text = initials,
                color = onTint(tint),
                fontWeight = FontWeight.Medium,
                // One letter fills the circle, two need to sit inside it.
                fontSize = (size.value * if (initials.length > 1) 0.36f else 0.44f).sp,
            )
        } else {
            Icon(
                imageVector = SfIcons.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(size * 0.55f),
            )
        }
        if (hasPhoto) {
            AsyncImage(
                model = photoUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size).clip(CircleShape),
            )
        }
    }
}

/** Up to two letters, from the first and last word of the name. */
internal fun initialsOf(name: String?): String {
    val words = name.orEmpty().trim().split(' ', '.', '-', '_').filter { it.isNotBlank() }
    return when {
        words.isEmpty() -> ""
        words.size == 1 -> words.first().take(1).uppercase()
        else -> (words.first().take(1) + words.last().take(1)).uppercase()
    }
}

@Composable
private fun rememberInitials(name: String?): String =
    androidx.compose.runtime.remember(name) { initialsOf(name) }

/**
 * A tint picked from the name, so the same person is always the same colour and
 * two people are usually different ones. Flat, never a gradient.
 */
internal fun tintFor(name: String, dark: Boolean = false): Color {
    if (name.isBlank()) return Color.Unspecified
    var hash = 0
    for (character in name) hash = hash * 31 + character.code
    val hue = ((hash % 360) + 360) % 360
    // Low saturation and a lightness that belongs beside Material You's own
    // surfaces: a flat tile, not a swatch.
    return if (dark) Color.hsl(hue.toFloat(), 0.32f, 0.34f) else Color.hsl(hue.toFloat(), 0.34f, 0.86f)
}

/** Ink that reads on [tint]: dark on a light tint, light on a dark one. */
internal fun onTint(tint: Color): Color =
    if (tint.luminance() > 0.5f) Color(0xFF1D1B20) else Color(0xFFF5EFF7)
