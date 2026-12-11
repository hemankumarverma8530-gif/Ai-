package com.myra.ai;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

/** Settings screen: personality, language, voice model, speed/pitch, toggles, API key. */
public class SettingsActivity extends AppCompatActivity {

    private AppPrefs prefs;
    private AIChatManager manager;

    private TextView tvName, tvPersonality, tvLanguage, tvStyle, tvVoiceModel, tvVoice, tvApiKey, tvBattery;
    private TextView tvSpeedLabel, tvPitchLabel;
    private SeekBar seekSpeed, seekPitch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        prefs = new AppPrefs(this);
        manager = AIChatManager.get(this);

        tvName = findViewById(R.id.tvNameValue);
        tvPersonality = findViewById(R.id.tvPersonalityValue);
        tvLanguage = findViewById(R.id.tvLanguageValue);
        tvStyle = findViewById(R.id.tvStyleValue);
        tvVoiceModel = findViewById(R.id.tvVoiceModelValue);
        tvVoice = findViewById(R.id.tvVoiceValue);
        tvApiKey = findViewById(R.id.tvApiKeyValue);
        tvBattery = findViewById(R.id.tvBatteryValue);
        tvSpeedLabel = findViewById(R.id.tvSpeedLabel);
        tvPitchLabel = findViewById(R.id.tvPitchLabel);
        seekSpeed = findViewById(R.id.seekSpeed);
        seekPitch = findViewById(R.id.seekPitch);

        findViewById(R.id.rowName).setOnClickListener(v -> editName());
        findViewById(R.id.rowPersonality).setOnClickListener(v -> pickPersonality());
        findViewById(R.id.rowLanguage).setOnClickListener(v -> pickLanguage());
        findViewById(R.id.rowStyle).setOnClickListener(v -> pickStyle());
        findViewById(R.id.rowVoiceModel).setOnClickListener(v -> pickVoiceModel());
        findViewById(R.id.rowVoice).setOnClickListener(v -> pickVoice());
        findViewById(R.id.rowApiKey).setOnClickListener(v -> editApiKey());
        findViewById(R.id.rowBattery).setOnClickListener(v -> batterySettings());
        findViewById(R.id.btnClearHistory).setOnClickListener(v -> {
            manager.clearHistory();
            Toast.makeText(this, "History clear ho gayi", Toast.LENGTH_SHORT).show();
        });

        bindSeek(seekSpeed, true);
        bindSeek(seekPitch, false);
        bindSwitches();
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        tvName.setText(prefs.getAssistantName());
        tvPersonality.setText(prefs.getPersonality().title);
        tvLanguage.setText(languageLabel(prefs.getLanguage()));
        tvStyle.setText(capitalize(prefs.getStyle()));
        tvVoiceModel.setText(prefs.getVoiceModel().label);
        tvVoice.setText(prefs.getVoice());
        tvApiKey.setText(prefs.getApiKey().isEmpty() ? "Not set (offline only)" : "Set ✔");
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean ignoring = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        tvBattery.setText(ignoring ? "Unrestricted ✔" : "Optimized (background listening ruk sakti hai)");
        seekSpeed.setProgress(Math.round((prefs.getSpeed() - 0.5f) * 100f));
        seekPitch.setProgress(Math.round((prefs.getPitch() - 0.5f) * 100f));
        updateSeekLabels();
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private String languageLabel(String l) {
        switch (l) {
            case AppPrefs.LANG_ENGLISH: return "English";
            case AppPrefs.LANG_HINDI: return "Hindi";
            default: return "Hinglish";
        }
    }

    private void updateSeekLabels() {
        tvSpeedLabel.setText(getString(R.string.voice_speed) + ": " + String.format("%.2fx", 0.5f + seekSpeed.getProgress() / 100f));
        tvPitchLabel.setText(getString(R.string.voice_pitch) + ": " + String.format("%.2f", 0.5f + seekPitch.getProgress() / 100f));
    }

