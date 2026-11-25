package com.example.pairup.ai;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.core.SettingsPrefs;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.ProfileRepository;
import com.example.pairup.data.SettingsSync;
import com.example.pairup.network.ApiModels.Settings;
import com.example.pairup.network.ApiModels.UpdateSettingsRequest;
import com.example.pairup.profile.settings.SyncedSwitch;
import com.google.android.material.materialswitch.MaterialSwitch;

/**
 * Màn Giọng gia sư AI - Figma 255:1830.
 *
 * <p>Chọn tốc độ nói (Chậm / Bình thường / Nhanh), nghe thử và bật/tắt phụ đề, bản dịch.
 * Cài đặt lưu trên server ({@link SettingsSync}); {@link SettingsPrefs} là bản sao trên máy.</p>
 */
public class AiVoiceFragment extends Fragment {

    private static final String KEY_PACE = SettingsPrefs.KEY_VOICE_PACE;
    private static final String KEY_SUBTITLE = SettingsPrefs.KEY_VOICE_SUBTITLE;
    private static final String KEY_TRANSLATION = SettingsPrefs.KEY_VOICE_TRANSLATION;

    private static final int[] PACE_CARD_IDS = {
            R.id.card_slow, R.id.card_normal, R.id.card_fast
    };
    private static final int DEFAULT_PACE = 1;

    private SharedPreferences prefs;
    private SettingsSync sync;
    private int pace = DEFAULT_PACE;
    private AndroidTtsPlayer previewPlayer;

    public AiVoiceFragment() {
        super(R.layout.fragment_ai_voice);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        NavController navController = NavHostFragment.findNavController(this);
        view.findViewById(R.id.btn_back).setOnClickListener(v -> navController.navigateUp());

        prefs = SettingsPrefs.get(requireContext());
        sync = new SettingsSync(requireContext(), new ProfileRepository());
        pace = prefs.getInt(KEY_PACE, DEFAULT_PACE);

        MaterialSwitch subtitleSwitch = view.findViewById(R.id.switch_subtitle);
        MaterialSwitch translationSwitch = view.findViewById(R.id.switch_translation);
        // Hai công tắc gửi lên server ngay khi gạt (lỗi thì tự gạt lại)
        SyncedSwitch.bind(subtitleSwitch, prefs.getBoolean(KEY_SUBTITLE, true), sync, (r, v) -> r.aiShowSubtitle = v);
        SyncedSwitch.bind(translationSwitch, prefs.getBoolean(KEY_TRANSLATION, false), sync, (r, v) -> r.aiShowTranslation = v);

        for (int i = 0; i < PACE_CARD_IDS.length; i++) {
            final int index = i;
            view.findViewById(PACE_CARD_IDS[i]).setOnClickListener(v -> {
                pace = index;
                updatePaceSelection();
            });
        }
        updatePaceSelection();

        // Nghe thử đọc bằng đúng bộ đọc của màn luyện nói, theo tốc độ ĐANG CHỌN (kể cả chưa bấm Lưu)
        previewPlayer = new AndroidTtsPlayer(requireContext(), (float) SettingsSync.paceToSpeed(pace));
        view.findViewById(R.id.card_preview).setOnClickListener(v -> {
            if (previewPlayer.hasFailed()) {
                Toast.makeText(requireContext(), R.string.practice_tts_unavailable, Toast.LENGTH_SHORT).show();
                return;
            }
            previewPlayer.setRate((float) SettingsSync.paceToSpeed(pace));
            previewPlayer.speak(getString(R.string.ai_voice_sample));
            Toast.makeText(requireContext(), R.string.ai_voice_previewing, Toast.LENGTH_SHORT).show();
        });

        View saveButton = view.findViewById(R.id.btn_save);
        saveButton.setOnClickListener(v -> {
            UpdateSettingsRequest request = new UpdateSettingsRequest();
            request.aiSpeed = SettingsSync.paceToSpeed(pace);
            saveButton.setEnabled(false);
            sync.push(request, new AuthRepository.Callback<Settings>() {
                @Override
                public void onSuccess(Settings data) {
                    if (!isAdded()) {
                        return;
                    }
                    Toast.makeText(requireContext(), R.string.ai_voice_saved, Toast.LENGTH_SHORT).show();
                    navController.navigateUp();
                }

                @Override
                public void onError(String message) {
                    if (!isAdded()) {
                        return;
                    }
                    saveButton.setEnabled(true);
                    Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    @Override
    public void onDestroyView() {
        if (previewPlayer != null) {
            previewPlayer.shutdown();
            previewPlayer = null;
        }
        super.onDestroyView();
    }

    private void updatePaceSelection() {
        for (int i = 0; i < PACE_CARD_IDS.length; i++) {
            requireView().findViewById(PACE_CARD_IDS[i]).setBackgroundResource(
                    i == pace ? R.drawable.bg_level_card_selected : R.drawable.bg_level_card);
        }
    }
}
