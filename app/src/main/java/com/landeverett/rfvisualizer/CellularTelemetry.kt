package com.landeverett.rfvisualizer

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.TelephonyManager

data class CellularTelemetry(
    val carrier: String = "Unavailable",
    val generation: String = "--",
    val rsrp: String = "--",
    val rsrq: String = "--",
    val sinr: String = "--",
    val channel: String = "--",
    val band: String = "--",
    val source: String = "Waiting for permission"
)

@SuppressLint("MissingPermission")
fun readCellularTelemetry(context: Context): CellularTelemetry {
    val manager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        ?: return CellularTelemetry(source = "Telephony unavailable")

    val carrier = runCatching { manager.networkOperatorName }
        .getOrNull()?.takeIf { it.isNotBlank() } ?: "Unknown carrier"
    val type = runCatching { manager.dataNetworkType }.getOrDefault(TelephonyManager.NETWORK_TYPE_UNKNOWN)
    val generation = when (type) {
        TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
        TelephonyManager.NETWORK_TYPE_LTE -> "LTE"
        TelephonyManager.NETWORK_TYPE_IWLAN -> "IWLAN"
        TelephonyManager.NETWORK_TYPE_HSPA,
        TelephonyManager.NETWORK_TYPE_HSPAP,
        TelephonyManager.NETWORK_TYPE_HSUPA,
        TelephonyManager.NETWORK_TYPE_HSDPA,
        TelephonyManager.NETWORK_TYPE_UMTS,
        TelephonyManager.NETWORK_TYPE_EVDO_0,
        TelephonyManager.NETWORK_TYPE_EVDO_A,
        TelephonyManager.NETWORK_TYPE_EVDO_B,
        TelephonyManager.NETWORK_TYPE_EHRPD -> "3G"
        TelephonyManager.NETWORK_TYPE_GPRS,
        TelephonyManager.NETWORK_TYPE_EDGE,
        TelephonyManager.NETWORK_TYPE_CDMA,
        TelephonyManager.NETWORK_TYPE_1xRTT -> "2G"
        else -> "--"
    }

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        return CellularTelemetry(carrier, generation, source = "Signal detail requires Android 10+")
    }

    val cells = runCatching { manager.allCellInfo.orEmpty() }.getOrDefault(emptyList())
    val serving = cells.firstOrNull { it.isRegistered }
    if (serving is CellInfoNr && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val signal = serving.cellSignalStrength as? CellSignalStrengthNr
        val identity = serving.cellIdentity as? android.telephony.CellIdentityNr
        return CellularTelemetry(
            carrier = carrier,
            generation = if (generation == "--") "5G NR" else generation,
            rsrp = signal?.ssRsrp.displayDbm(),
            rsrq = signal?.ssRsrq.displayDb(),
            sinr = signal?.ssSinr.displayDb(),
            channel = identity?.nrarfcn.displayInt(),
            band = identity?.bands?.takeIf { it.isNotEmpty() }?.joinToString(", ") { "n$it" } ?: "--",
            source = "Serving NR cell"
        )
    }
    if (serving is CellInfoLte) {
        val signal = serving.cellSignalStrength as? CellSignalStrengthLte
        val identity = serving.cellIdentity
        return CellularTelemetry(
            carrier = carrier,
            generation = if (generation == "--") "LTE" else generation,
            rsrp = signal?.rsrp.displayDbm(),
            rsrq = signal?.rsrq.displayDb(),
            sinr = signal?.rssnr.displayDb(),
            channel = identity.earfcn.displayInt(),
            band = identity.bands.takeIf { it.isNotEmpty() }?.joinToString(", ") { "B$it" } ?: "--",
            source = "Serving LTE cell"
        )
    }

    // NSA 5G can expose NR signal measurements without a separate registered CellInfoNr.
    val currentSignal = runCatching { manager.signalStrength }.getOrNull()
    val nr = currentSignal?.getCellSignalStrengths(CellSignalStrengthNr::class.java)?.firstOrNull()
    if (nr != null) {
        return CellularTelemetry(
            carrier = carrier,
            generation = "5G NR (NSA/NR signal)",
            rsrp = nr.ssRsrp.displayDbm(),
            rsrq = nr.ssRsrq.displayDb(),
            sinr = nr.ssSinr.displayDb(),
            source = "NR signal report; channel/band unavailable"
        )
    }

    return CellularTelemetry(
        carrier = carrier,
        generation = generation,
        source = if (serving == null) "No serving-cell details reported" else "Serving cell type not exposed"
    )
}

private fun Int?.displayDbm(): String =
    if (this == null || this == Int.MAX_VALUE) "--" else "$this dBm"

private fun Int?.displayDb(): String =
    if (this == null || this == Int.MAX_VALUE) "--" else "$this dB"

private fun Int?.displayInt(): String =
    if (this == null || this == Int.MAX_VALUE) "--" else toString()
