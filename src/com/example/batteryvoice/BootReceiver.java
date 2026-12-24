package com.example.batteryvoice;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/** Starts the foreground monitor after reboot or app update, if enabled. */
public class BootReceiver extends BroadcastReceiver {

    public static final long BOOT_DELAY_MS = 60_000L;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        boolean isBoot = Intent.ACTION_BOOT_COMPLETED.equals(action)
                || "android.intent.action.QUICKBOOT_POWERON".equals(action);
        boolean isUpdate = Intent.ACTION_MY_PACKAGE_REPLACED.equals(action);
        if (!isBoot && !isUpdate) return;

        SharedPreferences prefs = context.getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(Prefs.ENABLED, true)) return;
        if (isBoot && !prefs.getBoolean(Prefs.AUTOSTART_BOOT, true)) return;

        boolean delayed = isBoot && prefs.getBoolean(Prefs.AUTOSTART_DELAYED, true);
        try {
            BatteryMonitorService.start(context, delayed ? BOOT_DELAY_MS : 0L);
        } catch (Throwable ignored) {
            // Background start may be restricted by the system; Activity
            // opening will start the service again.
        }
    }
}
