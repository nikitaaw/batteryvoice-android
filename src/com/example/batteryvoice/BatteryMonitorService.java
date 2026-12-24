package com.example.batteryvoice;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.BatteryManager;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;

import com.example.batteryvoice.model.BatteryThresholdManager;
import com.example.batteryvoice.model.SpeechAction;
import com.example.batteryvoice.speech.SpeechEngine;

/**
 * Foreground service that checks the battery level every 15 minutes, reacts
 * immediately to charger connect/disconnect, and speaks the phrases selected
 * by {@link BatteryThresholdManager}.
 */
public class BatteryMonitorService extends Service {

    public static final String ACTION_START = "com.example.batteryvoice.action.START";
    public static final String ACTION_STOP = "com.example.batteryvoice.action.STOP";
    public static final String ACTION_CHECK = "com.example.batteryvoice.action.CHECK";
    public static final String EXTRA_DELAY_MS = "delay_ms";

    public static final long CHECK_INTERVAL_NORMAL_MS = 15L * 60L * 1000L;
    public static final long CHECK_INTERVAL_FAST_MS = 5L * 60L * 1000L;
    public static final long CHECK_INTERVAL_MS = CHECK_INTERVAL_NORMAL_MS;
    public static final int HIGH_CHARGE_LEVEL = 90;
    public static final int LOW_DISCHARGE_LEVEL = 30;

    private static final String CHANNEL_ID = "battery_voice";
    private static final int NOTIFICATION_ID = 1001;

    private SharedPreferences prefs;
    private final BatteryThresholdManager manager = new BatteryThresholdManager();
    private SpeechEngine speech;
    private NotificationManager notificationManager;
    private boolean receiverRegistered;
    private boolean initialCheckDone;
    private boolean bootDelayApplied;
    private long waitingUntil;
    private int currentLevel = -1;
    private boolean currentCharging;

