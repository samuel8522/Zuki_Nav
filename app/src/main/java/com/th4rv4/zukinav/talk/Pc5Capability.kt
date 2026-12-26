package com.th4rv4.zukinav.talk

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.TelephonyManager

/**
 * On-phone ProSe PC5 capability check using only public Android APIs.
 *
 * Honest result on consumer phones: Android's public SDK exposes no
 * ProSe / PC5 sidelink API, no L2 group provisioning and no MCPTT
 * off-network bearer to third-party apps, whatever the modem silicon
 * supports. This check reports exactly what the platform exposes —
 * telephony/Wi-Fi Direct/Wi-Fi Aware/BLE features, radio type, carrier —
 * and states PC5 availability plainly instead of guessing from the
 * chipset. Our derived test L2 group / multicast values (talk.html
 * deriveProseCfg) are shown alongside for the LAN equivalent.
 */
object Pc5Capability {

    data class Report(
        val pc5Exposed: Boolean,
        val lines: List<String>,
    ) {
        fun summary(): String = lines.joinToString("\n")
    }

    fun check(context: Context, testGroupLine: String = ""): Report {
        val pm = context.packageManager
        fun feature(name: String): String =
            if (pm.hasSystemFeature(name)) "yes" else "no"
        val tm = context.getSystemService(TelephonyManager::class.java)
        val phoneType = when (tm?.phoneType) {
            TelephonyManager.PHONE_TYPE_GSM -> "GSM/LTE/NR"
            TelephonyManager.PHONE_TYPE_CDMA -> "CDMA"
            TelephonyManager.PHONE_TYPE_SIP -> "SIP"
            else -> "none/unknown"
        }
        val carrier = try {
            tm?.networkOperatorName?.takeIf { it.isNotBlank() } ?: "—"
        } catch (e: Exception) {
            "—"
        }
        val simState = when (tm?.simState) {
            TelephonyManager.SIM_STATE_READY -> "ready"
            TelephonyManager.SIM_STATE_ABSENT -> "absent"
            else -> "other"
        }
        val lines = mutableListOf(
            "PC5 / ProSe sidelink: NOT EXPOSED to apps on this phone " +
                "(no public Android API, no operator provisioning)",
            "Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "Telephony feature: ${feature(PackageManager.FEATURE_TELEPHONY)} · radio: $phoneType · SIM: $simState · carrier: $carrier",
            "Wi-Fi Direct: ${feature(PackageManager.FEATURE_WIFI_DIRECT)} · " +
                "Wi-Fi Aware: ${feature(PackageManager.FEATURE_WIFI_AWARE)} · " +
                "Bluetooth LE: ${feature(PackageManager.FEATURE_BLUETOOTH_LE)}",
            "Off-network path used instead: LAN / hotspot / Wi-Fi Direct group " +
                "multicast floor + emergency (test equivalent, not carrier PC5)",
        )
        if (testGroupLine.isNotBlank()) lines += testGroupLine
        // Public SDK has no PC5 surface to probe; never claim otherwise.
        return Report(pc5Exposed = false, lines = lines)
    }
}
