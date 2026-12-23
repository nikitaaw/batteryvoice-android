package com.example.batteryvoice.model;

/**
 * What BatteryVoice should say (if anything) after a battery or power event.
 */
public enum SpeechAction {
    NONE(null),
    CHARGE_ME_PLEASE("Заряди меня, пожалуйста"),
    CHARGE_10_PERCENT("Заряд 10%"),
    I_AM_CHARGING("Заряжаюсь"),
    CHARGE_35_PERCENT("Заряд 35%"),
    ALMOST_CHARGED("Я почти зарядился");

    private final String phrase;

    SpeechAction(String phrase) {
        this.phrase = phrase;
    }

    /** Russian phrase to speak, or null for {@link #NONE}. */
    public String getPhrase() {
        return phrase;
    }

    public boolean shouldSpeak() {
        return phrase != null;
    }

    // Aliases with alternative natural names, kept for callers/tests that use them.
    public static final SpeechAction CHARGE_20_PERCENT = CHARGE_ME_PLEASE;
    public static final SpeechAction CHARGE_95_PERCENT = ALMOST_CHARGED;
    public static final SpeechAction ALMOST_FULL = ALMOST_CHARGED;
    public static final SpeechAction I_AM_ALMOST_CHARGED = ALMOST_CHARGED;
    public static final SpeechAction NEARLY_CHARGED = ALMOST_CHARGED;
    public static final SpeechAction CHARGING = I_AM_CHARGING;
}
