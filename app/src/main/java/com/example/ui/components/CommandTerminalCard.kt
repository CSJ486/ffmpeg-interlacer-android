package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R

@Composable
fun CommandTerminalCard(
    generatedCommand: String,
    isCustomCommandEnabled: Boolean,
    customCommandText: String,
    onToggleEdit: (Boolean) -> Unit,
    onCustomCommandChange: (String) -> Unit,
    onResetCommand: () -> Unit,
    onCopyCommand: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeText = if (isCustomCommandEnabled) customCommandText else generatedCommand

    BroadcastSectionCard(
        title = "FFmpeg Command Preview",
        icon = Icons.Outlined.Terminal,
        accentColor = MaterialTheme.colorScheme.secondary,
        trailingBadge = if (isCustomCommandEnabled) "CUSTOM EDITED" else "AUTO-GENERATED",
        modifier = modifier
    ) {
        if (isCustomCommandEnabled) {
            OutlinedTextField(
                value = customCommandText,
                onValueChange = onCustomCommandChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_command_input"),
                textStyle = MaterialTheme.typography.labelMedium,
                minLines = 4,
                maxLines = 8,
                label = { Text("Editable FFmpeg Arguments") }
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    text = generatedCommand,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isCustomCommandEnabled) {
                    "Input/output paths are automatically bound to SAF descriptors at runtime."
                } else {
                    "Tap Edit to customize flags or Copy for desktop FFmpeg."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalIconButton(
                    onClick = { onCopyCommand(activeText) },
                    modifier = Modifier.testTag("copy_command_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = stringResource(R.string.cd_copy_command),
                        modifier = Modifier.size(18.dp)
                    )
                }
                FilledTonalIconButton(
                    onClick = { onToggleEdit(!isCustomCommandEnabled) },
                    modifier = Modifier.testTag("edit_command_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = stringResource(R.string.cd_edit_command),
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (isCustomCommandEnabled) {
                    FilledTonalIconButton(
                        onClick = onResetCommand,
                        modifier = Modifier.testTag("reset_command_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RestartAlt,
                            contentDescription = "Reset command",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
