package com.example.pairup.ai;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.SpeechRecognizer;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatButton;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.core.SettingsPrefs;

/**
 * Màn luyện nói với gia sư AI - Figma 417:3049, 417:3097, 417:3241, 417:3344, 417:3415.
 *
 * <p>Một màn đổi trạng thái theo lượt: AI đọc câu hỏi bằng TTS → người học bấm micro và nói
 * (STT hiện chữ trực tiếp + sóng âm) → xác nhận → AI trả lời và hiện phần sửa lỗi dạng chữ.
 * Chỉ câu trả lời của AI được đọc, phần sửa lỗi không đọc.</p>
 *
 * <p>"Bộ não" AI nằm sau {@link TutorEngine}; hiện dùng {@link FakeTutorEngine} offline.</p>
 */
public class PracticeFragment extends Fragment {

    public static final String ARG_TOPIC_ID = "topicId";
    /** "topic" (mặc định) hoặc "level_test" - dùng chung màn hội thoại cho cả hai luồng. */
    public static final String ARG_MODE = "mode";
    public static final String MODE_TOPIC = "topic";
    public static final String MODE_LEVEL_TEST = "level_test";
    /** true: mở lại buổi luyện bị bỏ dở thay vì bắt đầu từ câu đầu. */
    public static final String ARG_RESUME = "resume";

    private enum State {
        IDLE,
        LISTENING,
        CONFIRMING,
        FEEDBACK
    }

    private PracticeTopic topic;
    private PracticeSession session;
    private final TutorEngine tutorEngine = new FakeTutorEngine();
    private boolean levelTest;
    private String levelQuestion = "";

    private AndroidTtsPlayer tts;
    private AndroidSpeechInput speech;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private State state = State.IDLE;
    private boolean ttsWarned;
    private boolean cancelRequested;

