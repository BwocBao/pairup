package com.example.pairup.home;

import android.graphics.Color;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;

import java.util.List;

/**
 * Danh sách lựa chọn mục tiêu mỗi ngày trong sheet "Đổi" - Figma 299:2260.
 * Mục tiêu đang áp dụng được đánh dấu selected; bấm "Lưu" mới trả kết quả về.
 */
class GoalOptionAdapter extends RecyclerView.Adapter<GoalOptionAdapter.OptionViewHolder> {

    static final class Option {
        final int minutes;
        final String title;
        final String note;
        final String recommendedSuffix;

        Option(int minutes, @NonNull String title, @NonNull String note,
               @NonNull String recommendedSuffix) {
            this.minutes = minutes;
            this.title = title;
            this.note = note;
            this.recommendedSuffix = recommendedSuffix;
        }
    }

    interface Listener {
        void onOptionClick(int minutes);
    }

    private final List<Option> options;
    private final Listener listener;
    private int selectedMinutes;

    GoalOptionAdapter(@NonNull List<Option> options, int selectedMinutes,
                      @NonNull Listener listener) {
        this.options = options;
        this.selectedMinutes = selectedMinutes;
        this.listener = listener;
    }

    int getSelectedMinutes() {
        return selectedMinutes;
    }

    void setSelectedMinutes(int minutes) {
        if (selectedMinutes == minutes) {
            return;
        }
        selectedMinutes = minutes;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public OptionViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_goal_option, parent, false);
        return new OptionViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull OptionViewHolder holder, int position) {
        Option option = options.get(position);
        holder.bind(option, option.minutes == selectedMinutes, listener);
    }

    @Override
    public int getItemCount() {
        return options.size();
    }

    static final class OptionViewHolder extends RecyclerView.ViewHolder {

        private final TextView title;
        private final TextView note;
        private final int recommendedColor;

        OptionViewHolder(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.tv_goal_option_title);
            note = itemView.findViewById(R.id.tv_goal_option_note);
            recommendedColor = Color.parseColor("#2ECC71");
        }

        void bind(@NonNull Option option, boolean selected, @NonNull Listener listener) {
            title.setText(option.title);
            if (option.recommendedSuffix.isEmpty()) {
                note.setText(option.note);
            } else {
                String full = option.note + " " + option.recommendedSuffix;
                SpannableString text = new SpannableString(full);
                text.setSpan(
                        new ForegroundColorSpan(recommendedColor),
                        full.length() - option.recommendedSuffix.length(),
                        full.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                note.setText(text);
            }
            itemView.setSelected(selected);
            itemView.setOnClickListener(v -> listener.onOptionClick(option.minutes));
        }
    }
}
