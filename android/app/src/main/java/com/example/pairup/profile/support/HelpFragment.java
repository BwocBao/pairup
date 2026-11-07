package com.example.pairup.profile.support;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import com.example.pairup.R;

/**
 * Màn Trợ giúp và góp ý - Figma 266:1388.
 *
 * <p>4 card FAQ lấy từ component "Frame 77", mặc định ở trạng thái Collapsed (chỉ hiện
 * tiêu đề, mũi tên chĩa lên); chạm vào card để mở/đóng câu trả lời. Card "Gửi góp ý"
 * mở màn Gửi góp ý / Báo lỗi.</p>
 */
public class HelpFragment extends Fragment {

    @StringRes
    private static final int[] FAQ_TITLES = {
            R.string.help_faq_streak_title,
            R.string.help_faq_match_title,
            R.string.help_faq_quota_title,
            R.string.help_faq_record_title,
    };

    @StringRes
    private static final int[] FAQ_BODIES = {
            R.string.help_faq_streak_body,
            R.string.help_faq_match_body,
            R.string.help_faq_quota_body,
            R.string.help_faq_record_body,
    };

    private static final int FAQ_CARD_GAP_DP = 20;

    public HelpFragment() {
        super(R.layout.fragment_help);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        view.findViewById(R.id.btn_back).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigateUp());

        LinearLayout container = view.findViewById(R.id.faq_container);
        int gap = Math.round(FAQ_CARD_GAP_DP * getResources().getDisplayMetrics().density);

        for (int i = 0; i < FAQ_TITLES.length; i++) {
            View card = getLayoutInflater().inflate(R.layout.item_help_faq, container, false);
            ((TextView) card.findViewById(R.id.tvFaqTitle)).setText(FAQ_TITLES[i]);
            ((TextView) card.findViewById(R.id.tvFaqBody)).setText(FAQ_BODIES[i]);

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                params.topMargin = gap;
            }
            container.addView(card, params);

            card.setOnClickListener(v -> toggleFaq(card));
        }

        // Mở màn Gửi góp ý / Báo lỗi (Figma 266:1559); màn đó gửi thật lên server (xem FeedbackFragment).
        view.findViewById(R.id.card_feedback).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.action_help_to_feedback));
    }

    /** Mở/đóng câu trả lời của card; mũi tên xoay theo trạng thái. */
    private void toggleFaq(View card) {
        View body = card.findViewById(R.id.tvFaqBody);
        View chevron = card.findViewById(R.id.ivFaqChevron);

        boolean isExpanded = body.getVisibility() == View.VISIBLE;
        body.setVisibility(isExpanded ? View.GONE : View.VISIBLE);
        // Đóng: chĩa lên (180°), mở: chĩa xuống (0°) - đúng 2 variant Collapsed/Expanded.
        chevron.animate()
                .rotation(isExpanded ? 180f : 0f)
                .setDuration(150)
                .start();
    }
}
