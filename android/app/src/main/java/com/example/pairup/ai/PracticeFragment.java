package com.example.pairup.ai;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.SpeechRecognizer;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.chat.ChatTranslation;
import com.example.pairup.core.SettingsPrefs;
import com.example.pairup.network.ApiModels.AiHintSuggestion;
import com.example.pairup.network.ApiModels.AiScenario;

import java.util.List;
import java.util.Locale;

/**
 * Màn luyện nói với gia sư AI - Figma 417:3049, 417:3097, 417:3241, 417:3344, 417:3415.
 *
 * <p>Một màn đổi trạng thái theo lượt: gia sư nói câu mở đầu (TTS) → người học bấm micro và nói (STT hiện chữ trực tiếp + sóng âm) → xác nhận →
 * gia sư NGHĨ rồi đáp TỪNG CÂU (câu nào đến là hiện và đọc ngay) → thẻ sửa lỗi dạng chữ (không đọc). Nút "Tôi nên nói gì?" hiện gợi ý.</p>
 *
 * <p>Toàn bộ phần nói chuyện với server nằm ở {@link AiPracticeViewModel}; màn này chỉ nghe, đọc và vẽ.</p>
 */
public class PracticeFragment extends Fragment {

    /** Mã chủ đề của server (ví dụ ordering_food). Có thể thiếu khi tiếp tục buổi cũ. */
    public static final String ARG_TOPIC_ID = "topicId";
    /** Tên chủ đề để hiện ở tiêu đề (dùng khi chủ đề chưa có trong bộ nhớ đệm). */
    public static final String ARG_TOPIC_NAME = "topicName";
    /** Mã buổi cũ cần tiếp tục; thiếu thì bắt đầu buổi mới. */
    public static final String ARG_RESUME_SESSION_ID = "resumeSessionId";

    private enum State {
        IDLE,
        LISTENING,
        CONFIRMING,
        /** Đã gửi lời người học, gia sư đang nghĩ hoặc đang đáp. */
        THINKING,
        /** Gia sư đáp xong. */
        FEEDBACK
    }

    private AiPracticeViewModel viewModel;
    private String topicName = "";

    private AndroidTtsPlayer tts;
    private AndroidSpeechInput speech;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private State state = State.IDLE;
    private boolean ttsWarned;
    private boolean cancelRequested;
    /** Câu kế tiếp cần đọc có thay hàng đợi không (câu đầu của lượt thay, các câu sau nối thêm). */
    private boolean flushNext = true;
    /** Câu gia sư nói gần nhất: hiện ở bong bóng trên cùng và đọc lại khi bấm "nghe lại". */
    private String lastAiLine = "";
    /** Hai công tắc ở màn Giọng gia sư AI: hiện chữ tiếng Anh gia sư nói, hiện bản dịch tiếng Việt bên dưới. */
    private boolean showSubtitle = true;
    private boolean showTranslation;
    private boolean openingShown;
    private final SpeechTimer speechTimer = new SpeechTimer();
    /** Số giây nói của câu đang chờ xác nhận; chốt ngay lúc nhận dạng xong, không phụ thuộc lúc bấm xác nhận. */
    private double spokenSeconds;
    @Nullable
    private Float lastConfidence;
    private boolean startDialogShown;
    private boolean limitDialogShown;

    private LinearLayout llHistory;
    private int shownHistoryVersion;
    private TextView tvTimer;
    private TextView tvAiMessage;
    private TextView tvIdleHint;
    private TextView tvAnswerTitle;
    private TextView tvAnswerText;
    private TextView tvCorrectionText;
    private TextView tvCorrectionNote;
    private TextView tvAiReply;
    private TextView tvHint;
    private TextView btnSuggest;
    private View llAnswer;
    private View llCorrection;
    private View llHints;
    private LinearLayout llHintItems;
    private TextView tvHintsTitle;
    private View flActions;
    private View btnConfirm;
    private View btnRetry;
    private View btnReplay;
    private FrameLayout btnMic;
    private ImageView ivMic;
    private WaveformView wvAudio;
    private ScrollView scrollView;
    private PulseRingsView pulseRings;

