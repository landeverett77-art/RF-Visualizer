package com.landeverett.rfvisualizer

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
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
        ?: return CellularTelemetry(carrier = "Unavailable", source = "UNAVAILABLE • Android telephony service is not exposed")
    val pm = context.packageManager
    if (!pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) ||
        (Build.VERSION.SDK_INT >= 33 &&
            !pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS)) ||
        manager.phoneType == TelephonyManager.PHONE_TYPE_NONE
    ) return CellularTelemetry(carrier = "No cellular modem", source = "UNAVAILABLE • This phone has no supported cellular radio")
    when (manager.simState) {
        TelephonyManager.SIM_STATE_ABSENT ->
            return CellularTelemetry(carrier = "No SIM/eSIM", source = "NOT CONNECTED • Insert or enable a SIM/eSIM")
        TelephonyManager.SIM_STATE_NOT_READY, TelephonyManager.SIM_STATE_UNKNOWN ->
            return CellularTelemetry(carrier = "SIM not ready", source = "NOT READY • SIM/eSIM or modem is initializing")
        TelephonyManager.SIM_STATE_PERM_DISABLED ->
            return CellularTelemetry(carrier = "SIM disabled", source = "UNAVAILABLE • SIM is permanently disabled")
        TelephonyManager.SIM_STATE_CARD_IO_ERROR ->
            return CellularTelemetry(carrier = "SIM unreadable", source = "UNAVAILABLE • SIM/eSIM read error")
        TelephonyManager.SIM_STATE_CARD_RESTRICTED ->
            return CellularTelemetry(carrier = "SIM restricted", source = "RESTRICTED • Carrier/device restriction")
    }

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
    val nrInfo = cells.filterIsInstance<CellInfoNr>().firstOrNull { it.isRegistered }
    val currentSignal = runCatching { manager.signalStrength }.getOrNull()
    val nrSignal = currentSignal?.getCellSignalStrengths(CellSignalStrengthNr::class.java)?.firstOrNull()
        ?: nrInfo?.cellSignalStrength as? CellSignalStrengthNr

    // In 5G NSA, LTE can remain the registered anchor while NR signal metrics are reported separately.
    if (nrSignal != null) {
        val identity = nrInfo?.cellIdentity as? android.telephony.CellIdentityNr
        return CellularTelemetry(
            carrier = carrier,
            generation = "5G NR",
            rsrp = nrSignal.ssRsrp.displayDbm(),
            rsrq = nrSignal.ssRsrq.displayDb(),
            sinr = nrSignal.ssSinr.displayDb(),
            channel = identity?.nrarfcn.displayInt(),
            band = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) identity?.bands?.takeIf { it.isNotEmpty() }?.joinToString(", ") { "n$it" } ?: "--" else "--",
            source = if (nrInfo != null) "NR signal (SA/NSA)" else "NR signal report; channel/band unavailable"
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
            band = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) identity.bands.takeIf { it.isNotEmpty() }?.joinToString(", ") { "B$it" } ?: "--" else "--",
            source = "Serving LTE cell"
        )
    }

    return CellularTelemetry(
        carrier = carrier,
        generation = generation,
        source = if (serving == null)
            "NOT CONNECTED OR NOT REPORTED • No serving LTE/5G cell data. Check airplane mode, SIM/eSIM, coverage and carrier support."
        else "UNAVAILABLE • Serving cell type is not exposed by this device"
    )
}

private fun Int?.displayDbm(): String =
    if (this == null || this == Int.MAX_VALUE) "--" else "$this dBm"

private fun Int?.displayDb(): String =
    if (this == null || this == Int.MAX_VALUE) "--" else "$this dB"

private fun Int?.displayInt(): String =
    if (this == null || this == Int.MAX_VALUE) "--" else toString()
