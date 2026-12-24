package com.example.batteryvoice;

/** SharedPreferences names used by the app and service. */
public final class Prefs {
    public static final String NAME = "battery_voice";

    public static final String ENABLED = "enabled";
    public static final String AUTOSTART_BOOT = "autostart_boot";
    public static final String AUTOSTART_DELAYED = "autostart_delayed";
    public static final String CHARGING_NOTIFICATIONS = "charging_notifications";
    public static final String CONNECT_NOTIFICATIONS = "connect_notifications";
    public static final String CONNECT_PHRASE = "connect_phrase";
    public static final String DEFAULT_CONNECT_PHRASE = "Заряжаюсь";
    public static final String INITIALIZED = "manager_initialized";
    public static final String LAST_LEVEL = "manager_last_level";
    public static final String CHARGING = "manager_charging";
    public static final String FIRED_20 = "manager_fired_20";
    public static final String FIRED_10 = "manager_fired_10";
    public static final String FIRED_35 = "manager_fired_35";
    public static final String FIRED_95 = "manager_fired_95";

    public static final String LAST_PHRASE = "last_phrase";
    public static final String LAST_TIME = "last_time";
    public static final String LAST_LEVEL_SPOKEN = "last_level_spoken";

    private Prefs() {
    }
}
