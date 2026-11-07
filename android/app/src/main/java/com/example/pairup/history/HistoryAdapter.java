package com.example.pairup.history;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import com.example.pairup.core.TopicLabels;
import com.example.pairup.history.HistoryRows.Row;
import com.example.pairup.network.ApiModels.MatchHistoryItem;
import com.google.android.material.imageview.ShapeableImageView;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Danh sách Lịch sử luyện tập: xen kẽ tiêu đề ngày và từng buổi (xem {@link HistoryRows}). Chạm một buổi sẽ gọi {@code onClick} (mở đoạn chat với người đó). */
final class HistoryAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    interface OnItemClick {
        void onClick(@NonNull MatchHistoryItem item);
    }

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_SESSION = 1;

    private final OnItemClick onClick;
    private List<Row> rows = new ArrayList<>();

    HistoryAdapter(@NonNull OnItemClick onClick) {
        this.onClick = onClick;
    }

    void submit(@NonNull List<Row> newRows) {
        this.rows = newRows;
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position).header ? TYPE_HEADER : TYPE_SESSION;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_HEADER) {
            return new HeaderHolder(inflater.inflate(R.layout.item_history_header, parent, false));
        }
        View view = inflater.inflate(R.layout.item_history_session, parent, false);
        RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = (int) (8 * parent.getResources().getDisplayMetrics().density);
        view.setLayoutParams(params);
        return new SessionHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row row = rows.get(position);
        if (holder instanceof HeaderHolder) {
            ((HeaderHolder) holder).bind(row);
        } else {
            ((SessionHolder) holder).bind(row.item, onClick);
        }
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    private static final class HeaderHolder extends RecyclerView.ViewHolder {
        private final TextView title;

        HeaderHolder(@NonNull View itemView) {
            super(itemView);
            title = (TextView) itemView;
        }

        void bind(Row row) {
            Context context = itemView.getContext();
            switch (row.section) {
                case TODAY:
                    title.setText(R.string.history_today);
                    break;
                case YESTERDAY:
                    title.setText(R.string.history_yesterday);
                    break;
                default:
                    title.setText(HistoryRows.olderTitle(row.date));
                    break;
            }
            title.setContentDescription(title.getText());
        }
    }

    private static final class SessionHolder extends RecyclerView.ViewHolder {
        private final ShapeableImageView avatar;
        private final TextView name;
        private final TextView detail;
        private final TextView rating;

        SessionHolder(@NonNull View itemView) {
            super(itemView);
            avatar = itemView.findViewById(R.id.iv_history_avatar);
            name = itemView.findViewById(R.id.tv_history_name);
            detail = itemView.findViewById(R.id.tv_history_detail);
            rating = itemView.findViewById(R.id.tv_history_rating);
        }

        void bind(@NonNull MatchHistoryItem item, @NonNull OnItemClick onClick) {
            Context context = itemView.getContext();
            String peerName = item.peer == null ? "" : item.peer.displayName;
            com.example.pairup.core.ui.AvatarImages.bind(avatar, item.peer == null ? null : item.peer.avatarUrl, peerName);
            name.setText(peerName);

            String time = timeOf(item.startedAt);
            String topic = TopicLabels.nameOf(item.topic);
            String topicPart = topic.isEmpty() ? "" : " · " + topic;
            if (item.durationSeconds == null) {
                detail.setText(context.getString(R.string.history_row_no_call, time, topicPart));
            } else {
                detail.setText(context.getString(R.string.history_row_format, item.durationSeconds / 60, time, topicPart));      // làm tròn xuống, như server
            }

            if (item.myRating == null) {
                rating.setText("");
                rating.setContentDescription(null);
            } else {
                rating.setText(item.myRating > 0 ? "👍" : "👎");
                rating.setContentDescription(context.getString(item.myRating > 0 ? R.string.history_rating_up : R.string.history_rating_down));
            }
            itemView.setOnClickListener(v -> onClick.onClick(item));
        }

        /** "20:15" theo giờ máy từ mốc ISO-8601 UTC; rỗng nếu mốc hỏng. */
        private static String timeOf(String iso) {
            try {
                java.time.LocalTime t = Instant.parse(iso).atZone(ZoneId.systemDefault()).toLocalTime();
                return String.format(Locale.ROOT, "%02d:%02d", t.getHour(), t.getMinute());
            } catch (RuntimeException e) {
                return "";
            }
        }
    }
}
