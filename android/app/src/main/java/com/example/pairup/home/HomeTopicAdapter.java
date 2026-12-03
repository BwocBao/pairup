package com.example.pairup.home;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;

import java.util.List;

/**
 * Dải chủ đề lướt ngang - dùng ở tab Trang chủ và ở gợi ý của trạng thái "Chưa đạt".
 * Bấm vào chủ đề mở màn chi tiết chủ đề. Danh sách đổi được ({@link #setTopics}) vì chủ đề tải từ server.
 */
class HomeTopicAdapter extends RecyclerView.Adapter<HomeTopicAdapter.TopicViewHolder> {

    interface Listener {
        void onTopicClick(@NonNull HomeTopic topic);
    }

    private List<HomeTopic> topics;
    private final Listener listener;
    private final boolean showLevelBadge;

    HomeTopicAdapter(@NonNull List<HomeTopic> topics, @NonNull Listener listener) {
        this(topics, listener, true);
    }

    /**
     * @param showLevelBadge true khi các chủ đề khác mức khó nằm chung một dải (Trang chủ);
     *                       false khi mỗi dải đã là một mức khó (Mục tiêu hôm nay) để khỏi lặp nhãn.
     */
    HomeTopicAdapter(@NonNull List<HomeTopic> topics, @NonNull Listener listener,
                     boolean showLevelBadge) {
        this.topics = topics;
        this.listener = listener;
        this.showLevelBadge = showLevelBadge;
    }

    void setTopics(@NonNull List<HomeTopic> newTopics) {
        this.topics = newTopics;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public TopicViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_home_topic, parent, false);
        return new TopicViewHolder(view, showLevelBadge);
    }

    @Override
    public void onBindViewHolder(@NonNull TopicViewHolder holder, int position) {
        holder.bind(topics.get(position), listener);
    }

    @Override
    public int getItemCount() {
        return topics.size();
    }

    static final class TopicViewHolder extends RecyclerView.ViewHolder {

        private final ImageView image;
        private final TextView level;
        private final TextView name;
        private final TextView minutes;

        TopicViewHolder(@NonNull View itemView, boolean showLevelBadge) {
            super(itemView);
            image = itemView.findViewById(R.id.iv_home_topic_image);
            level = itemView.findViewById(R.id.tv_home_topic_level);
            name = itemView.findViewById(R.id.tv_home_topic_name);
            minutes = itemView.findViewById(R.id.tv_home_topic_minutes);
            level.setVisibility(showLevelBadge ? View.VISIBLE : View.GONE);
        }

        void bind(@NonNull HomeTopic topic, @NonNull Listener listener) {
            image.setImageResource(topic.getImageRes());
            level.setText(topic.getLevel().name());
            level.setBackgroundResource(levelBackground(topic.getLevel()));
            name.setText(topic.getName());
            minutes.setText(topic.getMinutesLabel());
            itemView.setOnClickListener(v -> listener.onTopicClick(topic));
        }

        private static int levelBackground(HomeTopic.Level level) {
            switch (level) {
                case MEDIUM:
                    return R.drawable.bg_home_level_medium;
                case HARD:
                    return R.drawable.bg_home_level_hard;
                case EASY:
                default:
                    return R.drawable.bg_home_level_easy;
            }
        }
    }
}
