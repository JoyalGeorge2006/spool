package com.music.bitchord.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.music.bitchord.diagnostics.CrashLog

/**
 * Settings > Miscellaneous > Report a problem. Shows the saved crash log and
 * safe-mode state. Nothing is sent anywhere: the person copies or shares it.
 */
@Composable
internal fun ReportProblemPage(contentPadding: PaddingValues) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val safeMode by CrashLog.safeMode.collectAsState()
    var report by remember { mutableStateOf(CrashLog.report()) }
    SpoolSettingsSurface {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState()).padding(contentPadding),
        ) {
            SettingsPageTitle("Report a problem")
            SettingsGroup(header = "Status", eyebrow = true, topSpacing = 0.dp) {
                SettingsRow(
                    title = "Safe mode",
                    subtitle = "Safe mode turns off crossfade after repeated crashes. Nothing is sent anywhere.",
                    value = if (safeMode) "On" else "Off",
                )
            }
            Text(
                text = report,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(12.dp),
                maxLines = 14,
            )
            Button(
                onClick = {
                    clipboard.setText(AnnotatedString(report))
                    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            ) { Text("Copy report") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    context.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, report)
                            },
                            null,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            ) { Text("Share report") }
            TextButton(
                onClick = {
                    CrashLog.clear()
                    report = CrashLog.report()
                },
                modifier = Modifier.padding(horizontal = 12.dp),
            ) { Text("Clear saved log") }
            if (safeMode) {
                TextButton(
                    onClick = {
                        CrashLog.leaveSafeMode()
                        report = CrashLog.report()
                    },
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) { Text("Leave safe mode") }
            }
        }
    }
}
