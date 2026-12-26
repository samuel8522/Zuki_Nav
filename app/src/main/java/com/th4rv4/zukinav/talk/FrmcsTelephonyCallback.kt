package com.th4rv4.zukinav.talk

import android.os.Build
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.annotation.SuppressLint

/**
 * Android TelephonyCallback signal/service monitor (roadmap 3). This is
 * the JNI-adjacent boundary: a future native layer would receive the same
 * events via SipEngine.onSignalStateChanged and switch transport to
 * ProSe PC5; on consumer hardware the callback drives the LAN/off-network
 * fallback state machine instead. Registration requires READ_PHONE_STATE
 * already granted — the app does not demand it for Talk.
 */
/** Only instantiated on API 31+ (guarded by the caller). */
@SuppressLint("NewApi")
class FrmcsTelephonyCallback(
    private val onSignal: (level: Int, inService: Boolean) -> Unit,
) : TelephonyCallback(),
    TelephonyCallback.SignalStrengthsListener,
    TelephonyCallback.ServiceStateListener {

    @Volatile private var level: Int = -1
    @Volatile private var inService: Boolean = true

    override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
        level = signalStrength.level
        onSignal(level, inService)
    }

    override fun onServiceStateChanged(serviceState: ServiceState) {
        inService = serviceState.state == ServiceState.STATE_IN_SERVICE
        onSignal(level, inService)
    }
}
