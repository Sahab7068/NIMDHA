package com.nimdha.ai;

import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.switchmaterial.SwitchMaterial;

import java.util.Locale;

public class SettingsActivity extends AppCompatActivity {
    private static final String[] PROVIDERS = {
            Prefs.PROVIDER_AUTO,
            Prefs.PROVIDER_FREE,
            Prefs.PROVIDER_GEMINI,
            Prefs.PROVIDER_GROQ
    };
    private static final String[] MODES = {"Friendly", "Professional", "Smart", "Funny", "Learning"};

    private Spinner spProvider, spMode;
    private EditText etKey, etModel;
    private TextView tvKeyStatus, tvSpeedLabel, tvPitchLabel;
    private RadioButton rbHindi, rbEnglish;
    private SeekBar sbSpeed, sbPitch;
    private SwitchMaterial swSpeak, swContinuous;
    private AiClient tester;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        tester = new AiClient();

        spProvider = findViewById(R.id.spProvider);
        etKey = findViewById(R.id.etKey);
        etModel = findViewById(R.id.etModel);
        tvKeyStatus = findViewById(R.id.tvKeyStatus);
        tvSpeedLabel = findViewById(R.id.tvSpeedLabel);
        tvPitchLabel = findViewById(R.id.tvPitchLabel);
        rbHindi = findViewById(R.id.rbHindi);
        rbEnglish = findViewById(R.id.rbEnglish);
        spMode = findViewById(R.id.spMode);
        sbSpeed = findViewById(R.id.sbSpeed);
        sbPitch = findViewById(R.id.sbPitch);
        swSpeak = findViewById(R.id.swSpeak);
        swContinuous = findViewById(R.id.swContinuous);
        Button btnTestKey = findViewById(R.id.btnTestKey);
        Button save = findViewById(R.id.btnSave);

        ArrayAdapter<String> provAdapter = new ArrayAdapter<>(this, R.layout.spinner_item, PROVIDERS);
        provAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        spProvider.setAdapter(provAdapter);

        ArrayAdapter<String> modeAdapter = new ArrayAdapter<>(this, R.layout.spinner_item, MODES);
        modeAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        spMode.setAdapter(modeAdapter);

        String savedProv = Prefs.provider(this);
        for (int i = 0; i < PROVIDERS.length; i++) {
            if (PROVIDERS[i].equals(savedProv)) spProvider.setSelection(i);
        }

        etKey.setText(Prefs.apiKey(this));
        etModel.setText(Prefs.model(this));
        if ("en-IN".equals(Prefs.lang(this))) rbEnglish.setChecked(true);
        else rbHindi.setChecked(true);

        String mode = Prefs.mode(this);
        for (int i = 0; i < MODES.length; i++) {
            if (MODES[i].equals(mode)) spMode.setSelection(i);
        }

        int speedProg = Math.max(0, Math.min(100, Math.round((Prefs.speed(this) - 0.5f) / 1.5f * 100f)));
        int pitchProg = Math.max(0, Math.min(100, Math.round((Prefs.pitch(this) - 0.5f) / 1.5f * 100f)));
        sbSpeed.setProgress(speedProg);
        sbPitch.setProgress(pitchProg);
        updateSpeedLabel(speedProg);
        updatePitchLabel(pitchProg);

        sbSpeed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                updateSpeedLabel(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        sbPitch.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                updatePitchLabel(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });

        findViewById(R.id.chipFlash).setOnClickListener(v -> etModel.setText("gemini-2.5-flash"));
        findViewById(R.id.chipFlash20).setOnClickListener(v -> etModel.setText("gemini-2.0-flash"));
        findViewById(R.id.chipGroq).setOnClickListener(v -> etModel.setText("llama-3.3-70b-versatile"));

        swSpeak.setChecked(Prefs.speak(this));
        swContinuous.setChecked(Prefs.continuous(this));

        btnTestKey.setOnClickListener(v -> {
            btnTestKey.setEnabled(false);
            tvKeyStatus.setVisibility(View.VISIBLE);
            tvKeyStatus.setTextColor(ContextCompat.getColor(this, R.color.text_dim));
            tvKeyStatus.setText("AI connection check ho raha hai...");
            String prov = PROVIDERS[spProvider.getSelectedItemPosition()];
            tester.testKey(prov, etKey.getText().toString(), etModel.getText().toString(), new AiClient.Callback() {
                @Override public void onResult(String text, String usedProvider) {
                    if (isFinishing() || isDestroyed()) return;
                    btnTestKey.setEnabled(true);
                    tvKeyStatus.setTextColor(ContextCompat.getColor(SettingsActivity.this, R.color.emerald));
                    tvKeyStatus.setText(text);
                }
                @Override public void onError(String message) {
                    if (isFinishing() || isDestroyed()) return;
                    btnTestKey.setEnabled(true);
                    tvKeyStatus.setTextColor(ContextCompat.getColor(SettingsActivity.this, R.color.alert_red));
                    tvKeyStatus.setText(message);
                }
            });
        });

        save.setOnClickListener(v -> {
            String model = etModel.getText().toString().trim();
            if (model.isEmpty()) model = Prefs.DEFAULT_MODEL;
            Prefs.save(this,
                    PROVIDERS[spProvider.getSelectedItemPosition()],
                    etKey.getText().toString().trim(),
                    model,
                    rbEnglish.isChecked() ? "en-IN" : "hi-IN",
                    MODES[spMode.getSelectedItemPosition()],
                    progressToFactor(sbSpeed.getProgress()),
                    progressToFactor(sbPitch.getProgress()),
                    swSpeak.isChecked(),
                    swContinuous.isChecked());
            Toast.makeText(this, "HUD Settings saved", Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (tester != null) tester.shutdown();
    }

    private static float progressToFactor(int progress) {
        return 0.5f + progress / 100f * 1.5f;
    }

    private void updateSpeedLabel(int progress) {
        tvSpeedLabel.setText(String.format(Locale.ENGLISH, "Voice speed: %.1fx", progressToFactor(progress)));
    }

    private void updatePitchLabel(int progress) {
        tvPitchLabel.setText(String.format(Locale.ENGLISH, "Voice pitch: %.1fx", progressToFactor(progress)));
    }
}
