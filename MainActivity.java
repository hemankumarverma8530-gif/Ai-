package com.myra.ai;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.List;

/** Main screen: avatar, waveform, mic, response card, chat history, suggestions. */
public class MainActivity extends AppCompatActivity implements AIChatManager.Listener {

    private AIChatManager manager;
    private AppPrefs prefs;
    private PermissionManager permissions;

    private AvatarView avatar;
    private WaveformView waveform;
    private TextView tvTitle, tvConnection, chipPersonality, tvStatus, tvCommand, tvResponse, tvTyping;
    private ScrollView scrollResponse;
    private LinearLayout chipContainer;
    private RecyclerView rvChat;
    private EditText etInput;
    private ImageButton btnMic, btnSend, btnSettings;
    private View micGlow;
    private ChatAdapter adapter;
    private ObjectAnimator pulse;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Runnable typewriter;
    private int dotCount;
    private final Runnable dotsTick = new Runnable() {
        @Override public void run() {
            dotCount = (dotCount + 1) % 4;
            StringBuilder sb = new StringBuilder(prefs.getAssistantName()).append(" is typing");
            for (int i = 0; i < dotCount; i++) sb.append('.');
            tvTyping.setText(sb);
            ui.postDelayed(this, 350);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = new AppPrefs(this);
        manager = AIChatManager.get(this);
        permissions = new PermissionManager(this);

        avatar = findViewById(R.id.avatar);
        waveform = findViewById(R.id.waveform);
        tvTitle = findViewById(R.id.tvTitle);
        tvConnection = findViewById(R.id.tvConnection);
        chipPersonality = findViewById(R.id.chipPersonality);
        tvStatus = findViewById(R.id.tvStatus);
        tvCommand = findViewById(R.id.tvCommand);
        tvResponse = findViewById(R.id.tvResponse);
        tvTyping = findViewById(R.id.tvTyping);
        scrollResponse = findViewById(R.id.scrollResponse);
        chipContainer = findViewById(R.id.chipContainer);
        rvChat = findViewById(R.id.rvChat);
        etInput = findViewById(R.id.etInput);
        btnMic = findViewById(R.id.btnMic);
        btnSend = findViewById(R.id.btnSend);
        btnSettings = findViewById(R.id.btnSettings);
        micGlow = findViewById(R.id.micGlow);

        adapter = new ChatAdapter();
        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        rvChat.setLayoutManager(lm);
        rvChat.setAdapter(adapter);

        btnMic.setOnClickListener(v -> permissions.ensure(manager::toggleMic));
        btnSend.setOnClickListener(v -> sendTyped());
        etInput.setOnEditorActionListener((v, actionId, e) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendTyped();
                return true;
            }
            return false;
        });
        btnSettings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        chipPersonality.setOnClickListener(v -> showModesSheet());

        if (savedInstanceState == null) {
            permissions.ensure(() -> {
                if (prefs.isListenOnOpen()) manager.startActive();
                else manager.startWakeIfEnabled();
            });
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        manager.addListener(this);
        refreshAll();
    }

    @Override
    protected void onStop() {
        manager.removeListener(this);
        stopTypewriter();
        ui.removeCallbacks(dotsTick);
        super.onStop();
    }

    // ---------------------------------------------------------------- UI helpers
    private void refreshAll() {
        tvTitle.setText(prefs.getAssistantName());
        chipPersonality.setText(prefs.getPersonality().emoji + "  " + prefs.getPersonality().shortName);
        List<ChatMessage> history = manager.getHistory();
        adapter.setAll(history);
        if (adapter.getItemCount() > 0) rvChat.scrollToPosition(adapter.getItemCount() - 1);

        String lastUser = "";
        String lastAi = "";
        for (int i = history.size() - 1; i >= 0; i--) {
            ChatMessage m = history.get(i);
            if (lastAi.isEmpty() && ChatMessage.AI.equals(m.role)) lastAi = m.text;
            if (lastUser.isEmpty() && ChatMessage.USER.equals(m.role)) lastUser = m.text;
            if (!lastAi.isEmpty() && !lastUser.isEmpty()) break;
        }
        tvCommand.setText(lastUser.isEmpty() ? "" : "🎙 " + lastUser);
        tvResponse.setText(lastAi);
        buildSuggestionChips();
        updateState(manager.getState());
    }

