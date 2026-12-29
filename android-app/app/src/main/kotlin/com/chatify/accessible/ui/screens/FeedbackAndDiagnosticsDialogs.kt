package com.chatify.accessible.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chatify.accessible.data.DiagnosticResult

@Composable
fun SubmitFeedbackDialog(
    onSubmit: (type: String, text: String) -> Unit,
    onDismiss: () -> Unit
) {
    val types = listOf("Feature Request", "Bug Report", "Feedback")
    var selectedType by remember { mutableStateOf(types.first()) }
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Submit Feedback / Request") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    types.forEach { t ->
                        FilterChip(
                            selected = selectedType == t,
                            onClick = { selectedType = t },
                            label = { Text(t.substringBefore(" ")) },
                            modifier = Modifier.semantics { contentDescription = "Category: $t" }
                        )
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Describe your idea or issue") },
                    minLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Feedback description input field" }
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(selectedType, text) }) { Text("Submit") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ServerDiagnosticsDialog(
    result: DiagnosticResult?,
    isRunning: Boolean,
    onRetest: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Server Latency & Diagnostics") },
        text = {
            if (isRunning) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    Text("Testing Firebase RTDB and Worker latency...")
                }
            } else if (result != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Firebase RTDB: " + if (result.firebaseReachable) "${result.firebaseLatencyMs} ms (Online)" else "Unreachable",
                        fontWeight = FontWeight.Bold,
                        color = if (result.firebaseReachable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = "Cloudflare Worker: " + if (result.backendReachable) "${result.backendLatencyMs} ms (Online)" else "Unreachable / Rate-limited",
                        fontWeight = FontWeight.Bold,
                        color = if (result.backendReachable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Checked at ${result.checkedAt}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text("Tap Test Again to measure server speed.")
            }
        },
        confirmButton = {
            Button(onClick = onRetest, enabled = !isRunning) { Text("Test Again") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Spacer(modifier = Modifier.width(2.dp))
                Text("Close")
            }
        }
    )
}
