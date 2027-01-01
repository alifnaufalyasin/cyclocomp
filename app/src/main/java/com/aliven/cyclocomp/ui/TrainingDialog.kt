package com.aliven.cyclocomp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aliven.cyclocomp.analytics.RideRecords
import com.aliven.cyclocomp.analytics.TrainingSettings
import com.aliven.cyclocomp.core.TrainingPlanner
import com.aliven.cyclocomp.core.TrainingTarget
import com.aliven.cyclocomp.core.TrainingType
import com.aliven.cyclocomp.recording.RideRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Asked when Start is pressed: what kind of ride this is and the numbers to hold. */
@Composable
fun TrainingDialog(onStart: (TrainingTarget) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val usual by produceState<Double?>(null) {
        value = withContext(Dispatchers.IO) {
            TrainingPlanner.usualSpeedKmh(RideRecords.load(RideRecorder.ridesDir()))
        }
    }
    var type by remember { mutableStateOf(TrainingType.FREE) }
    var distance by remember { mutableStateOf("") }
    var speed by remember { mutableStateOf("") }
    var maxHr by remember { mutableStateOf("") }

    val pick = { t: TrainingType ->
        type = t
        val s = TrainingPlanner.suggest(t, usual, TrainingSettings.maxHr(context))
        if (t != TrainingType.CUSTOM) {
            speed = s.minSpeedKmh?.let { String.format(Locale.US, "%.1f", it) } ?: ""
            maxHr = s.maxHr?.toString() ?: ""
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Training") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TrainingType.values().toList().chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { t ->
                            val m = Modifier.weight(1f)
                            if (t == type) Button(onClick = { pick(t) }, modifier = m) { Text(t.label) }
                            else OutlinedButton(onClick = { pick(t) }, modifier = m) { Text(t.label) }
                        }
                    }
                }
                if (type != TrainingType.FREE) {
                    NumberField("Distance (km, optional)", distance) { distance = it }
                    NumberField("Target speed, at least (km/h)", speed) { speed = it }
                    NumberField("Heart rate limit, check on watch (bpm)", maxHr) { maxHr = it }
                    Text(
                        usual?.let { "Suggested from your usual ${String.format(Locale.US, "%.1f", it)} km/h." }
                            ?: "No ride history yet, so the speed is a general starting point.",
                        fontSize = 12.sp,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onStart(
                    TrainingTarget(
                        type = type,
                        distanceKm = number(distance)?.takeIf { it > 0 },
                        minSpeedKmh = number(speed)?.takeIf { it > 0 },
                        maxHr = number(maxHr)?.toInt()?.takeIf { it > 0 },
                    )
                )
            }) { Text("Start ride") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun number(text: String) = text.trim().replace(',', '.').toDoubleOrNull()

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}
