package com.example.batteryvoice.speech;

import android.content.Context;
import android.speech.tts.TextToSpeech;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Process-wide Russian TextToSpeech helper. Queues phrases until the engine is
 * initialised and speaks them one after another.
 */
public final class SpeechEngine {

    private static SpeechEngine instance;

    private final Context appContext;
    private final List<String> pending = new ArrayList<String>();
    private TextToSpeech tts;
    private boolean ready;
    private boolean failed;
    private String status = "Запуск синтезатора речи…";
    private int utteranceCounter;

    public static synchronized SpeechEngine get(Context context) {
        if (instance == null) {
            instance = new SpeechEngine(context.getApplicationContext());
        }
        return instance;
    }

    private SpeechEngine(Context context) {
        appContext = context;
        init();
    }

    private void init() {
        ready = false;
        failed = false;
        status = "Запуск синтезатора речи…";
        tts = new TextToSpeech(appContext, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int code) {
                handleInit(code);
            }
        });
    }

    private synchronized void handleInit(int code) {
        if (code != TextToSpeech.SUCCESS || tts == null) {
            failed = true;
            status = "Синтезатор речи недоступен";
            pending.clear();
            return;
        }

        Locale russian = new Locale("ru", "RU");
        int result = tts.setLanguage(russian);
        if (result == TextToSpeech.LANG_MISSING_DATA
                || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            int fallback = tts.setLanguage(Locale.getDefault());
            if (fallback == TextToSpeech.LANG_MISSING_DATA
                    || fallback == TextToSpeech.LANG_NOT_SUPPORTED) {
                status = "Русский голос не установлен";
            } else {
                status = "Русский голос недоступен, используется системный";
            }
        } else {
            status = "Голос готов";
        }
        tts.setSpeechRate(0.98f);
        ready = true;

        List<String> queue = new ArrayList<String>(pending);
        pending.clear();
        for (String text : queue) {
            speakNow(text);
        }
    }

    /** Queues a phrase to be spoken. Safe to call before the engine is ready. */
    public synchronized void speak(String text) {
        if (text == null || text.trim().isEmpty()) return;
        if (failed) {
            // Try once more in case the TTS service was being installed/updated.
            failed = false;
            init();
        }
        if (ready) {
            speakNow(text);
        } else {
            pending.add(text);
        }
    }

    private void speakNow(String text) {
        utteranceCounter++;
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, "bv-" + utteranceCounter);
    }

    public synchronized String getStatus() {
        return status;
    }

    public synchronized boolean isReady() {
        return ready;
    }
}
