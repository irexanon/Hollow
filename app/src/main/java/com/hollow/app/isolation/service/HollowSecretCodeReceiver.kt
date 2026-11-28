package com.hollow.app.isolation.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hollow.app.isolation.hook.SystemStealthHook
import com.hollow.app.isolation.model.SettingsStore

/**
 * Allows opening Hollow when hidden from launchers by dialing the user's custom
 * secret dialer code (`*#*#<CODE>#*#*`) configured in Settings.
 */
class HollowSecretCodeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == "android.provider.Telephony.SECRET_CODE" ||
            action == "android.telephony.action.SECRET_CODE"
        ) {
            val savedCode = SettingsStore.load(context).customDialerCode.filter { it.isDigit() }
            if (savedCode.isBlank()) return
            val dialedHost = intent.data?.host?.filter { it.isDigit() }.orEmpty()
            if (dialedHost == savedCode) {
                SystemStealthHook.launchHollowFromSystemUi(context)
            }
        }
    }
}
