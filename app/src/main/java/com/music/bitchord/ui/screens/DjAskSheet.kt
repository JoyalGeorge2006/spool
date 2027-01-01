package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val SheetGutter = 12.dp
private val Panel = RoundedCornerShape(12.dp)

/**
 * The ask drawer. What is typed becomes the set's title the moment it is accepted, so the field is
 * the screen: three examples under it, then Start. There is no preview and no confirm step.
 */
@Composable
fun DjAskSheet(
    initial: String,
    onStart: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(bottom = 16.dp),
    ) {
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)))
        }
        Text(
            "Ask the DJ",
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.W700, letterSpacing = (-0.2).sp),
            modifier = Modifier.padding(start = SheetGutter, end = SheetGutter, top = 16.dp, bottom = 8.dp),
        )
        Box(
            Modifier
                .padding(horizontal = SheetGutter)
                .fillMaxWidth()
                .height(56.dp)
                .clip(Panel)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.onSurface),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
        Text(
            "Try",
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.W600),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = SheetGutter, top = 16.dp, bottom = 8.dp),
        )
        Column(
            Modifier
                .padding(horizontal = SheetGutter)
                .fillMaxWidth()
                .clip(Panel)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            listOf("Music to focus", "Something calm from the 90s", "An artist").forEach { example ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { text = example }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(20.dp).height(20.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        example,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.W600),
                    )
                }
            }
        }
        Text(
            "Plays from your library",
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = SheetGutter, top = 16.dp, bottom = 8.dp),
        )
        // The Start fill is one of the five places Material You colour is allowed.
        Row(
            Modifier
                .padding(horizontal = SheetGutter)
                .fillMaxWidth()
                .height(52.dp)
                .clip(Panel)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .clickable { onStart(text.trim()) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                "Start",
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.W600),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}
