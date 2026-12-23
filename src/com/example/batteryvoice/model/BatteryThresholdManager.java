package com.example.batteryvoice.model;

/**
 * Pure state machine deciding which speech action to announce for a battery
 * level and charging state.
 *
 * <ul>
 *   <li>Discharging: 20% -> "Заряди меня, пожалуйста", 10% -> "Заряд 10%" (once per crossing).</li>
 *   <li>Charger connected: "Заряжаюсь" (every connection event).</li>
 *   <li>Charging: 35% -> "Заряд 35%", 95% -> "Я почти зарядился" (once per crossing).</li>
 *   <li>While charging, low-battery warnings are suppressed.</li>
 * </ul>
 */
public class BatteryThresholdManager {

    public static final int LOW_LEVEL = 20;
    public static final int CRITICAL_LEVEL = 10;
    public static final int CHARGE_35_LEVEL = 35;
    public static final int CHARGE_95_LEVEL = 95;

    private boolean initialized;
    private int lastLevel = -1;
    private boolean charging;

    private boolean fired20;
    private boolean fired10;
    private boolean fired35;
    private boolean fired95;

    public BatteryThresholdManager() {
    }

    /**
     * Sets the initial battery state. Thresholds already passed at startup are
     * treated as already handled so opening the app does not immediately speak.
     */
    public void initialize(int level, boolean charging) {
        int clamped = clamp(level);
        this.initialized = true;
        this.lastLevel = clamped;
        this.charging = charging;
        this.fired20 = clamped <= LOW_LEVEL;
        this.fired10 = clamped <= CRITICAL_LEVEL;
        this.fired35 = charging && clamped >= CHARGE_35_LEVEL;
        this.fired95 = charging && clamped >= CHARGE_95_LEVEL;
    }

    /**
     * Processes a battery level update and returns the phrase to speak.
     */
    public SpeechAction updateState(int level, boolean charging) {
        int clamped = clamp(level);

        if (!initialized) {
            initialize(clamped, charging);
            return SpeechAction.NONE;
        }

        boolean wasCharging = this.charging;
        this.charging = charging;

        // If charging has just begun at a level above a milestone, do not
        // announce that milestone retroactively (e.g. plugged in at 80%).
        if (charging && !wasCharging) {
            if (clamped > CHARGE_35_LEVEL) {
                fired35 = true;
            }
            if (clamped > CHARGE_95_LEVEL) {
                fired95 = true;
            }
        }

        // Rearm thresholds as the battery moves back across them.
        if (clamped > LOW_LEVEL) {
            fired20 = false;
        }
        if (clamped > CRITICAL_LEVEL) {
            fired10 = false;
        }
        if (clamped < CHARGE_35_LEVEL) {
            fired35 = false;
        }
        if (clamped < CHARGE_95_LEVEL) {
            fired95 = false;
        }

        SpeechAction action = SpeechAction.NONE;

        if (charging) {
            // While charging, low-battery alerts are suppressed.
            if (clamped >= CHARGE_95_LEVEL && !fired95) {
                fired95 = true;
                fired35 = true;
                action = SpeechAction.ALMOST_CHARGED;
            } else if (clamped >= CHARGE_35_LEVEL && !fired35) {
                fired35 = true;
                action = SpeechAction.CHARGE_35_PERCENT;
            }
        } else {
            if (clamped <= CRITICAL_LEVEL && !fired10) {
                fired10 = true;
                fired20 = true;
                action = SpeechAction.CHARGE_10_PERCENT;
            } else if (clamped <= LOW_LEVEL && !fired20) {
                fired20 = true;
                action = SpeechAction.CHARGE_ME_PLEASE;
            }
        }

        this.lastLevel = clamped;
        return action;
    }

    /**
     * Called whenever the charger is connected. Always returns the charging
     * announcement.
     */
    public SpeechAction onPowerConnected() {
        this.charging = true;
        if (initialized) {
            if (lastLevel > CHARGE_35_LEVEL) {
                fired35 = true;
            }
            if (lastLevel > CHARGE_95_LEVEL) {
                fired95 = true;
            }
        }
        return SpeechAction.I_AM_CHARGING;
    }

    /**
     * Called when the charger is disconnected.
     */
    public SpeechAction onPowerDisconnected() {
        this.charging = false;
        return SpeechAction.NONE;
    }

    // ----------------------------------------------------------- persistence

    public boolean isInitialized() {
        return initialized;
    }

    public int getLastLevel() {
        return lastLevel;
    }

    public boolean isCharging() {
        return charging;
    }

    public boolean isFired20() {
        return fired20;
    }

    public boolean isFired10() {
        return fired10;
    }

    public boolean isFired35() {
        return fired35;
    }

    public boolean isFired95() {
        return fired95;
    }

    /** Restores a snapshot persisted by a previous process run. */
    public void restore(boolean initialized, int lastLevel, boolean charging,
                        boolean fired20, boolean fired10, boolean fired35, boolean fired95) {
        this.initialized = initialized;
        this.lastLevel = clamp(lastLevel);
        this.charging = charging;
        this.fired20 = fired20;
        this.fired10 = fired10;
        this.fired35 = fired35;
        this.fired95 = fired95;
    }

    public void reset() {
        initialized = false;
        lastLevel = -1;
        charging = false;
        fired20 = false;
        fired10 = false;
        fired35 = false;
        fired95 = false;
    }

    private static int clamp(int level) {
        if (level < 0) return 0;
        if (level > 100) return 100;
        return level;
    }
}