    private final ActivityResultLauncher<String> micPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    startListening();
                } else {
                    toast(R.string.practice_stt_denied);
                }
            });

    private final Runnable timerTick = new Runnable() {
        @Override
        public void run() {
            if (tvTimer != null && viewModel != null) {
                AiPracticeViewModel.Model m = viewModel.current();
                tvTimer.setText(m.status == AiPracticeViewModel.Model.STARTING || m.startedAtElapsed == 0
                        ? timerLabel(0)
                        : timerLabel((SystemClock.elapsedRealtime() - m.startedAtElapsed) / 1000L));
            }
            handler.postDelayed(this, 500L);
        }
    };

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle args = getArguments();
        String topicId = args == null ? null : args.getString(ARG_TOPIC_ID);
        String resumeId = args == null ? null : args.getString(ARG_RESUME_SESSION_ID);
        String passedName = args == null ? null : args.getString(ARG_TOPIC_NAME);
        AiScenario scenario = AiScenarios.find(topicId);
        topicName = scenario != null && scenario.title != null ? scenario.title
                : passedName != null ? passedName : getString(R.string.practice_default_title);

        viewModel = new ViewModelProvider(this).get(AiPracticeViewModel.class);
        // Tiếp tục buổi cũ: server lấy chủ đề từ buổi cũ nên mã chủ đề có thể rỗng.
        viewModel.init(topicId == null ? "" : topicId, resumeId);

        tts = new AndroidTtsPlayer(requireContext(), voiceRate(requireContext()));
        speech = new AndroidSpeechInput(requireContext(), new SpeechCallback());
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_practice, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        tvTimer = view.findViewById(R.id.tv_timer);
        llHistory = view.findViewById(R.id.ll_history);
        shownHistoryVersion = 0;      // view mới thì vẽ lại từ đầu
        openingShown = false;
        tvAiMessage = view.findViewById(R.id.tv_ai_message);
        tvIdleHint = view.findViewById(R.id.tv_idle_hint);
        tvAnswerTitle = view.findViewById(R.id.tv_answer_title);
        tvAnswerText = view.findViewById(R.id.tv_answer_text);
        tvCorrectionText = view.findViewById(R.id.tv_correction_text);
        tvCorrectionNote = view.findViewById(R.id.tv_correction_note);
        tvAiReply = view.findViewById(R.id.tv_ai_reply);
        tvHint = view.findViewById(R.id.tv_hint);
        btnSuggest = view.findViewById(R.id.btn_suggest);
        llAnswer = view.findViewById(R.id.ll_answer);
        llCorrection = view.findViewById(R.id.ll_correction);
        llHints = view.findViewById(R.id.ll_hints);
        llHintItems = view.findViewById(R.id.ll_hint_items);
        tvHintsTitle = view.findViewById(R.id.tv_hints_title);
        flActions = view.findViewById(R.id.fl_actions);
        btnConfirm = view.findViewById(R.id.btn_confirm);
        btnRetry = view.findViewById(R.id.btn_retry);
        btnReplay = view.findViewById(R.id.btn_replay);
        btnMic = view.findViewById(R.id.btn_mic);
        ivMic = view.findViewById(R.id.iv_mic);
        wvAudio = view.findViewById(R.id.wv_audio);
        scrollView = view.findViewById(R.id.practice_scroll);
        pulseRings = view.findViewById(R.id.pulse_rings);

        SharedPreferences settings = SettingsPrefs.get(requireContext());
        showSubtitle = settings.getBoolean(SettingsPrefs.KEY_VOICE_SUBTITLE, true);
        showTranslation = settings.getBoolean(SettingsPrefs.KEY_VOICE_TRANSLATION, false);
        // Tắt phụ đề thì chạm vào bong bóng để nghe lại (câu mở đầu chưa có nút phát lại riêng)
        tvAiMessage.setOnClickListener(v -> replayWhenHidden(lastAiLine));
        tvAiReply.setOnClickListener(v -> replayWhenHidden(viewModel.current().reply));

        ((TextView) view.findViewById(R.id.tv_topic_title)).setText(topicName);
        tvAiMessage.setText(R.string.practice_starting);
        tvTimer.setText(timerLabel(0));

        // Vòng tròn toả ra quanh robot mỗi khi AI bắt đầu đọc.
        tts.setListener(new AndroidTtsPlayer.Listener() {
            @Override
            public void onStart() {
                if (pulseRings != null) {
                    pulseRings.start();
                }
            }

            @Override
            public void onDone() {
                if (pulseRings != null) {
                    pulseRings.stop();
                }
            }
        });

        ImageButton close = view.findViewById(R.id.btn_close);
        close.setOnClickListener(v -> showFinishDialog());
        btnMic.setOnClickListener(v -> onMicClicked());
        if (com.example.pairup.BuildConfig.DEBUG) {
            // Bản debug: giữ micro để mô phỏng một câu đã nhận dạng, test luồng xác nhận/sửa lỗi
            // trên máy không nói được. Bản release không có lối tắt này.
            btnMic.setOnLongClickListener(v -> {
                if (viewModel.current().status == AiPracticeViewModel.Model.ACTIVE
                        && (state == State.IDLE || state == State.FEEDBACK)) {
                    simulateTranscript("Yes, I have reservation for two people and I would like a table near the window, because my friend do not like loud music.");
                    return true;
                }
                return false;
            });
        }
        btnConfirm.setOnClickListener(v -> confirmAnswer());
        btnRetry.setOnClickListener(v -> startListening());
        btnReplay.setOnClickListener(v -> {
            flushNext = true;
            tts.speak(lastAiLine);
        });
        btnSuggest.setOnClickListener(v -> viewModel.requestHint());

        getParentFragmentManager().setFragmentResultListener(
                FinishPracticeDialogFragment.REQUEST_KEY, getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle.getBoolean(FinishPracticeDialogFragment.RESULT_EXIT, false)) {
                        finishPractice();
                    }
                });

        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                showFinishDialog();
            }
        });

        viewModel.getModel().observe(getViewLifecycleOwner(), model -> onModel());
        viewModel.getSpeak().observe(getViewLifecycleOwner(), event -> {
            String sentence = event == null ? null : event.getContentIfNotHandled();
            if (sentence != null && isViewAlive()) {
                if (flushNext) {
                    flushNext = false;
                    tts.speak(sentence);
                } else {
                    tts.enqueue(sentence);
                }
            }
        });
        viewModel.getMessage().observe(getViewLifecycleOwner(), event -> {
            String text = event == null ? null : event.getContentIfNotHandled();
            if (text != null && isAdded()) {
                Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show();
            }
        });
        viewModel.getOpenResult().observe(getViewLifecycleOwner(), event -> {
            String sessionId = event == null ? null : event.getContentIfNotHandled();
            if (sessionId != null && isAdded()) {
                tts.stop();
                Bundle bundle = new Bundle();
                bundle.putString(PracticeResultFragment.ARG_SESSION_ID, sessionId);
                bundle.putString(PracticeResultFragment.ARG_TOPIC_ID, getArguments() == null ? null : getArguments().getString(ARG_TOPIC_ID));
                bundle.putString(PracticeResultFragment.ARG_TOPIC_NAME, topicName);
                NavHostFragment.findNavController(this).navigate(R.id.action_practice_to_result, bundle);
            }
        });
        viewModel.getExit().observe(getViewLifecycleOwner(), event -> {
            Boolean leave = event == null ? null : event.getContentIfNotHandled();
            if (leave != null && isAdded()) {
                tts.stop();
                NavHostFragment.findNavController(this).popBackStack();
            }
        });

        updateUi();
        handler.post(timerTick);
        handler.postDelayed(this::warnIfTtsUnavailable, 2000L);
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacks(timerTick);
        if (pulseRings != null) {
            pulseRings.stop();
        }
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (speech != null) {
            speech.destroy();
        }
        if (tts != null) {
            tts.shutdown();
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------------ trạng thái từ ViewModel

    /** Server đổi trạng thái: bắt đầu xong, gia sư đáp thêm câu, hết lời đáp, có thẻ sửa lỗi, có gợi ý, chạm giới hạn... */
    private void onModel() {
        if (!isViewAlive()) {
            return;
        }
        AiPracticeViewModel.Model m = viewModel.current();

        if (m.status == AiPracticeViewModel.Model.START_FAILED) {
            showStartFailedDialog(m.startError);
        }
        if (m.status == AiPracticeViewModel.Model.ACTIVE && !openingShown) {
            openingShown = true;
            lastAiLine = m.aiLine;
            bindAiLine(tvAiMessage, lastAiLine, true);
        }
        if (m.historyVersion != shownHistoryVersion) {
            boolean firstDraw = shownHistoryVersion == 0;
            shownHistoryVersion = m.historyVersion;
            renderHistory(m.history);
            if (firstDraw) {
                scrollToBottom();     // vừa vào buổi tiếp tục: đứng ở cuối cuộc trò chuyện
            }
        }
        if (state == State.THINKING && !m.waiting) {
            // hết chờ: gia sư đáp xong (hoặc lỗi, bị ngắt giữa chừng); có chữ rồi thì coi như đã đáp
            if (!m.reply.isEmpty()) {
                lastAiLine = m.reply;
                state = State.FEEDBACK;
            } else {
                state = State.IDLE;
            }
        }
        if (m.limitReason != null && !limitDialogShown) {
            limitDialogShown = true;
            showLimitDialog();
        }
        updateUi();
        if (state == State.THINKING || state == State.FEEDBACK) {
            scrollToBottom();
        }
    }

    /** Vẽ phần hội thoại đã qua phía trên câu gia sư đang chờ trả lời. */
    private void renderHistory(@NonNull List<ConversationHistory.Entry> entries) {
        llHistory.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (ConversationHistory.Entry entry : entries) {
            View row = inflater.inflate(R.layout.item_ai_turn, llHistory, false);
            row.findViewById(R.id.ll_turn_user).setVisibility(entry.learnerText.isEmpty() ? View.GONE : View.VISIBLE);
            ((TextView) row.findViewById(R.id.tv_turn_user)).setText(entry.learnerText);

            TutorCorrection c = entry.correction;
            row.findViewById(R.id.ll_turn_correction).setVisibility(c == null ? View.GONE : View.VISIBLE);
            if (c != null) {
                ((TextView) row.findViewById(R.id.tv_turn_corrected)).setText(getString(R.string.practice_correction_should_say, c.getCorrected()));
                TextView note = row.findViewById(R.id.tv_turn_note);
                note.setText(c.getExplanation());
                note.setVisibility(c.getExplanation().isEmpty() ? View.GONE : View.VISIBLE);
            }

            TextView ai = row.findViewById(R.id.tv_turn_ai);
            ai.setVisibility(entry.aiText.isEmpty() ? View.GONE : View.VISIBLE);
            bindAiLine(ai, entry.aiText, true);
            ai.setOnClickListener(v -> replayWhenHidden(entry.aiText));
            llHistory.addView(row);
        }
    }

    @Override
    public void onPause() {
        viewModel.rememberClock();
        super.onPause();
    }

    // ------------------------------------------------------------------ nghe và gửi

    private void onMicClicked() {
        AiPracticeViewModel.Model m = viewModel.current();
        if (m.status != AiPracticeViewModel.Model.ACTIVE) {
            return;
        }
        if (state == State.LISTENING) {
            speech.stop();
            tvHint.setText(R.string.practice_confirm_hint);
            return;
        }
        if (state == State.CONFIRMING) {
            return;
        }
        if (state == State.THINKING) {
            // ngắt gia sư đang đáp: dừng đọc và hủy lượt đang chờ; khi server báo INTERRUPTED màn sẽ tự thoát trạng thái chờ
            tts.stop();
            viewModel.interrupt();
            return;
        }
        startListening();
    }

    private void startListening() {
        if (!isViewAlive() || viewModel.current().status != AiPracticeViewModel.Model.ACTIVE || viewModel.current().waiting) {
            return;
        }
        if (!speech.isAvailable()) {
            toast(R.string.practice_stt_unavailable);
            return;
        }
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO);
            return;
        }

        cancelRequested = false;
        tts.stop();
        state = State.LISTENING;
        viewModel.archiveExchange();
        lastConfidence = null;
        speechTimer.reset();
        spokenSeconds = 0d;
        bindAiLine(tvAiMessage, lastAiLine, true);
        tvAnswerTitle.setText(R.string.practice_listening_title);
        tvAnswerText.setText("");
        wvAudio.reset();
        // Giữ nguyên gợi ý "Tôi nên nói gì?" trong lúc ghi âm để người học vẫn đọc được.
        updateUi();
        scrollToBottom();
        speech.start();
    }

    private void confirmAnswer() {
        if (state != State.CONFIRMING) {
            return;
        }
        String transcript = tvAnswerText.getText().toString().trim();
        if (transcript.isEmpty()) {
            toast(R.string.practice_stt_empty);
            return;
        }
        flushNext = true;
        viewModel.say(transcript, lastConfidence, spokenSeconds);
        if (viewModel.current().waiting) {
            state = State.THINKING;
            updateUi();
            scrollToBottom();
        }
        // chưa gửi được (mất kết nối): VM đã báo; ở lại bước xác nhận để bấm lại
    }

    // ------------------------------------------------------------------ vẽ

    private void updateUi() {
        if (!isViewAlive()) {
            return;
        }
        AiPracticeViewModel.Model m = viewModel.current();
        boolean ready = m.status == AiPracticeViewModel.Model.ACTIVE || m.status == AiPracticeViewModel.Model.ENDING;
        boolean listening = state == State.LISTENING;
        boolean confirming = state == State.CONFIRMING;
        boolean thinking = state == State.THINKING;
        boolean feedback = state == State.FEEDBACK;
        boolean showTurn = thinking || feedback;

        flActions.setVisibility(confirming ? View.GONE : View.VISIBLE);
        btnConfirm.setVisibility(confirming ? View.VISIBLE : View.GONE);
        btnRetry.setVisibility(confirming ? View.VISIBLE : View.GONE);
        btnReplay.setVisibility(feedback ? View.VISIBLE : View.GONE);
        wvAudio.setVisibility(listening ? View.VISIBLE : View.GONE);
        tvIdleHint.setVisibility(state == State.IDLE && ready ? View.VISIBLE : View.GONE);
        llAnswer.setVisibility(listening || confirming || showTurn ? View.VISIBLE : View.GONE);
        if (showTurn) {
            tvAnswerTitle.setText(R.string.practice_said_title);
            tvAnswerText.setText(m.lastUserText);
        }

        // lời đáp: "đang nghĩ" khi chưa có câu nào, rồi hiện các câu đã đến
        tvAiReply.setVisibility(showTurn ? View.VISIBLE : View.GONE);
        if (showTurn) {
            if (m.reply.isEmpty()) {
                tvAiReply.setTag(null);
                tvAiReply.setText(R.string.practice_thinking);
            } else {
                // chỉ dịch khi gia sư đã nói xong, tránh dịch lại sau mỗi câu đang đến
                bindAiLine(tvAiReply, m.reply, feedback);
            }
        }

        // Thẻ sửa lỗi chỉ hiện khi gia sư đáp xong VÀ có lỗi cần sửa; chế độ không sửa ngay thì ẩn hẳn.
        // Server chỉ gửi thẻ khi câu có lỗi, nên không có thẻ có thể là câu đúng, chưa kiểm xong hoặc kiểm thất bại: không được khen "chưa có lỗi".
        TutorCorrection correction = m.correction;
        boolean showCorrection = feedback && m.correctionEnabled && correction != null;
        llCorrection.setVisibility(showCorrection ? View.VISIBLE : View.GONE);
        if (showCorrection) {
            tvCorrectionText.setText(getString(R.string.practice_correction_should_say, correction.getCorrected()));
            tvCorrectionNote.setText(correction.getExplanation());
            tvCorrectionNote.setVisibility(correction.getExplanation().isEmpty() ? View.GONE : View.VISIBLE);
        }

        bindHints(m, state == State.IDLE || feedback);

        btnMic.setEnabled(ready);
        btnMic.setAlpha(ready ? 1f : 0.45f);
        btnMic.setBackgroundResource(listening
                ? R.drawable.bg_practice_stop
                : R.drawable.bg_practice_mic);
        ivMic.setImageResource(listening
                ? R.drawable.ic_practice_stop
                : R.drawable.ic_practice_mic);
        ivMic.setContentDescription(getString(listening
                ? R.string.practice_stop_desc
                : R.string.practice_mic_desc));

        if (m.status == AiPracticeViewModel.Model.STARTING) {
            tvHint.setText(R.string.practice_starting);
        } else if (m.status == AiPracticeViewModel.Model.ENDING) {
            tvHint.setText(R.string.practice_ending);
        } else if (listening) {
            tvHint.setText(R.string.practice_mic_stop);
        } else if (confirming) {
            tvHint.setText(R.string.practice_confirm_hint);
        } else if (thinking) {
            tvHint.setText(R.string.practice_thinking_hint);
        } else if (feedback) {
            tvHint.setText(R.string.practice_feedback_hint);
        } else {
            tvHint.setText(R.string.practice_mic_start);
        }
    }

    /**
     * Vẽ một câu của gia sư theo hai công tắc: tắt phụ đề thì thay chữ tiếng Anh bằng nhắc "chạm để nghe lại"; bật bản dịch thì thêm tiếng Việt bên dưới
     * (dịch ngay trên máy bằng ML Kit, lần đầu phải tải bộ dịch). {@code complete} false nghĩa là câu còn đang đến nên chưa dịch.
     */
    private void bindAiLine(@NonNull TextView target, @NonNull String english, boolean complete) {
        if (english.isEmpty()) {
            target.setTag(null);
            target.setText("");
            return;
        }
        String main = showSubtitle ? english : getString(R.string.practice_subtitle_off);
        target.setTag(english);          // bản dịch về muộn thì chỉ vẽ nếu bong bóng vẫn đang là câu này
        if (!showTranslation || !complete) {
            target.setText(main);
            return;
        }
        target.setText(withNote(target, main, getString(R.string.practice_translating)));
        ChatTranslation.get().translateEnglish(english, translated -> {
            if (isAdded() && english.equals(target.getTag())) {
                target.setText(withNote(target, main, translated == null ? getString(R.string.practice_translation_failed) : translated));
            }
        });
    }

    /** Dòng chính, xuống dòng rồi dòng phụ nhỏ và nhạt hơn. */
    @NonNull
    private static CharSequence withNote(@NonNull TextView target, @NonNull String main, @NonNull String note) {
        SpannableStringBuilder text = new SpannableStringBuilder(main).append('\n');
        int from = text.length();
        text.append(note);
        text.setSpan(new RelativeSizeSpan(0.88f), from, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        // cùng màu chữ của bong bóng, nhạt hơn một chút (bong bóng nền hồng nên màu nhạt của nền tối sẽ không đọc được)
        text.setSpan(new ForegroundColorSpan(ColorUtils.setAlphaComponent(target.getCurrentTextColor(), 0xB8)),
                from, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    private void replayWhenHidden(@Nullable String english) {
        if (!showSubtitle && english != null && !english.isEmpty() && state != State.LISTENING && tts != null) {
            flushNext = true;
            tts.speak(english);
        }
    }

    /**
     * Nút "Tôi nên nói gì?" và danh sách gợi ý (chạm một câu để nghe). Nút chỉ hiện khi đang rảnh
     * (chờ nói hoặc vừa nghe phản hồi), còn danh sách gợi ý vẫn giữ trong lúc ghi âm / xác nhận để
     * người học đọc theo; gợi ý tự mất khi gửi câu trả lời (ViewModel xoá ở lượt mới).
     */
    private void bindHints(@NonNull AiPracticeViewModel.Model m, boolean canAsk) {
        btnSuggest.setVisibility(canAsk && m.status == AiPracticeViewModel.Model.ACTIVE ? View.VISIBLE : View.GONE);
        btnSuggest.setEnabled(!m.hintLoading);
        btnSuggest.setText(m.hintLoading ? R.string.practice_hint_loading : R.string.practice_hint_button);

        boolean show = m.status == AiPracticeViewModel.Model.ACTIVE && !m.hints.isEmpty();
        llHints.setVisibility(show ? View.VISIBLE : View.GONE);
        llHintItems.removeAllViews();
        if (!show) {
            return;
        }
        tvHintsTitle.setText(R.string.practice_hint_title);
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (AiHintSuggestion hint : m.hints) {
            if (hint == null || hint.text == null || hint.text.trim().isEmpty()) {
                continue;
            }
            View row = inflater.inflate(R.layout.item_practice_hint, llHintItems, false);
            ((TextView) row.findViewById(R.id.tv_hint_text)).setText(hint.text);
            TextView note = row.findViewById(R.id.tv_hint_note);
            if (hint.noteVi == null || hint.noteVi.trim().isEmpty()) {
                note.setVisibility(View.GONE);
            } else {
                note.setText(hint.noteVi);
                note.setVisibility(View.VISIBLE);
            }
            row.setOnClickListener(v -> {
                flushNext = true;
                tts.speak(hint.text);
            });
            llHintItems.addView(row);
        }
    }

    // ------------------------------------------------------------------ hộp thoại và thoát

    private void showFinishDialog() {
        if (!isAdded()) {
            return;
        }
        if (viewModel.current().status == AiPracticeViewModel.Model.ENDING) {
            return;
        }
        if (getParentFragmentManager().findFragmentByTag(FinishPracticeDialogFragment.TAG) != null) {
            return;
        }
        new FinishPracticeDialogFragment().show(getParentFragmentManager(), FinishPracticeDialogFragment.TAG);
    }

    private void finishPractice() {
        if (!isAdded()) {
            return;
        }
        if (speech != null) {
            cancelRequested = true;
            speech.cancel();
        }
        if (tts != null) {
            tts.stop();
        }
        viewModel.end();
    }

    private void showStartFailedDialog(@Nullable String message) {
        if (startDialogShown || !isAdded()) {
            return;
        }
        startDialogShown = true;
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.practice_start_failed)
                .setMessage(message == null ? getString(R.string.practice_start_failed_hint) : message)
                .setCancelable(false)
                .setPositiveButton(R.string.practice_retry_start, (d, w) -> {
                    startDialogShown = false;
                    viewModel.retryStart();
                })
                .setNegativeButton(R.string.practice_close, (d, w) -> NavHostFragment.findNavController(this).popBackStack())
                .show();
    }

    private void showLimitDialog() {
        if (!isAdded()) {
            return;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.practice_limit_title)
                .setMessage(R.string.practice_limit_message)
                .setCancelable(false)
                .setPositiveButton(R.string.practice_limit_finish, (d, w) -> finishPractice())
                .show();
    }

    private void warnIfTtsUnavailable() {
        if (isViewAlive() && tts != null && !tts.isAvailable() && !ttsWarned) {
            ttsWarned = true;
            toast(R.string.practice_tts_unavailable);
        }
    }

    /** Bản debug: giả lập kết quả nhận dạng giọng nói để test luồng xác nhận. */
    private void simulateTranscript(@NonNull String text) {
        tts.stop();
        state = State.CONFIRMING;
        viewModel.archiveExchange();
        bindAiLine(tvAiMessage, lastAiLine, true);
        tvAnswerTitle.setText(R.string.practice_said_title);
        tvAnswerText.setText(text);
        lastConfidence = null;
        spokenSeconds = 4d;
        state = State.CONFIRMING;
        updateUi();
        scrollToBottom();
    }

    private void scrollToBottom() {
        if (scrollView == null) {
            return;
        }
        scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
    }

    private boolean isViewAlive() {
        return isAdded() && getView() != null && tvHint != null;
    }

    private void toast(int messageRes) {
        if (isAdded()) {
            Toast.makeText(requireContext(), messageRes, Toast.LENGTH_SHORT).show();
        }
    }

    @NonNull
    static String timerLabel(long totalSeconds) {
        long safe = Math.max(0L, totalSeconds);
        return String.format(Locale.US, "%02d : %02d", safe / 60, safe % 60);
    }

    private static float voiceRate(@NonNull Context context) {
        SharedPreferences prefs = context.getSharedPreferences(SettingsPrefs.NAME, Context.MODE_PRIVATE);
        int pace = prefs.getInt(SettingsPrefs.KEY_VOICE_PACE, 1);
        if (pace == 0) {
            return 0.75f;
        }
        if (pace == 2) {
            return 1.25f;
        }
        return 1f;
    }

    /** Cầu nối từ SpeechRecognizer về giao diện. */
    private final class SpeechCallback implements AndroidSpeechInput.Callback {
        @Override
        public void onBeginning() {
        }

        @Override
        public void onRmsChanged(float rms) {
            if (isViewAlive() && state == State.LISTENING) {
                wvAudio.setLevel(rms);
            }
        }

        @Override
        public void onPartial(@NonNull String text) {
            if (isViewAlive() && state == State.LISTENING) {
                speechTimer.onPartial(text, SystemClock.elapsedRealtime());
                tvAnswerText.setText(text);
                scrollToBottom();
            }
        }

        @Override
        public void onFinal(@NonNull String text, @Nullable Float confidence) {
            if (!isViewAlive() || state != State.LISTENING) {
                return;
            }
            String said = text.trim();
            if (said.isEmpty()) {
                toast(R.string.practice_stt_empty);
                state = State.IDLE;
                updateUi();
                return;
            }
            spokenSeconds = speechTimer.seconds(SystemClock.elapsedRealtime());
            lastConfidence = confidence;
            tvAnswerTitle.setText(R.string.practice_said_title);
            tvAnswerText.setText(said);
            state = State.CONFIRMING;
            updateUi();
            scrollToBottom();
        }

        @Override
        public void onError(int error) {
            if (!isViewAlive()) {
                return;
            }
            if (cancelRequested) {
                cancelRequested = false;
                return;
            }
            if (state == State.CONFIRMING || state == State.FEEDBACK || state == State.THINKING) {
                return;
            }
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                toast(R.string.practice_stt_denied);
            } else if (error != SpeechRecognizer.ERROR_CLIENT) {
                toast(R.string.practice_stt_error);
            }
            state = State.IDLE;
            updateUi();
        }
    }
}