    private void bindSeek(SeekBar bar, boolean speed) {
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) { updateSeekLabels(); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) {
                float v = 0.5f + s.getProgress() / 100f;
                if (speed) prefs.setSpeed(v); else prefs.setPitch(v);
                manager.onSettingsChanged();
            }
        });
    }

    private void bindSwitches() {
        bindSwitch(R.id.swDark, prefs.isDark(), checked -> {
            prefs.setDark(checked);
            AppCompatDelegate.setDefaultNightMode(checked
                    ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
        });
        bindSwitch(R.id.swOffline, prefs.isOfflineOnly(), checked -> {
            prefs.setOfflineOnly(checked);
            manager.onSettingsChanged();
        });
        bindSwitch(R.id.swAutoSpeak, prefs.isAutoSpeak(), checked -> prefs.setAutoSpeak(checked));
        bindSwitch(R.id.swWake, prefs.isWakeEnabled(), checked -> {
            prefs.setWakeEnabled(checked);
            manager.onSettingsChanged();
        });
        bindSwitch(R.id.swContinuous, prefs.isContinuous(), checked -> prefs.setContinuous(checked));
        bindSwitch(R.id.swListenOpen, prefs.isListenOnOpen(), checked -> prefs.setListenOnOpen(checked));
    }

    private interface OnChecked { void run(boolean checked); }

    private void bindSwitch(int id, boolean initial, OnChecked cb) {
        MaterialSwitch sw = findViewById(id);
        sw.setChecked(initial);
        sw.setOnCheckedChangeListener((b, checked) -> cb.run(checked));
    }

    // ---------------------------------------------------------------- dialogs
    private void editName() {
        final EditText input = new EditText(this);
        input.setText(prefs.getAssistantName());
        input.setSelectAllOnFocus(true);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.row_name)
                .setView(pad(input))
                .setPositiveButton("Save", (d, w) -> {
                    String n = input.getText().toString().trim();
                    if (!n.isEmpty()) {
                        prefs.setAssistantName(n);
                        manager.onSettingsChanged();
                        manager.restartSession();
                        refresh();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void pickPersonality() {
        final PersonalityManager.Mode[] modes = PersonalityManager.Mode.values();
        String[] labels = new String[modes.length];
        int checked = 0;
        for (int i = 0; i < modes.length; i++) {
            labels[i] = modes[i].emoji + "  " + modes[i].title;
            if (modes[i] == prefs.getPersonality()) checked = i;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.row_personality)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    prefs.setPersonality(modes[which]);
                    manager.restartSession();
                    d.dismiss();
                    refresh();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void pickLanguage() {
        final String[] values = {AppPrefs.LANG_HINGLISH, AppPrefs.LANG_ENGLISH, AppPrefs.LANG_HINDI};
        final String[] labels = {"Hinglish", "English", "Hindi"};
        int checked = 0;
        for (int i = 0; i < values.length; i++) if (values[i].equals(prefs.getLanguage())) checked = i;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.row_language)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    prefs.setLanguage(values[which]);
                    manager.onSettingsChanged();
                    manager.restartSession();
                    d.dismiss();
                    refresh();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void pickStyle() {
        final String[] values = {AppPrefs.STYLE_SHORT, AppPrefs.STYLE_BALANCED, AppPrefs.STYLE_DETAILED};
        final String[] labels = {"Short", "Balanced", "Detailed"};
        int checked = 1;
        for (int i = 0; i < values.length; i++) if (values[i].equals(prefs.getStyle())) checked = i;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.row_style)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    prefs.setStyle(values[which]);
                    manager.restartSession();
                    d.dismiss();
                    refresh();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    /** Teeno Gemini voice models yahin se chunte hain. */
    private void pickVoiceModel() {
        final VoiceModel[] models = VoiceModel.values();
        String[] labels = new String[models.length];
        int checked = 0;
        for (int i = 0; i < models.length; i++) {
            labels[i] = models[i].label;
            if (models[i] == prefs.getVoiceModel()) checked = i;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.row_voice_model)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    prefs.setVoiceModel(models[which]);
                    manager.restartSession();   // naye model se naya session
                    d.dismiss();
                    refresh();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void pickVoice() {
        final String[] voices = PersonalityManager.VOICES;
        int checked = 0;
        for (int i = 0; i < voices.length; i++) if (voices[i].equals(prefs.getVoice())) checked = i;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.row_voice)
                .setSingleChoiceItems(voices, checked, (d, which) -> {
                    prefs.setVoice(voices[which]);
                    manager.restartSession();
                    d.dismiss();
                    refresh();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void editApiKey() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint("AIza…");
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.row_api_key)
                .setMessage("Key encrypted storage me save hoti hai. Khali chhodo to local.properties wali key use hogi.")
                .setView(pad(input))
                .setPositiveButton("Save", (d, w) -> {
                    boolean ok = prefs.setApiKey(input.getText().toString());
                    Toast.makeText(this, ok ? "Key save ho gayi" : "Key save nahi ho payi", Toast.LENGTH_SHORT).show();
                    refresh();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void batterySettings() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
            Toast.makeText(this, "Battery optimization pehle se off hai", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (RuntimeException e) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        }
    }

    private View pad(View v) {
        FrameLayout f = new FrameLayout(this);
        int p = Math.round(24 * getResources().getDisplayMetrics().density);
        f.setPadding(p, p / 2, p, 0);
        f.addView(v);
        return f;
    }
}
