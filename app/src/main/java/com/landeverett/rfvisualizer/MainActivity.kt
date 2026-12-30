package com.landeverett.rfvisualizer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { RfVisualizerApp() }
    }
}

private enum class RfMode { INTERFERENCE, MODULATION, BEAMFORMING }
private enum class ModScheme { PSK, FM, AM }

@Composable
private fun RfVisualizerApp() {
    val context = LocalContext.current
    var telemetry by remember { mutableStateOf(CellularTelemetry()) }
    var running by remember { mutableStateOf(false) }
    val phoneStatePermission = if (Build.VERSION.SDK_INT >= 33)
        "android.permission.READ_BASIC_PHONE_STATE" else Manifest.permission.READ_PHONE_STATE
    val permissions = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        phoneStatePermission
    )
    fun hasPermissions() = permissions.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasPermissions()) {
            telemetry = readCellularTelemetry(context)
            running = true
        } else {
            telemetry = CellularTelemetry(carrier = "Permission denied", source = "PERMISSION REQUIRED • Grant precise location and basic phone-state access to read cellular telemetry.")
        }
    }

    @Suppress("DEPRECATION")
    DisposableEffect(running) {
        if (!running) {
            onDispose { }
        } else {
            val manager = context.getSystemService(android.content.Context.TELEPHONY_SERVICE) as? TelephonyManager
            if (manager == null) {
                onDispose { }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val callback = object : TelephonyCallback(), TelephonyCallback.SignalStrengthsListener {
                    override fun onSignalStrengthsChanged(signalStrength: android.telephony.SignalStrength) {
                        telemetry = readCellularTelemetry(context)
                    }
                }
                runCatching { manager.registerTelephonyCallback(context.mainExecutor, callback) }
                onDispose {
                    runCatching { manager.unregisterTelephonyCallback(callback) }
                }
            } else {
                val listener = object : PhoneStateListener() {
                    override fun onSignalStrengthsChanged(signalStrength: android.telephony.SignalStrength) {
                        telemetry = readCellularTelemetry(context)
                    }
                }
                runCatching { manager.listen(listener, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS) }
                onDispose {
                    runCatching { manager.listen(listener, PhoneStateListener.LISTEN_NONE) }
                }
            }
        }
    }

    MaterialTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF071321),
            contentColor = Color(0xFFE7F4FF)
        ) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("RF VISUALIZER", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF5BE7FF))
                Text("Receive-side signal models • cellular telemetry", color = Color(0xFF9CB6C9), fontSize = 12.sp)
                CellularCard(
                    telemetry = telemetry,
                    onPermission = {
                        if (hasPermissions()) {
                            telemetry = readCellularTelemetry(context)
                            running = true
                        } else permissionLauncher.launch(permissions)
                    },
                    onRefresh = {
                        if (hasPermissions()) telemetry = readCellularTelemetry(context)
                        else permissionLauncher.launch(permissions)
                    }
                )
                RfCanvasPanel()
            }
        }
    }
}

