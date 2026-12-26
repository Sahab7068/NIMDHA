package com.nimdha.ai;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;

public class MainActivity extends AppCompatActivity {
    private static final int REQ_MIC = 101;
    private static final String KEY_CHAT_IS_USER = "chat_is_user";
    private static final String KEY_CHAT_TEXTS = "chat_texts";
    private static final String GREETING =
            "Hello! Main NIMDHA hoon. Bataiye, main aapki kya madad kar sakti hoon?";

    private int state = WaveView.IDLE;

    private ImageView avatar;
    private WaveView wave;
    private TextView status, netStatus, keyBanner;
    private LinearLayout chatList;
    private ScrollView chatScroll;
    private EditText input;
    private ImageButton btnMic;

    private Speaker speaker;
    private SpeechInput speech;
    private GeminiClient gemini;
    private CommandHandler commands;
    private ObjectAnimator pulse;

    private final ArrayList<Boolean> chatIsUser = new ArrayList<>();
    private final ArrayList<String> chatTexts = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        avatar = findViewById(R.id.avatar);
        wave = findViewById(R.id.wave);
        status = findViewById(R.id.status);
        netStatus = findViewById(R.id.netStatus);
        keyBanner = findViewById(R.id.keyBanner);
        chatList = findViewById(R.id.chatList);
        chatScroll = findViewById(R.id.chatScroll);
        input = findViewById(R.id.input);
        btnMic = findViewById(R.id.btnMic);
        ImageButton btnSend = findViewById(R.id.btnSend);
        ImageButton btnClear = findViewById(R.id.btnClear);
        ImageButton btnSettings = findViewById(R.id.btnSettings);

        speaker = new Speaker(this);
        speech = new SpeechInput(this);
        gemini = new GeminiClient();
        commands = new CommandHandler(this);

        pulse = ObjectAnimator.ofPropertyValuesHolder(avatar,
                PropertyValuesHolder.ofFloat("scaleX", 1f, 1.04f),
                PropertyValuesHolder.ofFloat("scaleY", 1f, 1.04f));
        pulse.setDuration(800);
        pulse.setRepeatCount(ObjectAnimator.INFINITE);
        pulse.setRepeatMode(ObjectAnimator.REVERSE);

        btnMic.setOnClickListener(v -> onMic());
        btnSend.setOnClickListener(v -> sendTyped());
        btnSettings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        keyBanner.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        btnClear.setOnClickListener(v -> clearChat());

        findViewById(R.id.chipTime).setOnClickListener(v -> handleUser("Time kya hua hai?"));
        findViewById(R.id.chipBattery).setOnClickListener(v -> handleUser("Battery status"));
        findViewById(R.id.chipTorch).setOnClickListener(v -> handleUser("Torch"));
        findViewById(R.id.chipHelp).setOnClickListener(v -> handleUser("Help"));

