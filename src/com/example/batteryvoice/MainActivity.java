package com.example.batteryvoice;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.example.batteryvoice.model.SpeechAction;
import com.example.batteryvoice.speech.SpeechEngine;
import com.example.batteryvoice.ui.Ui;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** BatteryVoice main screen: live battery state, switch, rules and voice tests. */
public class MainActivity extends Activity {

    private static final int REQ_NOTIFICATIONS = 101;

    private Ui.Palette p;
    private SharedPreferences prefs;

    private TextView levelView;
    private TextView statusView;
    private BatteryBar batteryBar;
    private TextView monitorStateView;
    private TextView lastPhraseView;
    private TextView lastTimeView;
    private TextView speechStatusView;
    private Switch enabledSwitch;

    private BroadcastReceiver batteryReceiver;
    private boolean receiverRegistered;
    private int currentLevel = -1;
    private boolean currentCharging;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(savedInstanceState);

        p = Ui.Palette.of(this);
        prefs = getSharedPreferences(Prefs.NAME, MODE_PRIVATE);
        if (!prefs.contains(Prefs.ENABLED)) {
            prefs.edit().putBoolean(Prefs.ENABLED, true).apply();
        }

        getWindow().setBackgroundDrawable(new ColorDrawable(p.bg));
        getWindow().setStatusBarColor(p.bg);
        getWindow().setNavigationBarColor(p.bg);
        if (!p.dark) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }

        SpeechEngine.get(this); // warm up the Russian voice early
        buildUi();

        if (prefs.getBoolean(Prefs.ENABLED, true)) {
            try {
                BatteryMonitorService.start(this);
            } catch (Throwable ignored) {
            }
        }
        requestNotificationPermissionIfNeeded();
        refreshLastSpeech();
        updateMonitorState();
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        batteryReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                updateBattery(intent);
            }
        };
        Intent sticky = registerReceiver(batteryReceiver, filter);
        receiverRegistered = true;
        if (sticky != null) {
            updateBattery(sticky);
        }
        refreshLastSpeech();
        updateMonitorState();
        if (speechStatusView != null) {
            speechStatusView.setText("Синтезатор речи: " + SpeechEngine.get(this).getStatus());
        }
    }

    @Override
    protected void onPause() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(batteryReceiver);
            } catch (Throwable ignored) {
            }
            receiverRegistered = false;
        }
        super.onPause();
    }

    // ------------------------------------------------------------------- UI

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(p.bg);
        scroll.setFillViewport(true);

        LinearLayout content = Ui.col(this);
        Ui.pad(content, this, 16, 18, 16, 24);

        TextView title = Ui.bold(this, "BatteryVoice", 22, p.fg);
        content.addView(title);

        TextView subtitle = Ui.text(this,
                "Голосовые уведомления о заряде аккумулятора", 12, p.muted);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Ui.dp(this, 2);
        subLp.bottomMargin = Ui.dp(this, 16);
        content.addView(subtitle, subLp);

        addCardToContent(content, buildBatteryCard());
        addCardToContent(content, buildToggleCard());
        addCardToContent(content, buildChargingSettingsCard());
        addCardToContent(content, buildAutostartCard());
        addCardToContent(content, buildLastPhraseCard());
        addCardToContent(content, buildTestVoiceCard());
        addCardToContent(content, buildRulesCard());

        speechStatusView = Ui.text(this, "Синтезатор речи: " + SpeechEngine.get(this).getStatus(),
                11, p.muted);
        speechStatusView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(this, 4);
        content.addView(speechStatusView, slp);

        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
    }

    private LinearLayout card() {
        LinearLayout card = Ui.col(this);
        card.setBackground(Ui.round(p.surface, p.border, this, 16));
        Ui.pad(card, this, 14, 14, 14, 14);
        return card;
    }

    private void addCardToContent(LinearLayout content, View card) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 12);
        content.addView(card, lp);
    }

    private View buildBatteryCard() {
        LinearLayout card = card();

        LinearLayout row = Ui.row(this);
        LinearLayout left = Ui.col(this);

        TextView label = Ui.text(this, "Заряд аккумулятора", 11, p.muted);
        left.addView(label);

        levelView = Ui.bold(this, "…", 40, p.fg);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = Ui.dp(this, 2);
        left.addView(levelView, llp);

        statusView = Ui.text(this, "…", 13, p.muted);
        left.addView(statusView);

        row.addView(left, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView bolt = Ui.text(this, "🔋", 34, p.muted);
        bolt.setGravity(Gravity.CENTER);
        row.addView(bolt);

        card.addView(row);

        batteryBar = new BatteryBar(this, p.border, p.accent);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 10));
        blp.topMargin = Ui.dp(this, 12);
        card.addView(batteryBar, blp);

        monitorStateView = Ui.text(this, "", 11, p.green);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = Ui.dp(this, 10);
        card.addView(monitorStateView, mlp);

        return card;
    }

    private View buildToggleCard() {
        LinearLayout card = card();
        LinearLayout row = Ui.row(this);

        LinearLayout labels = Ui.col(this);
        TextView title = Ui.bold(this, "Озвучивать события заряда", 14, p.fg);
        TextView sub = Ui.text(this,
                "Работает в фоне: разряд, подключение зарядки и пороги 35% / 95%",
                11, p.muted);
        sub.setPadding(0, Ui.dp(this, 3), 0, 0);
        labels.addView(title);
        labels.addView(sub);

        enabledSwitch = new Switch(this);
        enabledSwitch.setChecked(prefs.getBoolean(Prefs.ENABLED, true));
        enabledSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                prefs.edit().putBoolean(Prefs.ENABLED, isChecked).apply();
                if (isChecked) {
                    try {
                        BatteryMonitorService.start(MainActivity.this);
                    } catch (Throwable ignored) {
                    }
                } else {
                    stopService(new Intent(MainActivity.this, BatteryMonitorService.class));
                }
                updateMonitorState();
            }
        });

        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        labelLp.rightMargin = Ui.dp(this, 10);
        row.addView(labels, labelLp);
        row.addView(enabledSwitch);
        card.addView(row);
        return card;
    }

    private View buildChargingSettingsCard() {
        LinearLayout card = card();
        TextView label = Ui.text(this, "УВЕДОМЛЕНИЯ ПРИ ЗАРЯДКЕ", 10, p.muted);
        label.setLetterSpacing(0.08f);
        card.addView(label);

        // 35% / 95% milestones while charging
        LinearLayout milestoneRow = Ui.row(this);
        LinearLayout milestoneLabels = Ui.col(this);
        TextView milestoneTitle = Ui.bold(this, "Пороги во время зарядки", 13, p.fg);
        TextView milestoneSub = Ui.text(this,
                "«Заряд 35%» и «Я почти зарядился»", 11, p.muted);
        milestoneSub.setPadding(0, Ui.dp(this, 2), 0, 0);
        milestoneLabels.addView(milestoneTitle);
        milestoneLabels.addView(milestoneSub);

        Switch chargingSwitch = new Switch(this);
        chargingSwitch.setChecked(prefs.getBoolean(Prefs.CHARGING_NOTIFICATIONS, true));
        chargingSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                prefs.edit().putBoolean(Prefs.CHARGING_NOTIFICATIONS, isChecked).apply();
            }
        });
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mlp.rightMargin = Ui.dp(this, 10);
        milestoneRow.addView(milestoneLabels, mlp);
        milestoneRow.addView(chargingSwitch);
        LinearLayout.LayoutParams mrlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrlp.topMargin = Ui.dp(this, 10);
        card.addView(milestoneRow, mrlp);

        View divider = new View(this);
        divider.setBackgroundColor(p.border);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
        dlp.topMargin = Ui.dp(this, 12);
        card.addView(divider, dlp);

        // announcement when the charger is connected
        LinearLayout connectRow = Ui.row(this);
        LinearLayout connectLabels = Ui.col(this);
        TextView connectTitle = Ui.bold(this, "Подключение к зарядке", 13, p.fg);
        TextView connectSub = Ui.text(this,
                "Говорить фразу при подключении зарядки", 11, p.muted);
        connectSub.setPadding(0, Ui.dp(this, 2), 0, 0);
        connectLabels.addView(connectTitle);
        connectLabels.addView(connectSub);

        Switch connectSwitch = new Switch(this);
        connectSwitch.setChecked(prefs.getBoolean(Prefs.CONNECT_NOTIFICATIONS, true));
        connectSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                prefs.edit().putBoolean(Prefs.CONNECT_NOTIFICATIONS, isChecked).apply();
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.rightMargin = Ui.dp(this, 10);
        connectRow.addView(connectLabels, clp);
        connectRow.addView(connectSwitch);
        LinearLayout.LayoutParams crlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crlp.topMargin = Ui.dp(this, 12);
        card.addView(connectRow, crlp);

        TextView phraseLabel = Ui.text(this, "Фраза при подключении", 11, p.muted);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = Ui.dp(this, 12);
        card.addView(phraseLabel, plp);

        final EditText phraseInput = new EditText(this);
        String savedPhrase = prefs.getString(Prefs.CONNECT_PHRASE, Prefs.DEFAULT_CONNECT_PHRASE);
        if (savedPhrase == null || savedPhrase.trim().isEmpty()) {
            savedPhrase = Prefs.DEFAULT_CONNECT_PHRASE;
        }
        phraseInput.setText(savedPhrase);
        phraseInput.setHint(Prefs.DEFAULT_CONNECT_PHRASE);
        phraseInput.setSingleLine(true);
        phraseInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        phraseInput.setInputType(InputType.TYPE_CLASS_TEXT);
        phraseInput.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
        phraseInput.setTextColor(p.fg);
        phraseInput.setHintTextColor(p.muted);
        phraseInput.setBackground(Ui.round(p.bg, p.border, this, 10));
        phraseInput.setPadding(Ui.dp(this, 12), Ui.dp(this, 10),
                Ui.dp(this, 12), Ui.dp(this, 10));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = Ui.dp(this, 6);
        card.addView(phraseInput, ilp);

        LinearLayout buttons = Ui.row(this);
        buttons.setGravity(Gravity.END);

        TextView reset = Ui.text(this, "Сбросить", 12, p.muted);
        reset.setPadding(Ui.dp(this, 12), Ui.dp(this, 9),
                Ui.dp(this, 12), Ui.dp(this, 9));
        reset.setBackground(Ui.ripple(p.surface, this, 9, p.accentSoft));
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                phraseInput.setText(Prefs.DEFAULT_CONNECT_PHRASE);
                phraseInput.setSelection(phraseInput.getText().length());
                prefs.edit().putString(Prefs.CONNECT_PHRASE, Prefs.DEFAULT_CONNECT_PHRASE).apply();
                toast("Фраза сброшена: " + Prefs.DEFAULT_CONNECT_PHRASE);
                hideKeyboard(phraseInput);
            }
        });
        buttons.addView(reset);

        TextView save = Ui.bold(this, "Сохранить", 12, p.accent);
        save.setPadding(Ui.dp(this, 12), Ui.dp(this, 9),
                Ui.dp(this, 12), Ui.dp(this, 9));
        save.setBackground(Ui.ripple(p.accentSoft, this, 9, p.accentSoft));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String phrase = phraseInput.getText().toString().trim();
                if (phrase.isEmpty()) {
                    phrase = Prefs.DEFAULT_CONNECT_PHRASE;
                }
                prefs.edit().putString(Prefs.CONNECT_PHRASE, phrase).apply();
                phraseInput.setText(phrase);
                phraseInput.setSelection(phraseInput.getText().length());
                toast("Фраза сохранена: " + phrase);
                hideKeyboard(phraseInput);
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.leftMargin = Ui.dp(this, 8);
        buttons.addView(save, slp);

        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(this, 8);
        card.addView(buttons, blp);

        TextView hint = Ui.text(this,
                "Изменения применяются сразу; пустая фраза вернёт «Заряжаюсь».", 10, p.muted);
        hint.setPadding(0, Ui.dp(this, 2), 0, 0);
        card.addView(hint);

        return card;
    }

    private void hideKeyboard(View view) {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
            }
            view.clearFocus();
        } catch (Throwable ignored) {
        }
    }

    private View buildAutostartCard() {
        LinearLayout card = card();
        TextView label = Ui.text(this, "АВТОЗАПУСК", 10, p.muted);
        label.setLetterSpacing(0.08f);
        card.addView(label);

        // Start after reboot
        LinearLayout bootRow = Ui.row(this);
        LinearLayout bootLabels = Ui.col(this);
        TextView bootTitle = Ui.bold(this, "Загружаться после перезагрузки", 13, p.fg);
        TextView bootSub = Ui.text(this,
                "Запускать службу после включения телефона", 11, p.muted);
        bootSub.setPadding(0, Ui.dp(this, 2), 0, 0);
        bootLabels.addView(bootTitle);
        bootLabels.addView(bootSub);

        Switch bootSwitch = new Switch(this);
        bootSwitch.setChecked(prefs.getBoolean(Prefs.AUTOSTART_BOOT, true));
        bootSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                prefs.edit().putBoolean(Prefs.AUTOSTART_BOOT, isChecked).apply();
            }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blp.rightMargin = Ui.dp(this, 10);
        bootRow.addView(bootLabels, blp);
        bootRow.addView(bootSwitch);
        LinearLayout.LayoutParams brlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brlp.topMargin = Ui.dp(this, 10);
        card.addView(bootRow, brlp);

        View divider = new View(this);
        divider.setBackgroundColor(p.border);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
        dlp.topMargin = Ui.dp(this, 12);
        card.addView(divider, dlp);

        // Delay 1 minute after Android boot
        LinearLayout delayRow = Ui.row(this);
        LinearLayout delayLabels = Ui.col(this);
        TextView delayTitle = Ui.bold(this, "Через 1 минуту после загрузки Android", 13, p.fg);
        TextView delaySub = Ui.text(this,
                "Ждать 60 секунд после BOOT_COMPLETED; если выключено — запуск сразу",
                11, p.muted);
        delaySub.setPadding(0, Ui.dp(this, 2), 0, 0);
        delayLabels.addView(delayTitle);
        delayLabels.addView(delaySub);

        Switch delaySwitch = new Switch(this);
        delaySwitch.setChecked(prefs.getBoolean(Prefs.AUTOSTART_DELAYED, true));
        delaySwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                prefs.edit().putBoolean(Prefs.AUTOSTART_DELAYED, isChecked).apply();
            }
        });
        LinearLayout.LayoutParams dlp2 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        dlp2.rightMargin = Ui.dp(this, 10);
        delayRow.addView(delayLabels, dlp2);
        delayRow.addView(delaySwitch);
        LinearLayout.LayoutParams drlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        drlp.topMargin = Ui.dp(this, 12);
        card.addView(delayRow, drlp);

        // Test button: schedule a check/start in one minute
        TextView testButton = Ui.bold(this, "▶  Запустить через минуту", 12, p.accent);
        testButton.setGravity(Gravity.CENTER);
        testButton.setPadding(Ui.dp(this, 12), Ui.dp(this, 11),
                Ui.dp(this, 12), Ui.dp(this, 11));
        testButton.setBackground(Ui.ripple(p.accentSoft, this, 10, p.accentSoft));
        testButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!prefs.getBoolean(Prefs.ENABLED, true)) {
                    toast("Сначала включите озвучивание");
                    return;
                }
                try {
                    BatteryMonitorService.scheduleCheckAfter(MainActivity.this, 60_000L);
                    toast("Служба запустится и проверит заряд через минуту");
                } catch (Throwable ignored) {
                    toast("Не удалось запланировать запуск");
                }
            }
        });
        LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tblp.topMargin = Ui.dp(this, 12);
        card.addView(testButton, tblp);

        return card;
    }

    private View buildLastPhraseCard() {
        LinearLayout card = card();
        TextView label = Ui.text(this, "ПОСЛЕДНЕЕ СОБЫТИЕ", 10, p.muted);
        label.setLetterSpacing(0.08f);
        card.addView(label);

        lastPhraseView = Ui.bold(this, "Пока ничего не озвучено", 15, p.fg);
        lastPhraseView.setPadding(0, Ui.dp(this, 6), 0, 0);
        card.addView(lastPhraseView);

        lastTimeView = Ui.text(this, "", 11, p.muted);
        lastTimeView.setPadding(0, Ui.dp(this, 3), 0, 0);
        card.addView(lastTimeView);
        return card;
    }

    private View buildTestVoiceCard() {
        LinearLayout card = card();
        TextView label = Ui.text(this, "ПРОВЕРИТЬ ГОЛОС", 10, p.muted);
        label.setLetterSpacing(0.08f);
        card.addView(label);

        String[] phrases = new String[]{
                SpeechAction.CHARGE_ME_PLEASE.getPhrase(),
                SpeechAction.CHARGE_10_PERCENT.getPhrase(),
                SpeechAction.I_AM_CHARGING.getPhrase(),
                SpeechAction.CHARGE_35_PERCENT.getPhrase(),
                SpeechAction.ALMOST_CHARGED.getPhrase()
        };
        for (int i = 0; i < phrases.length; i++) {
            final String phrase = phrases[i];
            LinearLayout row = Ui.row(this);
            Ui.pad(row, this, 12, 11, 12, 11);
            row.setBackground(Ui.ripple(p.surface, p.border, this, 11, p.accentSoft));

            TextView play = Ui.text(this, "▶", 11, p.accent);
            row.addView(play);

            TextView text = Ui.text(this, phrase, 13, p.fg);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tlp.leftMargin = Ui.dp(this, 8);
            row.addView(text, tlp);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    SpeechEngine.get(MainActivity.this).speak(phrase);
                    toast("Озвучиваю: " + phrase);
                    if (speechStatusView != null) {
                        speechStatusView.setText("Синтезатор речи: "
                                + SpeechEngine.get(MainActivity.this).getStatus());
                    }
                }
            });

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i == 0) rlp.topMargin = Ui.dp(this, 10);
            else rlp.topMargin = Ui.dp(this, 6);
            card.addView(row, rlp);
        }
        return card;
    }

    private View buildRulesCard() {
        LinearLayout card = card();
        TextView label = Ui.text(this, "КОГДА ЧТО ГОВОРИТ", 10, p.muted);
        label.setLetterSpacing(0.08f);
        card.addView(label);

        String connectPhrase = prefs.getString(Prefs.CONNECT_PHRASE, Prefs.DEFAULT_CONNECT_PHRASE);
        if (connectPhrase == null || connectPhrase.trim().isEmpty()) {
            connectPhrase = Prefs.DEFAULT_CONNECT_PHRASE;
        }
        connectPhrase = connectPhrase.trim();

        String[][] rules = new String[][]{
                {"20% при разряде", "«Заряди меня, пожалуйста»"},
                {"10% при разряде", "«Заряд 10%»"},
                {"подключение к зарядке", "«" + connectPhrase + "»"},
                {"35% во время зарядки", "«Заряд 35%»"},
                {"95% во время зарядки", "«Я почти зарядился»"}
        };
        for (int i = 0; i < rules.length; i++) {
            LinearLayout row = Ui.row(this);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i == 0) rlp.topMargin = Ui.dp(this, 8);
            else rlp.topMargin = Ui.dp(this, 6);

            TextView dot = Ui.text(this, "•", 14, p.accent);
            dot.setWidth(Ui.dp(this, 14));
            row.addView(dot);

            TextView level = Ui.text(this, rules[i][0], 12, p.muted);
            level.setWidth(Ui.dp(this, 132));
            row.addView(level);

            TextView phrase = Ui.text(this, rules[i][1], 12, p.fg);
            row.addView(phrase, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            card.addView(row, rlp);
        }
        return card;
    }

    // ------------------------------------------------------------- updates

    private void updateBattery(Intent intent) {
        if (intent == null) return;
        int rawLevel = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
        if (rawLevel < 0 || scale <= 0) return;

        currentLevel = Math.round(rawLevel * 100f / scale);
        int plugged = intent.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0);
        int status = intent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS,
                android.os.BatteryManager.BATTERY_STATUS_UNKNOWN);
        currentCharging = plugged != 0
                || status == android.os.BatteryManager.BATTERY_STATUS_CHARGING
                || status == android.os.BatteryManager.BATTERY_STATUS_FULL;

        int color = currentCharging ? p.green
                : currentLevel <= 10 ? p.red
                : currentLevel <= 20 ? p.yellow
                : p.accent;

        if (levelView != null) {
            levelView.setText(currentLevel + "%");
            levelView.setTextColor(color);
        }
        if (statusView != null) {
            statusView.setText(currentCharging ? "заряжается" : "разряжается");
        }
        if (batteryBar != null) {
            batteryBar.setLevel(currentLevel, color);
        }
    }

    private void updateMonitorState() {
        if (monitorStateView == null) return;
        boolean enabled = prefs.getBoolean(Prefs.ENABLED, true);
        if (enabled) {
            monitorStateView.setText("● Служба работает в фоне · проверка каждые 5–15 минут");
            monitorStateView.setTextColor(p.green);
        } else {
            monitorStateView.setText("○ Озвучивание выключено");
            monitorStateView.setTextColor(p.muted);
        }
    }

    private void refreshLastSpeech() {
        if (lastPhraseView == null) return;
        String phrase = prefs.getString(Prefs.LAST_PHRASE, null);
        long time = prefs.getLong(Prefs.LAST_TIME, 0);
        if (phrase == null || phrase.isEmpty()) {
            lastPhraseView.setText("Пока ничего не озвучено");
            lastPhraseView.setTextColor(p.muted);
            lastTimeView.setText("");
            return;
        }
        lastPhraseView.setText("«" + phrase + "»");
        lastPhraseView.setTextColor(p.fg);
        if (time > 0) {
            SimpleDateFormat df = new SimpleDateFormat("d MMM, HH:mm:ss", new Locale("ru", "RU"));
            lastTimeView.setText(df.format(new Date(time)));
        } else {
            lastTimeView.setText("");
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            String permission = "android.permission.POST_NOTIFICATIONS";
            if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                try {
                    requestPermissions(new String[]{permission}, REQ_NOTIFICATIONS);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIFICATIONS) {
            // If denied, monitoring still works; the persistent notification
            // just stays hidden in the notification shade.
            updateMonitorState();
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    /** Simple rounded battery bar drawn without XML drawables. */
    private static final class BatteryBar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int background;
        private int color;
        private int level;
        private final float radius;

        BatteryBar(Context context, int background, int color) {
            super(context);
            this.background = background;
            this.color = color;
            this.radius = 5f * context.getResources().getDisplayMetrics().density;
        }

        void setLevel(int level, int color) {
            this.level = Math.max(0, Math.min(100, level));
            this.color = color;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            paint.setColor(background);
            canvas.drawRoundRect(0, 0, w, h, radius, radius, paint);
            if (level > 0) {
                paint.setColor(color);
                float fill = w * level / 100f;
                canvas.drawRoundRect(0, 0, Math.max(fill, radius * 2f), h, radius, radius, paint);
            }
        }
    }
}