@Composable
private fun CellularCard(
    telemetry: CellularTelemetry,
    onPermission: () -> Unit,
    onRefresh: () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF10283B))) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("LIVE CELLULAR RF", fontWeight = FontWeight.Bold, color = Color(0xFF5BE7FF), modifier = Modifier.weight(1f))
                Text(telemetry.generation, color = Color(0xFF9DEBFF), fontSize = 12.sp)
            }
            Text(telemetry.carrier, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Metric("RSRP", telemetry.rsrp)
                Metric("RSRQ", telemetry.rsrq)
                Metric("SINR", telemetry.sinr)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Metric("ARFCN / EARFCN", telemetry.channel)
                Metric("BAND", telemetry.band)
            }
            Text(telemetry.source, color = Color(0xFF8DA8BA), fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onPermission) { Text("Grant access") }
                Button(onClick = onRefresh) { Text("Refresh") }
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column {
        Text(label, color = Color(0xFF8DA8BA), fontSize = 10.sp)
        Text(value, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

@Composable
private fun RfCanvasPanel() {
    var mode by remember { mutableStateOf(RfMode.INTERFERENCE) }
    var scheme by remember { mutableStateOf(ModScheme.PSK) }
    var frequency by remember { mutableFloatStateOf(3.7f) }
    var phaseDepth by remember { mutableFloatStateOf(0f) }
    var animate by remember { mutableStateOf(true) }
    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(animate) {
        while (animate) {
            phase = (phase + 0.08f) % (2f * PI.toFloat())
            delay(32)
        }
    }

    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0D2031))) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("RF SIGNAL CANVAS", fontWeight = FontWeight.Bold, color = Color(0xFF5BE7FF))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RfMode.values().forEach { item ->
                    FilterChip(selected = mode == item, onClick = { mode = item }, label = { Text(item.name.lowercase().replaceFirstChar(Char::uppercase)) })
                }
            }
            if (mode == RfMode.MODULATION) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ModScheme.values().forEach { item ->
                        FilterChip(selected = scheme == item, onClick = { scheme = item }, label = { Text(item.name) })
                    }
                }
            }
            Text("Frequency: %.2f GHz".format(frequency), color = Color(0xFFB8D3E5))
            Slider(value = frequency, onValueChange = { frequency = it }, valueRange = 0.6f..6.0f)
            Text(
                if (mode == RfMode.MODULATION) "Modulation depth / phase: %.0f°".format(phaseDepth)
                else "Phase offset: %.0f°".format(phaseDepth),
                color = Color(0xFFB8D3E5)
            )
            Slider(value = phaseDepth, onValueChange = { phaseDepth = it }, valueRange = -180f..180f)
            Canvas(
                modifier = Modifier.fillMaxWidth().height(250.dp).background(Color(0xFF06111C)).padding(8.dp)
            ) {
                val mid = size.height / 2f
                val scale = size.width / (2f * PI.toFloat())
                val angle = phaseDepth * PI.toFloat() / 180f
                val carrierCycles = 2f + ((frequency - 0.6f) / 5.4f) * 8f
                drawLine(Color(0xFF28445B), Offset(0f, mid), Offset(size.width, mid), 1f)
                for (i in 0..8) {
                    val x = size.width * i / 8f
                    drawLine(Color(0xFF142A3C), Offset(x, 0f), Offset(x, size.height), 1f)
                }
                fun waveform(kind: Int, color: Color, amplitude: Float = 1f) {
                    val path = Path()
                    for (i in 0..400) {
                        val x = size.width * i / 400f
                        val t = i / 400f * 2f * PI.toFloat()
                        val y = when (mode) {
                            RfMode.INTERFERENCE -> when (kind) {
                                0 -> sin(t * carrierCycles + phase) * 0.55f
                                1 -> sin(t * carrierCycles + angle) * 0.55f
                                else -> (sin(t * carrierCycles + phase) + sin(t * carrierCycles + angle)) * 0.27f
                            }
                            RfMode.MODULATION -> {
                                val carrier = carrierCycles * t + phase
                                when (scheme) {
                                    ModScheme.PSK -> sin(carrier + if (sin(t * 1.5f) > 0) angle else -angle)
                                    ModScheme.FM -> sin(carrier + sin(t * 1.5f) * angle)
                                    ModScheme.AM -> (1f + 0.65f * sin(t * 1.5f + angle)) * sin(carrier)
                                }
                            }
                            RfMode.BEAMFORMING -> sin(t * carrierCycles + phase)
                        } * amplitude
                        val yPx = mid - y * (size.height * 0.36f)
                        if (i == 0) path.moveTo(x, yPx) else path.lineTo(x, yPx)
                    }
                    drawPath(path, color, style = Stroke(width = 2.5f, cap = StrokeCap.Round))
                }
                when (mode) {
                    RfMode.INTERFERENCE -> {
                        waveform(0, Color(0xFF48BFFF))
                        waveform(1, Color(0xFFFFB65C))
                        waveform(2, Color(0xFF66F2C2))
                    }
                    RfMode.MODULATION -> {
                        waveform(0, Color(0xFF66F2C2), 0.72f)
                        val bits = intArrayOf(1, 0, 1, 1, 0, 0, 1, 0)
                        val bitPath = Path()
                        val left = size.width * 0.04f
                        val right = size.width * 0.96f
                        val segment = (right - left) / bits.size
                        val high = size.height * 0.12f
                        val low = size.height * 0.25f
                        bitPath.moveTo(left, if (bits[0] == 1) high else low)
                        for (index in bits.indices) {
                            val x0 = left + segment * index
                            val x1 = x0 + segment
                            val y = if (bits[index] == 1) high else low
                            bitPath.lineTo(x0, y)
                            bitPath.lineTo(x1, y)
                            if (index < bits.lastIndex) {
                                val nextY = if (bits[index + 1] == 1) high else low
                                bitPath.lineTo(x1, nextY)
                            }
                        }
                        drawPath(bitPath, Color(0xFF48BFFF), style = Stroke(width = 2.5f, cap = StrokeCap.Square))
                    }
                    RfMode.BEAMFORMING -> {
                        for (i in 0..3) {
                            val x = size.width * (i + 1) / 5f
                            drawLine(Color(0xFF48BFFF), Offset(x, size.height - 12f), Offset(x, size.height - 52f), 3f)
                            drawCircle(Color(0xFF5BE7FF), 5f, Offset(x, size.height - 54f))
                        }
                        // Four-element uniform linear array factor; fixed physical spacing scales in wavelengths with frequency.
                        val spacingInWavelengths = 0.5f * frequency / 3.7f
                        val arrayPath = Path()
                        for (i in 0..400) {
                            val theta = -PI.toFloat() + (i / 400f) * 2f * PI.toFloat()
                            var real = 0f
                            var imaginary = 0f
                            for (element in 0..3) {
                                val psi = 2f * PI.toFloat() * spacingInWavelengths * element *
                                    (sin(theta) - sin(angle))
                                real += cos(psi)
                                imaginary += sin(psi)
                            }
                            val magnitude = (sqrt(real * real + imaginary * imaginary) / 4f).coerceIn(0f, 1f)
                            val x = size.width * i / 400f
                            val y = mid - magnitude * size.height * 0.36f
                            if (i == 0) arrayPath.moveTo(x, y) else arrayPath.lineTo(x, y)
                        }
                        drawPath(arrayPath, Color(0xFFFFB65C), style = Stroke(width = 2.5f, cap = StrokeCap.Round))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (animate) "Animation running" else "Animation paused", color = Color(0xFF9CB6C9), modifier = Modifier.weight(1f))
                Button(onClick = { animate = !animate }) { Text(if (animate) "Pause" else "Animate") }
            }
            Text(
                when (mode) {
                    RfMode.INTERFERENCE -> "Blue + amber inputs • green combined field"
                    RfMode.MODULATION -> "Blue: baseband bits • green: PSK/FM/AM modulated carrier"
                    RfMode.BEAMFORMING -> "Frequency-scaled four-element array factor (illustrative model)"
                },
                color = Color(0xFF8DA8BA), fontSize = 11.sp
            )
        }
    }
}