        input.setOnEditorActionListener((v, actionId, e) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendTyped();
                return true;
            }
            return false;
        });

        setState(WaveView.IDLE);

        if (savedInstanceState != null) {
            ArrayList<String> savedTexts = savedInstanceState.getStringArrayList(KEY_CHAT_TEXTS);
            boolean[] savedUsers = savedInstanceState.getBooleanArray(KEY_CHAT_IS_USER);
            if (savedTexts != null && savedUsers != null && savedTexts.size() == savedUsers.length) {
                for (int i = 0; i < savedTexts.size(); i++) {
                    addBubble(savedUsers[i], savedTexts.get(i));
                }
                return;
            }
        }

        addBubble(false, GREETING);
        if (Prefs.speak(this)) {
            speaker.speak(GREETING, null);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        boolean[] users = new boolean[chatIsUser.size()];
        for (int i = 0; i < chatIsUser.size(); i++) {
            users[i] = chatIsUser.get(i);
        }
        outState.putBooleanArray(KEY_CHAT_IS_USER, users);
        outState.putStringArrayList(KEY_CHAT_TEXTS, chatTexts);
    }

    @Override
    protected void onResume() {
        super.onResume();
        speaker.refresh();
        updateNetStatus();
        keyBanner.setVisibility(Prefs.hasApiKey(this) ? View.GONE : View.VISIBLE);
    }

    @Override
    protected void onPause() {
        super.onPause();
        speech.destroy();
        speaker.stop();
        if (state != WaveView.THINKING) {
            setState(WaveView.IDLE);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        speech.destroy();
        speaker.shutdown();
        gemini.shutdown();
    }

    private void clearChat() {
        speaker.stop();
        chatList.removeAllViews();
        chatIsUser.clear();
        chatTexts.clear();
        gemini.clear();
        addBubble(false, GREETING);
        setState(WaveView.IDLE);
        Toast.makeText(this, "Chat clear kar di", Toast.LENGTH_SHORT).show();
    }

    // ---------- Input handling ----------

    private void sendTyped() {
        String t = input.getText().toString().trim();
        if (t.isEmpty()) return;
        input.setText("");
        handleUser(t);
    }

    private void onMic() {
        if (state == WaveView.SPEAKING) {
            speaker.stop();
            setState(WaveView.IDLE);
            return;
        }
        if (state == WaveView.LISTENING) {
            speech.stop();
            return;
        }
        if (state == WaveView.THINKING) {
            Toast.makeText(this, "Jawab aa raha hai, thoda intezaar karein...", Toast.LENGTH_SHORT).show();
            return;
        }
        startListening();
    }

    private void startListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        if (!speech.available()) {
            Toast.makeText(this, "Is phone par speech recognition available nahi hai.", Toast.LENGTH_LONG).show();
            return;
        }
        speaker.stop();
        setState(WaveView.LISTENING);
        speech.start(Prefs.lang(this), new SpeechInput.Listener() {
            @Override public void onPartial(String text) {
                status.setText(text);
            }
            @Override public void onFinal(String text) {
                setState(WaveView.IDLE);
                handleUser(text);
            }
            @Override public void onError(String message, boolean noMatch) {
                setState(WaveView.IDLE);
                status.setText(message);
            }
            @Override public void onLevel(float level) {
                wave.setLevel(level);
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MIC) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startListening();
            } else {
                Toast.makeText(this, "Mic permission ke bina voice kaam nahi karegi. Aap type karke baat kar sakte hain.",
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    // ---------- Conversation ----------

    private void handleUser(String text) {
        if (state == WaveView.THINKING) {
            Toast.makeText(this, "Pichhle sawal ka jawab aa raha hai...", Toast.LENGTH_SHORT).show();
            return;
        }
        addBubble(true, text);

        String local = commands.tryHandle(text);
        if (local != null) {
            reply(local);
            return;
        }
        if (!Prefs.hasApiKey(this)) {
            reply("Pehle Settings mein apni Gemini API key daalein, phir main baat kar paungi.");
            return;
        }
        updateNetStatus();
        setState(WaveView.THINKING);
        gemini.ask(this, text, new GeminiClient.Callback() {
            @Override public void onResult(String t) {
                if (!isFinishing() && !isDestroyed()) reply(t);
            }
            @Override public void onError(String message) {
                if (!isFinishing() && !isDestroyed()) reply(message);
            }
        });
    }

    private void reply(String text) {
        addBubble(false, text);
        if (Prefs.speak(this)) {
            setState(WaveView.SPEAKING);
            speaker.speak(text, new Speaker.Listener() {
                @Override public void onStart() { }
                @Override public void onDone() {
                    if (isFinishing() || isDestroyed()) return;
                    setState(WaveView.IDLE);
                    if (Prefs.continuous(MainActivity.this)) startListening();
                }
            });
        } else {
            setState(WaveView.IDLE);
        }
    }

    // ---------- UI helpers ----------

    private void setState(int s) {
        state = s;
        wave.setState(s);
        switch (s) {
            case WaveView.LISTENING:
                status.setText("Sun rahi hoon...");
                btnMic.setAlpha(1.0f);
                break;
            case WaveView.THINKING:
                status.setText("Soch rahi hoon...");
                btnMic.setAlpha(0.55f);
                break;
            case WaveView.SPEAKING:
                status.setText("Bol rahi hoon... (rokne ke liye mic dabaiye)");
                btnMic.setAlpha(1.0f);
                break;
            default:
                status.setText("Mic dabaiye aur boliye");
                btnMic.setAlpha(1.0f);
        }
        if (s == WaveView.IDLE) {
            pulse.cancel();
            avatar.setScaleX(1f);
            avatar.setScaleY(1f);
        } else if (!pulse.isRunning()) {
            pulse.start();
        }
    }

    private void addBubble(boolean user, String text) {
        chatIsUser.add(user);
        chatTexts.add(text);

        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, R.color.text_main));
        tv.setTextSize(15f);
        tv.setBackgroundResource(user ? R.drawable.bubble_user : R.drawable.bubble_ai);
        int pad = (int) (10 * getResources().getDisplayMetrics().density);
        tv.setPadding(pad + 4, pad, pad + 4, pad);
        tv.setTextIsSelectable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = user ? Gravity.END : Gravity.START;
        lp.topMargin = pad / 2;
        lp.bottomMargin = pad / 2;
        int side = (int) (48 * getResources().getDisplayMetrics().density);
        if (user) lp.leftMargin = side; else lp.rightMargin = side;
        chatList.addView(tv, lp);
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void updateNetStatus() {
        boolean online = false;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                Network n = cm.getActiveNetwork();
                if (n != null) {
                    NetworkCapabilities caps = cm.getNetworkCapabilities(n);
                    online = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
                }
            }
        } catch (Exception ignored) {
        }
        netStatus.setText(online ? "● Online" : "● Offline (basic commands hi chalenge)");
        netStatus.setTextColor(ContextCompat.getColor(this, online ? R.color.cyan : R.color.violet));
    }
}
