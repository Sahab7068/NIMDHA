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

import java.util.List;

public class MainActivity extends AppCompatActivity {
    private static final int REQ_MIC = 101;
    private static final String GREETING =
            "Hello! Main NIMDHA HUD AI hoon. Main aapke tasks, memories aur phone actions sab handle kar sakti hoon. Bataiye kya karna hai?";

    private int state = HudCoreView.IDLE;

    private ImageView avatar;
    private HudCoreView hudCore;
    private TextView status, netStatus;
    private LinearLayout chatList;
    private ScrollView chatScroll;
    private EditText input;
    private ImageButton btnMic;

    private Speaker speaker;
    private SpeechInput speech;
    private AiClient ai;
    private CommandHandler commands;
    private ObjectAnimator pulse;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        avatar = findViewById(R.id.avatar);
        hudCore = findViewById(R.id.hudCore);
        status = findViewById(R.id.status);
        netStatus = findViewById(R.id.netStatus);
        chatList = findViewById(R.id.chatList);
        chatScroll = findViewById(R.id.chatScroll);
        input = findViewById(R.id.input);
        btnMic = findViewById(R.id.btnMic);
        ImageButton btnSend = findViewById(R.id.btnSend);
        ImageButton btnTasks = findViewById(R.id.btnTasks);
        ImageButton btnClear = findViewById(R.id.btnClear);
        ImageButton btnSettings = findViewById(R.id.btnSettings);

        speaker = new Speaker(this);
        speech = new SpeechInput(this);
        ai = new AiClient();
        commands = new CommandHandler(this);

        pulse = ObjectAnimator.ofPropertyValuesHolder(avatar,
                PropertyValuesHolder.ofFloat("scaleX", 1f, 1.05f),
                PropertyValuesHolder.ofFloat("scaleY", 1f, 1.05f));
        pulse.setDuration(750);
        pulse.setRepeatCount(ObjectAnimator.INFINITE);
        pulse.setRepeatMode(ObjectAnimator.REVERSE);

        btnMic.setOnClickListener(v -> onMic());
        btnSend.setOnClickListener(v -> sendTyped());
        btnTasks.setOnClickListener(v -> startActivity(new Intent(this, MemoryActivity.class)));
        btnSettings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        btnClear.setOnClickListener(v -> clearChat());

        findViewById(R.id.chipTasks).setOnClickListener(v -> startActivity(new Intent(this, MemoryActivity.class)));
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