    private final BroadcastReceiver powerReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            handleBroadcast(intent);
        }
    };

    public static void start(Context context) {
        start(context, 0L);
    }

    /** Starts the service; {@code bootDelayMs} delays the first battery check after boot. */
    public static void start(Context context, long bootDelayMs) {
        Intent intent = new Intent(context, BatteryMonitorService.class);
        intent.setAction(ACTION_START);
        if (bootDelayMs > 0L) {
            intent.putExtra(EXTRA_DELAY_MS, bootDelayMs);
        }
        if (Build.VERSION.SDK_INT >= 26) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    /** Schedules an extra battery check (used by the "check in one minute" button). */
    public static void scheduleCheckAfter(Context context, long delayMs) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(ALARM_SERVICE);
        if (alarmManager == null) return;
        Intent intent = new Intent(context, BatteryMonitorService.class);
        intent.setAction(ACTION_CHECK);
        PendingIntent pendingIntent = PendingIntent.getForegroundService(context, 4, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + delayMs,
                    pendingIntent);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(Prefs.NAME, MODE_PRIVATE);
        notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        speech = SpeechEngine.get(this);
        restoreManager();
        createNotificationChannel();
        startInForeground(buildNotification());
        registerPowerReceiver();
        scheduleNextCheck();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            prefs.edit().putBoolean(Prefs.ENABLED, false).apply();
            initialCheckDone = false;
            cancelCheck();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (!prefs.getBoolean(Prefs.ENABLED, true)) {
            cancelCheck();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        long extraDelay = intent == null ? 0L : intent.getLongExtra(EXTRA_DELAY_MS, 0L);
        if (extraDelay > 0L && !initialCheckDone && !bootDelayApplied) {
            bootDelayApplied = true;
            waitingUntil = SystemClock.elapsedRealtime() + extraDelay;
            scheduleCheckIn(extraDelay);
            updateNotification();
            return START_STICKY;
        }

        long now = SystemClock.elapsedRealtime();
        if (!initialCheckDone) {
            if (waitingUntil > now) {
                // Still inside the one-minute delay after Android boot;
                // reschedule in case an alarm was delivered a little early.
                scheduleCheckIn(waitingUntil - now);
                updateNotification();
                return START_STICKY;
            }
            initialCheckDone = true;
            waitingUntil = 0L;
            checkBatteryLevel();
            scheduleNextCheck();
        } else if (ACTION_CHECK.equals(action)) {
            checkBatteryLevel();
            scheduleNextCheck();
        } else {
            updateNotification();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(powerReceiver);
            } catch (Throwable ignored) {
            }
            receiverRegistered = false;
        }
        // Keep the alarm when the system restarts the sticky service, but
        // cancel it when the user switched BatteryVoice off.
        if (prefs != null && !prefs.getBoolean(Prefs.ENABLED, true)) {
            cancelCheck();
        }
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // -------------------------------------------------------- level checks

    private void registerPowerReceiver() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_POWER_CONNECTED);
        filter.addAction(Intent.ACTION_POWER_DISCONNECTED);
        registerReceiver(powerReceiver, filter);
        receiverRegistered = true;
    }

    private void handleBroadcast(Intent intent) {
        String action = intent.getAction();
        if (Intent.ACTION_POWER_CONNECTED.equals(action)) {
            handlePowerConnected();
        } else if (Intent.ACTION_POWER_DISCONNECTED.equals(action)) {
            handlePowerDisconnected();
        }
    }

    private void handlePowerConnected() {
        int stickyLevel = readStickyLevel();
        if (stickyLevel >= 0) {
            currentLevel = stickyLevel;
        }
        currentCharging = true;
        SpeechAction action = manager.onPowerConnected();
        saveManager();
        if (prefs.getBoolean(Prefs.CONNECT_NOTIFICATIONS, true)) {
            String phrase = prefs.getString(Prefs.CONNECT_PHRASE, Prefs.DEFAULT_CONNECT_PHRASE);
            if (phrase == null || phrase.trim().isEmpty()) {
                phrase = Prefs.DEFAULT_CONNECT_PHRASE;
            }
            announce(action, phrase.trim());
        }
        updateNotification();
        if (initialCheckDone) {
            scheduleNextCheck();
        }
    }

    private void handlePowerDisconnected() {
        int stickyLevel = readStickyLevel();
        if (stickyLevel >= 0) {
            currentLevel = stickyLevel;
        }
        currentCharging = false;
        manager.onPowerDisconnected();
        saveManager();
        updateNotification();
        if (initialCheckDone) {
            scheduleNextCheck();
        }
    }

    /** Reads the current battery level via a sticky broadcast, without listening for changes. */
    private void checkBatteryLevel() {
        Intent sticky = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sticky != null) {
            handleBatteryIntent(sticky);
        } else {
            updateNotification();
        }
    }

    private int readStickyLevel() {
        Intent sticky = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sticky == null) return -1;
        int rawLevel = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (rawLevel < 0 || scale <= 0) return -1;
        return Math.round(rawLevel * 100f / scale);
    }

    private PendingIntent checkPendingIntent() {
        Intent intent = new Intent(this, BatteryMonitorService.class);
        intent.setAction(ACTION_CHECK);
        return PendingIntent.getForegroundService(this, 2, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void scheduleNextCheck() {
        scheduleCheckIn(currentCheckIntervalMs());
    }

    /**
     * Charging at >= 90% and discharging at <= 30% are checked every 5 minutes;
     * all other states use 15 minutes.
     */
    private long currentCheckIntervalMs() {
        if (currentLevel >= 0) {
            if (currentCharging && currentLevel >= HIGH_CHARGE_LEVEL) {
                return CHECK_INTERVAL_FAST_MS;
            }
            if (!currentCharging && currentLevel <= LOW_DISCHARGE_LEVEL) {
                return CHECK_INTERVAL_FAST_MS;
            }
        }
        return CHECK_INTERVAL_NORMAL_MS;
    }

    private void scheduleCheckIn(long delayMs) {
        AlarmManager alarmManager = (AlarmManager) getSystemService(ALARM_SERVICE);
        if (alarmManager == null) return;
        long triggerAt = SystemClock.elapsedRealtime() + delayMs;
        try {
            alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAt,
                    checkPendingIntent());
        } catch (Throwable ignored) {
        }
    }

    private void cancelCheck() {
        AlarmManager alarmManager = (AlarmManager) getSystemService(ALARM_SERVICE);
        if (alarmManager == null) return;
        try {
            alarmManager.cancel(checkPendingIntent());
        } catch (Throwable ignored) {
        }
    }

    private void handleBatteryIntent(Intent intent) {
        int rawLevel = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (rawLevel < 0 || scale <= 0) return;

        int percent = Math.round(rawLevel * 100f / scale);
        boolean charging = isCharging(intent);
        currentLevel = percent;
        currentCharging = charging;

        if (!manager.isInitialized()) {
            // First reading only establishes a baseline, no phrase on startup.
            manager.initialize(percent, charging);
            saveManager();
            updateNotification();
            return;
        }

        SpeechAction action = manager.updateState(percent, charging);
        saveManager();
        announce(action, null);
        updateNotification();
    }

    private static boolean isCharging(Intent intent) {
        int plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS,
                BatteryManager.BATTERY_STATUS_UNKNOWN);
        return plugged != 0
                || status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;
    }

    private void announce(SpeechAction action, String phraseOverride) {
        if (action == null || action == SpeechAction.NONE || !action.shouldSpeak()) return;

        // While charging, the 35% and 95% milestones can be switched off.
        if ((action == SpeechAction.CHARGE_35_PERCENT || action == SpeechAction.ALMOST_CHARGED)
                && !prefs.getBoolean(Prefs.CHARGING_NOTIFICATIONS, true)) {
            return;
        }

        String phrase = phraseOverride != null ? phraseOverride : action.getPhrase();
        if (phrase == null || phrase.trim().isEmpty()) return;
        phrase = phrase.trim();

        speech.speak(phrase);
        prefs.edit()
                .putString(Prefs.LAST_PHRASE, phrase)
                .putLong(Prefs.LAST_TIME, System.currentTimeMillis())
                .putString(Prefs.LAST_LEVEL_SPOKEN, action.name())
                .apply();
    }

    // -------------------------------------------------------- notification

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < 26 || notificationManager == null) return;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "Озвучивание заряда",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("BatteryVoice следит за зарядом аккумулятора");
        notificationManager.createNotificationChannel(channel);
    }

    private void startInForeground(Notification notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private Notification buildNotification() {
        String text;
        if (waitingUntil > SystemClock.elapsedRealtime()) {
            text = "Запуск через минуту после загрузки…";
        } else if (currentLevel < 0) {
            text = "Слежу за зарядом · каждые 15 минут";
        } else if (currentCharging) {
            text = "Заряжается · " + currentLevel + "%";
        } else {
            text = "Разряжается · " + currentLevel + "%";
        }

        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stop = new Intent(this, BatteryMonitorService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
                .setContentTitle("BatteryVoice")
                .setContentText(text)
                .setContentIntent(openPi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Выключить", stopPi)
                .build();
    }

    private void updateNotification() {
        if (notificationManager == null) return;
        try {
            notificationManager.notify(NOTIFICATION_ID, buildNotification());
        } catch (Throwable ignored) {
        }
    }

    // --------------------------------------------------------- persistence

    private void restoreManager() {
        if (!prefs.getBoolean(Prefs.INITIALIZED, false)) return;
        manager.restore(
                true,
                prefs.getInt(Prefs.LAST_LEVEL, -1),
                prefs.getBoolean(Prefs.CHARGING, false),
                prefs.getBoolean(Prefs.FIRED_20, false),
                prefs.getBoolean(Prefs.FIRED_10, false),
                prefs.getBoolean(Prefs.FIRED_35, false),
                prefs.getBoolean(Prefs.FIRED_95, false));
        currentLevel = manager.getLastLevel();
        currentCharging = manager.isCharging();
    }

    private void saveManager() {
        prefs.edit()
                .putBoolean(Prefs.INITIALIZED, manager.isInitialized())
                .putInt(Prefs.LAST_LEVEL, manager.getLastLevel())
                .putBoolean(Prefs.CHARGING, manager.isCharging())
                .putBoolean(Prefs.FIRED_20, manager.isFired20())
                .putBoolean(Prefs.FIRED_10, manager.isFired10())
                .putBoolean(Prefs.FIRED_35, manager.isFired35())
                .putBoolean(Prefs.FIRED_95, manager.isFired95())
                .apply();
    }
}
