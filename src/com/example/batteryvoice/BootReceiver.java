package com.example.batteryvoice;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/** Starts the foreground monitor after reboot or app update, if enabled. */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                && !"android.intent.action.QUICKBOOT_POWERON".equals(action)) {
            return;
        }
        SharedPreferences prefs = context.getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE);
        if (prefs.getBoolean(Prefs.ENABLED, true)) {
            try {
                BatteryMonitorService.start(context);
            } catch (Throwable ignored) {
                // Background start may be restricted by the system; Activity
                // opening will start the service again.
            }
        }
    }
}