    private void buildSuggestionChips() {
        chipContainer.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(this);
        for (String s : manager.getSuggestions()) {
            TextView chip = (TextView) inf.inflate(android.R.layout.simple_list_item_1, chipContainer, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            chip.setLayoutParams(lp);
            chip.setBackgroundResource(R.drawable.bg_chip);
            chip.setTextColor(getColor(R.color.text_primary));
            chip.setTextSize(13f);
            chip.setMinHeight(0);
            chip.setMinimumHeight(0);
            chip.setPadding(dp(14), dp(8), dp(14), dp(8));
            chip.setText(s);
            chip.setOnClickListener(v -> manager.sendText(s));
            chipContainer.addView(chip);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void sendTyped() {
        String t = etInput.getText().toString().trim();
        if (t.isEmpty()) return;
        etInput.setText("");
        manager.sendText(t);
    }

    private void showModesSheet() {
        final BottomSheetDialog dialog = new BottomSheetDialog(this);
        View v = getLayoutInflater().inflate(R.layout.bottomsheet_modes, null);
        final View gf = v.findViewById(R.id.cardGirlfriend);
        final View bf = v.findViewById(R.id.cardBoyfriend);
        final View nm = v.findViewById(R.id.cardNormal);
        PersonalityManager.Mode cur = prefs.getPersonality();
        gf.setActivated(cur == PersonalityManager.Mode.GIRLFRIEND);
        bf.setActivated(cur == PersonalityManager.Mode.BOYFRIEND);
        nm.setActivated(cur == PersonalityManager.Mode.NORMAL);
        gf.setOnClickListener(x -> selectMode(PersonalityManager.Mode.GIRLFRIEND, dialog));
        bf.setOnClickListener(x -> selectMode(PersonalityManager.Mode.BOYFRIEND, dialog));
        nm.setOnClickListener(x -> selectMode(PersonalityManager.Mode.NORMAL, dialog));
        dialog.setContentView(v);
        dialog.show();
    }

    private void selectMode(PersonalityManager.Mode m, BottomSheetDialog d) {
        prefs.setPersonality(m);
        d.dismiss();
        chipPersonality.setText(m.emoji + "  " + m.shortName);
        manager.restartSession();
        Toast.makeText(this, m.title + " on", Toast.LENGTH_SHORT).show();
    }

    private void updateState(AIChatManager.State s) {
        avatar.setState(s);
        tvConnection.setText(manager.getModeLabel());
        boolean busy = s != AIChatManager.State.IDLE && s != AIChatManager.State.WAKE_WAITING;
        btnMic.setImageResource(busy ? R.drawable.ic_stop : R.drawable.ic_mic);

        switch (s) {
            case WAKE_WAITING:
                tvStatus.setText("Say “Hey " + prefs.getAssistantName() + "”…");
                break;
            case CONNECTING: tvStatus.setText("Connecting…"); break;
            case LISTENING: tvStatus.setText("Listening…"); break;
            case THINKING: tvStatus.setText("Thinking…"); break;
            case SPEAKING: tvStatus.setText("Speaking…"); break;
            default: tvStatus.setText(R.string.tap_to_talk); break;
        }

        boolean typing = s == AIChatManager.State.THINKING || s == AIChatManager.State.CONNECTING;
        ui.removeCallbacks(dotsTick);
        if (typing) {
            tvTyping.setVisibility(View.VISIBLE);
            ui.post(dotsTick);
        } else {
            tvTyping.setVisibility(View.GONE);
        }

        if (busy) startPulse(); else stopPulse();
    }

    private void startPulse() {
        if (pulse != null && pulse.isRunning()) return;
        pulse = ObjectAnimator.ofPropertyValuesHolder(micGlow,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.25f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.25f),
                PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0.3f));
        pulse.setDuration(900);
        pulse.setRepeatCount(ObjectAnimator.INFINITE);
        pulse.setRepeatMode(ObjectAnimator.REVERSE);
        pulse.start();
    }

    private void stopPulse() {
        if (pulse != null) pulse.cancel();
        micGlow.setScaleX(1f);
        micGlow.setScaleY(1f);
        micGlow.setAlpha(1f);
    }

    private void stopTypewriter() {
        if (typewriter != null) ui.removeCallbacks(typewriter);
        typewriter = null;
        if (pulse != null) pulse.cancel();
    }

    private void typeText(final String full) {
        if (typewriter != null) ui.removeCallbacks(typewriter);
        tvResponse.setText("");
        final int[] idx = {0};
        typewriter = new Runnable() {
            @Override public void run() {
                if (idx[0] <= full.length()) {
                    tvResponse.setText(full.substring(0, idx[0]++));
                    scrollResponse.post(() -> scrollResponse.fullScroll(View.FOCUS_DOWN));
                    ui.postDelayed(this, 18);
                }
            }
        };
        ui.post(typewriter);
    }

    // ---------------------------------------------------------------- AIChatManager.Listener
    @Override public void onStateChanged(AIChatManager.State state) { updateState(state); }

    @Override public void onUserText(String text, boolean isFinal) {
        tvCommand.setText("🎙 " + text);
    }

    @Override public void onAiText(String text, boolean isFinal) {
        if (typewriter != null) ui.removeCallbacks(typewriter);
        if (isFinal && !text.contentEquals(tvResponse.getText())) {
            typeText(text);
        } else {
            tvResponse.setText(text);
            scrollResponse.post(() -> scrollResponse.fullScroll(View.FOCUS_DOWN));
        }
    }

    @Override public void onMessageAdded(ChatMessage message) {
        adapter.add(message);
        rvChat.scrollToPosition(adapter.getItemCount() - 1);
        if (ChatMessage.USER.equals(message.role)) buildSuggestionChips();
    }

    @Override public void onAudioLevel(float level) {
        avatar.setLevel(level);
        waveform.setLevel(level);
    }

    @Override public void onNotice(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        tvConnection.setText(manager.getModeLabel());
    }

    @Override public void onHistoryCleared() {
        adapter.clear();
        tvCommand.setText("");
        tvResponse.setText("");
    }
}
