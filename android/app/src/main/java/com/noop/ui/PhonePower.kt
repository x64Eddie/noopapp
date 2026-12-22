package com.noop.ui

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager

/**
 * Whether the PHONE (not the strap) is plugged in, from a one-shot read of the sticky ACTION_BATTERY_CHANGED
 * intent, so no receiver lifecycle. Plugged rather than charging: a full battery on the charger stops reporting
 * charging but is still on power. False when unreadable, so a caller gating heavy work on it waits.
 */
internal object PhonePower {
    fun isOnExternalPower(context: Context): Boolean = runCatching {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    }.getOrDefault(false)

    /** The idle scoring backstop only pays off when someone can see it (screen on) or it is free (on power). */
    internal fun shouldRunIdleRescore(screenOn: Boolean, onPower: Boolean): Boolean = screenOn || onPower

    /** Unreadable power manager counts as screen on, so a failed read never starves scoring. */
    fun allowsIdleRescore(context: Context): Boolean = shouldRunIdleRescore(
        screenOn = runCatching {
            (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
        }.getOrDefault(true),
        onPower = isOnExternalPower(context),
    )
}