    private TextView tvTimer;
    private TextView tvTopicTitle;
    private TextView tvAiMessage;
    private TextView tvIdleHint;
    private TextView tvAnswerTitle;
    private TextView tvAnswerText;
    private TextView tvCorrectionText;
    private TextView tvCorrectionNote;
    private TextView tvAiReply;
    private TextView tvHint;
    private View llAnswer;
    private View llCorrection;
    private View flActions;
    private View btnConfirm;
    private View btnRetry;
    private View btnReplay;
    private View btnFinish;
    private FrameLayout btnMic;
    private ImageView ivMic;
    private WaveformView wvAudio;
    private ScrollView scrollView;
    private PulseRingsView pulseRings;
    private ProgressBar pbLevel;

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
            if (tvTimer != null && session != null) {
                tvTimer.setText(session.getElapsedLabel());
            }
            handler.postDelayed(this, 500L);
        }
    };

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle args = getArguments();
        levelTest = args != null && MODE_LEVEL_TEST.equals(args.getString(ARG_MODE));
        boolean resume = !levelTest && args != null && args.getBoolean(ARG_RESUME, false);
        PracticeDraft draft = resume ? PracticeDraftStore.get() : null;
        String topicId = args == null ? null : args.getString(ARG_TOPIC_ID);
        if (draft != null) {
            topicId = draft.getTopicId();
        }
        topic = levelTest
                ? LevelTestQuestions.topic()
                : PracticeTopics.getOrDefault(topicId);
        levelQuestion = topic.getOpeningQuestion();
        if (draft != null) {
            // Mở lại đúng chỗ đã dừng: giữ số câu, số từ, lỗi và thời gian đã luyện.
            session = new PracticeSession(topic, draft.getUserTurns(), draft.getSpokenWords(),
                    draft.getCorrections(), draft.getElapsedSeconds(), draft.getLastAiLine());
        } else {
            session = new PracticeSession(topic);
            if (!levelTest) {
                // Bắt đầu buổi mới cùng chủ đề thì bỏ buổi bị dở của chủ đề đó.
                PracticeDraftStore.clearForTopic(topic.getId());
            }
        }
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
        tvAiMessage = view.findViewById(R.id.tv_ai_message);
        tvIdleHint = view.findViewById(R.id.tv_idle_hint);
        tvAnswerTitle = view.findViewById(R.id.tv_answer_title);
        tvAnswerText = view.findViewById(R.id.tv_answer_text);
        tvCorrectionText = view.findViewById(R.id.tv_correction_text);
        tvCorrectionNote = view.findViewById(R.id.tv_correction_note);
        tvAiReply = view.findViewById(R.id.tv_ai_reply);
        tvHint = view.findViewById(R.id.tv_hint);
        llAnswer = view.findViewById(R.id.ll_answer);
        llCorrection = view.findViewById(R.id.ll_correction);
        flActions = view.findViewById(R.id.fl_actions);
        btnConfirm = view.findViewById(R.id.btn_confirm);
        btnRetry = view.findViewById(R.id.btn_retry);
        btnReplay = view.findViewById(R.id.btn_replay);
        btnFinish = view.findViewById(R.id.btn_finish);
        btnMic = view.findViewById(R.id.btn_mic);
        ivMic = view.findViewById(R.id.iv_mic);
        wvAudio = view.findViewById(R.id.wv_audio);
        scrollView = view.findViewById(R.id.practice_scroll);
        pulseRings = view.findViewById(R.id.pulse_rings);
        pbLevel = view.findViewById(R.id.pb_level);

        TextView title = view.findViewById(R.id.tv_topic_title);
        tvTopicTitle = title;
        tvAiMessage.setText(currentAiLine());
        if (levelTest) {
            // Bài xếp trình độ: "Câu 1/3" + thanh tiến độ thay cho tên chủ đề và đồng hồ.
            tvTimer.setVisibility(View.GONE);
            pbLevel.setVisibility(View.VISIBLE);
            title.setText(getString(R.string.level_test_question_counter, 1, LevelTestQuestions.COUNT));
        } else {
            title.setText(topic.getName());
        }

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
        btnFinish.setOnClickListener(v -> showFinishDialog());
        btnMic.setOnClickListener(v -> onMicClicked());
        if (com.example.pairup.BuildConfig.DEBUG) {
            // Bản debug: giữ micro để mô phỏng một câu đã nhận dạng, test luồng xác nhận/sửa lỗi
            // trên máy không nói được. Bản release không có lối tắt này.
            btnMic.setOnLongClickListener(v -> {
                if (state == State.IDLE || state == State.FEEDBACK) {
                    simulateTranscript(levelTest
                            ? "I am a student and I live in Ho Chi Minh City"
                            : "Yes, I have reservation for two");
                    return true;
                }
                return false;
            });
        }
        btnConfirm.setOnClickListener(v -> confirmAnswer());
        btnRetry.setOnClickListener(v -> startListening());
        btnReplay.setOnClickListener(v -> tts.speak(currentAiLine()));

        getParentFragmentManager().setFragmentResultListener(
                FinishPracticeDialogFragment.REQUEST_KEY, getViewLifecycleOwner(),
                (key, bundle) -> {
                    if (bundle.getBoolean(FinishPracticeDialogFragment.RESULT_EXIT, false)) {
                        finishPractice();
                    }
                });

        updateUi();
        handler.post(timerTick);
        tts.speak(currentAiLine());
        handler.postDelayed(this::warnIfTtsUnavailable, 2000L);
    }

    @Override
    public void onDestroyView() {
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

    private void onMicClicked() {
        if (state == State.LISTENING) {
            speech.stop();
            tvHint.setText(R.string.practice_confirm_hint);
            return;
        }
        if (state == State.CONFIRMING) {
            return;
        }
        startListening();
    }

    private void startListening() {
        if (!isViewAlive()) {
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
        tvAiMessage.setText(currentAiLine());
        tvAnswerTitle.setText(R.string.practice_listening_title);
        tvAnswerText.setText("");
        wvAudio.reset();
        updateUi();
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

        TutorReply reply = tutorEngine.reply(topic, session.getHistory(), transcript);
        session.addExchange(transcript, reply);

        if (levelTest) {
            confirmLevelAnswer();
            return;
        }

        // Lưu lại buổi đang luyện để Trang chủ mở tiếp đúng chỗ nếu người học thoát giữa buổi.
        PracticeDraftStore.save(PracticeDraft.from(session));

        TutorCorrection correction = reply.getCorrection();
        if (correction == null) {
            tvCorrectionText.setText(R.string.practice_correction_none);
            tvCorrectionNote.setVisibility(View.GONE);
        } else {
            tvCorrectionText.setText(getString(R.string.practice_correction_should_say,
                    correction.getCorrected()));
            tvCorrectionNote.setText(correction.getExplanation());
            tvCorrectionNote.setVisibility(View.VISIBLE);
        }
        tvAiReply.setText(reply.getReply());

        state = State.FEEDBACK;
        updateUi();
        scrollToBottom();

        // Chỉ đọc câu phản hồi của AI; phần sửa lỗi hiển thị dạng chữ.
        tts.speak(reply.getReply());
    }

    /**
     * Bài xếp trình độ không sửa lỗi từng câu: trả lời xong thì AI đọc câu hỏi kế tiếp,
     * hết bộ câu hỏi thì sang màn "Đang phân tích...".
     */
    private void confirmLevelAnswer() {
        int answered = session.getUserTurnCount();
        if (answered >= LevelTestQuestions.COUNT) {
            LevelTestStore.save(LevelTestResult.fake());
            tts.stop();
            NavHostFragment.findNavController(this)
                    .navigate(R.id.action_practice_to_level_analyzing);
            return;
        }

        levelQuestion = LevelTestQuestions.questionAt(answered);
        tvAiMessage.setText(levelQuestion);
        state = State.FEEDBACK;
        updateUi();
        scrollToBottom();
        tts.speak(levelQuestion);
    }

    @NonNull
    private String currentAiLine() {
        return levelTest ? levelQuestion : session.getCurrentAiLine();
    }

    private void updateUi() {
        boolean listening = state == State.LISTENING;
        boolean confirming = state == State.CONFIRMING;
        boolean feedback = state == State.FEEDBACK;

        flActions.setVisibility(confirming ? View.GONE : View.VISIBLE);
        btnConfirm.setVisibility(confirming ? View.VISIBLE : View.GONE);
        btnRetry.setVisibility(confirming ? View.VISIBLE : View.GONE);
        btnReplay.setVisibility(feedback ? View.VISIBLE : View.GONE);
        wvAudio.setVisibility(listening ? View.VISIBLE : View.GONE);
        tvIdleHint.setVisibility(state == State.IDLE ? View.VISIBLE : View.GONE);
        llAnswer.setVisibility(listening || confirming ? View.VISIBLE : View.GONE);
        // Bài xếp trình độ không hiện sửa lỗi và câu trả lời của AI; chỉ đọc câu hỏi kế tiếp.
        llCorrection.setVisibility(!levelTest && feedback ? View.VISIBLE : View.GONE);
        tvAiReply.setVisibility(!levelTest && feedback ? View.VISIBLE : View.GONE);
        btnFinish.setVisibility(levelTest || session.getUserTurnCount() > 0
                ? View.VISIBLE
                : View.GONE);

        if (levelTest) {
            int current = Math.min(session.getUserTurnCount() + 1, LevelTestQuestions.COUNT);
            if (tvTopicTitle != null) {
                tvTopicTitle.setText(getString(
                        R.string.level_test_question_counter, current, LevelTestQuestions.COUNT));
            }
            if (pbLevel != null) {
                pbLevel.setProgress(Math.round(current * 100f / LevelTestQuestions.COUNT));
            }
        }

        btnMic.setBackgroundResource(listening
                ? R.drawable.bg_practice_stop
                : R.drawable.bg_practice_mic);
        ivMic.setImageResource(listening
                ? R.drawable.ic_practice_stop
                : R.drawable.ic_practice_mic);
        ivMic.setContentDescription(getString(listening
                ? R.string.practice_stop_desc
                : R.string.practice_mic_desc));

        if (listening) {
            tvHint.setText(R.string.practice_mic_stop);
        } else if (confirming) {
            tvHint.setText(R.string.practice_confirm_hint);
        } else if (feedback) {
            tvHint.setText(R.string.practice_feedback_hint);
        } else {
            tvHint.setText(R.string.practice_mic_start);
        }
    }

    private void showFinishDialog() {
        if (!isAdded()) {
            return;
        }
        if (getParentFragmentManager().findFragmentByTag(FinishPracticeDialogFragment.TAG) != null) {
            return;
        }
        FinishPracticeDialogFragment dialog = new FinishPracticeDialogFragment();
        if (levelTest) {
            Bundle args = new Bundle();
            args.putString(FinishPracticeDialogFragment.ARG_TITLE,
                    getString(R.string.level_test_finish_title));
            args.putString(FinishPracticeDialogFragment.ARG_MESSAGE,
                    getString(R.string.level_test_finish_message));
            dialog.setArguments(args);
        }
        dialog.show(getParentFragmentManager(), FinishPracticeDialogFragment.TAG);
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

        NavController navController = NavHostFragment.findNavController(this);
        // Thoát bài xếp trình độ thì không lưu kết quả, chỉ quay về Trang chủ.
        if (levelTest || session.getUserTurnCount() == 0) {
            navController.popBackStack();
            return;
        }

        PracticeResult result = PracticeResult.from(session);
        PracticeStore.save(result);
        // Buổi đã hoàn thành thì không còn gì để "Tiếp tục buổi trước".
        PracticeDraftStore.clearForTopic(topic.getId());
        Bundle bundle = new Bundle();
        bundle.putString(PracticeResultFragment.ARG_TOPIC_ID, topic.getId());
        navController.navigate(R.id.action_practice_to_result, bundle);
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
        tvAiMessage.setText(currentAiLine());
        tvAnswerTitle.setText(R.string.practice_said_title);
        tvAnswerText.setText(text);
        state = State.CONFIRMING;
        updateUi();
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
                tvAnswerText.setText(text);
            }
        }

        @Override
        public void onFinal(@NonNull String text) {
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
            tvAnswerTitle.setText(R.string.practice_said_title);
            tvAnswerText.setText(said);
            state = State.CONFIRMING;
            updateUi();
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
            if (state == State.CONFIRMING || state == State.FEEDBACK) {
                return;
            }
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                toast(R.string.practice_stt_denied);
            } else if (error == SpeechRecognizer.ERROR_NO_MATCH
                    || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                toast(R.string.practice_stt_error);
            } else if (error != SpeechRecognizer.ERROR_CLIENT) {
                toast(R.string.practice_stt_error);
            }
            state = State.IDLE;
            updateUi();
        }
    }
}
