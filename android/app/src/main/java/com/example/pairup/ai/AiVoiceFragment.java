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
import com.example.pairup.profile.settings.SettingsPrefs;
import com.google.android.material.materialswitch.MaterialSwitch;

/**
 * Màn Giọng gia sư AI - Figma 255:1830.
 *
 * <p>Chọn tốc độ nói (Chậm / Bình thường / Nhanh), nghe thử và bật/tắt phụ đề, bản dịch.
 * Dữ liệu lưu tạm ở {@link SettingsPrefs}; TODO: đẩy lên API khi có backend.</p>
 */
public class AiVoiceFragment extends Fragment {

    private static final String KEY_PACE = "voice_pace";
    private static final String KEY_SUBTITLE = "voice_subtitle";
    private static final String KEY_TRANSLATION = "voice_translation";

    private static final int[] PACE_CARD_IDS = {
            R.id.card_slow, R.id.card_normal, R.id.card_fast
    };
    private static final int DEFAULT_PACE = 1;

    private SharedPreferences prefs;
    private int pace = DEFAULT_PACE;

    public AiVoiceFragment() {
        super(R.layout.fragment_ai_voice);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        NavController navController = NavHostFragment.findNavController(this);
        view.findViewById(R.id.btn_back).setOnClickListener(v -> navController.navigateUp());

        prefs = SettingsPrefs.get(requireContext());
        pace = prefs.getInt(KEY_PACE, DEFAULT_PACE);

        MaterialSwitch subtitleSwitch = view.findViewById(R.id.switch_subtitle);
        MaterialSwitch translationSwitch = view.findViewById(R.id.switch_translation);
        subtitleSwitch.setChecked(prefs.getBoolean(KEY_SUBTITLE, true));
        translationSwitch.setChecked(prefs.getBoolean(KEY_TRANSLATION, false));

        for (int i = 0; i < PACE_CARD_IDS.length; i++) {
            final int index = i;
            view.findViewById(PACE_CARD_IDS[i]).setOnClickListener(v -> {
                pace = index;
                updatePaceSelection();
            });
        }
        updatePaceSelection();

        view.findViewById(R.id.card_preview).setOnClickListener(v ->
                Toast.makeText(requireContext(), R.string.ai_voice_previewing, Toast.LENGTH_SHORT).show());
        // TODO: phát audio mẫu bằng TTS/API giọng gia sư khi có backend.

        subtitleSwitch.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean(KEY_SUBTITLE, checked).apply());
        translationSwitch.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean(KEY_TRANSLATION, checked).apply());

        view.findViewById(R.id.btn_save).setOnClickListener(v -> {
            prefs.edit().putInt(KEY_PACE, pace).apply();
            // TODO: đồng bộ tốc độ nói lên API khi có backend.
            Toast.makeText(requireContext(), R.string.ai_voice_saved, Toast.LENGTH_SHORT).show();
            navController.navigateUp();
        });
    }

    private void updatePaceSelection() {
        for (int i = 0; i < PACE_CARD_IDS.length; i++) {
            requireView().findViewById(PACE_CARD_IDS[i]).setBackgroundResource(
                    i == pace ? R.drawable.bg_level_card_selected : R.drawable.bg_level_card);
        }
    }
}