        setState(HudCoreView.IDLE);
        loadPersistedChat(savedInstanceState == null);
    }

    private void loadPersistedChat(boolean speakGreetingIfNew) {
        chatList.removeAllViews();
        List<MemoryStore.ChatEntry> saved = MemoryStore.getChat(this);
        if (saved.isEmpty()) {
            addBubble(false, GREETING, false);
            if (speakGreetingIfNew && Prefs.speak(this)) {
                speaker.speak(GREETING, null);
            }
        } else {
            for (MemoryStore.ChatEntry entry : saved) {
                addBubble(entry.isUser, entry.text, false);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        speaker.refresh();
        updateTelemetry();
    }

    @Override
    protected void onPause() {
        super.onPause();
        speech.destroy();
        speaker.stop();
        if (state != HudCoreView.THINKING) {
            setState(HudCoreView.IDLE);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        speech.destroy();
        speaker.shutdown();
        ai.shutdown();
    }

    private void clearChat() {
        speaker.stop();
        MemoryStore.clearChat(this);
        chatList.removeAllViews();
        addBubble(false, GREETING, false);
        setState(HudCoreView.IDLE);
        Toast.makeText(this, "Chat history clear kar di (Tasks & Memories safe hain)", Toast.LENGTH_SHORT).show();
    }

    // ---------- Input handling ----------

    private void sendTyped() {
        String t = input.getText().toString().trim();
        if (t.isEmpty()) return;
        input.setText("");
        handleUser(t);
    }

    private void onMic() {
        if (state == HudCoreView.SPEAKING) {
            speaker.stop();
            setState(HudCoreView.IDLE);
            return;
        }
        if (state == HudCoreView.LISTENING) {
            speech.stop();
            return;
        }
        if (state == HudCoreView.THINKING) {
            Toast.makeText(this, "Processing...", Toast.LENGTH_SHORT).show();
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
        setState(HudCoreView.LISTENING);
        speech.start(Prefs.lang(this), new SpeechInput.Listener() {
            @Override public void onPartial(String text) {
                status.setText("> " + text);
            }
            @Override public void onFinal(String text) {
                setState(HudCoreView.IDLE);
                handleUser(text);
            }
            @Override public void onError(String message, boolean noMatch) {
                setState(HudCoreView.IDLE);
                status.setText("[ " + message + " ]");
            }
            @Override public void onLevel(float level) {
                hudCore.setLevel(level);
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

    // ---------- Conversation & Action Execution ----------

    private void handleUser(String text) {
        if (state == HudCoreView.THINKING) {
            Toast.makeText(this, "Pichhle sawal ka jawab aa raha hai...", Toast.LENGTH_SHORT).show();
            return;
        }
        addBubble(true, text, true);

        String local = commands.tryHandle(text);
        if (local != null) {
            updateTelemetry();
            reply(local);
            return;
        }

        updateTelemetry();
        setState(HudCoreView.THINKING);
        ai.ask(this, text, new AiClient.Callback() {
            @Override public void onResult(String rawReply, String usedProvider) {
                if (isFinishing() || isDestroyed()) return;
                String cleanReply = commands.executeAiAction(rawReply);
                if (cleanReply.isEmpty()) cleanReply = "Task execute kar diya hai.";
                updateTelemetry();
                reply(cleanReply);
            }
            @Override public void onError(String message) {
                if (isFinishing() || isDestroyed()) return;
                reply(message);
            }
        });
    }

    private void reply(String text) {
        addBubble(false, text, true);
        if (Prefs.speak(this)) {
            setState(HudCoreView.SPEAKING);
            speaker.speak(text, new Speaker.Listener() {
                @Override public void onStart() { }
                @Override public void onDone() {
                    if (isFinishing() || isDestroyed()) return;
                    setState(HudCoreView.IDLE);
                    if (Prefs.continuous(MainActivity.this)) startListening();
                }
            });
        } else {
            setState(HudCoreView.IDLE);
        }
    }

    // ---------- UI helpers ----------

    private void setState(int s) {
        state = s;
        hudCore.setState(s);
        switch (s) {
            case HudCoreView.LISTENING:
                status.setText("[ LISTENING // BOLIYE... ]");
                btnMic.setAlpha(1.0f);
                break;
            case HudCoreView.THINKING:
                status.setText("[ PROCESSING // AI CORE ACTIVE ]");
                btnMic.setAlpha(0.55f);
                break;
            case HudCoreView.SPEAKING:
                status.setText("[ SPEAKING // TAP MIC TO STOP ]");
                btnMic.setAlpha(1.0f);
                break;
            default:
                status.setText("[ CORE READY // TAP MIC OR TYPE ]");
                btnMic.setAlpha(1.0f);
        }
        if (s == HudCoreView.IDLE) {
            pulse.cancel();
            avatar.setScaleX(1f);
            avatar.setScaleY(1f);
        } else if (!pulse.isRunning()) {
            pulse.start();
        }
    }

    private void addBubble(boolean user, String text, boolean persist) {
        if (persist) {
            MemoryStore.appendChat(this, user, text);
        }
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, R.color.text_main));
        tv.setTextSize(14.5f);
        tv.setBackgroundResource(user ? R.drawable.bubble_user : R.drawable.bubble_ai);
        int pad = (int) (10 * getResources().getDisplayMetrics().density);
        tv.setPadding(pad + 4, pad, pad + 4, pad);
        tv.setTextIsSelectable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = user ? Gravity.END : Gravity.START;
        lp.topMargin = pad / 2;
        lp.bottomMargin = pad / 2;
        int side = (int) (42 * getResources().getDisplayMetrics().density);
        if (user) lp.leftMargin = side; else lp.rightMargin = side;
        chatList.addView(tv, lp);
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void updateTelemetry() {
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
        int bat = commands.getBatteryPercent();
        int tasks = MemoryStore.pendingTaskCount(this);
        int mems = MemoryStore.getMemories(this).size();
        String netLabel = online ? "ONLINE" : "OFFLINE";
        String batLabel = bat >= 0 ? (bat + "%") : "--";
        netStatus.setText("SYS: " + netLabel + " | BAT: " + batLabel + " | T:" + tasks + " M:" + mems);
        netStatus.setTextColor(ContextCompat.getColor(this, online ? R.color.emerald : R.color.alert_red));
    }
}
