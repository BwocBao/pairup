package com.example.pairup.history;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import com.example.pairup.network.ApiModels.AiSession;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Danh sách tab "Với AI": xen kẽ tiêu đề ngày và từng buổi (xem {@link AiHistoryRows}). Chạm một buổi để xem lại. */
final class AiHistoryAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    interface OnItemClick {
        void onClick(@NonNull AiSession session);
    }

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_SESSION = 1;

    private final OnItemClick onClick;
    private List<AiHistoryRows.Row> rows = new ArrayList<>();

    AiHistoryAdapter(@NonNull OnItemClick onClick) {
        this.onClick = onClick;
    }

    void submit(@NonNull List<AiHistoryRows.Row> newRows) {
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
        View view = inflater.inflate(R.layout.item_history_ai_session, parent, false);
        RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = (int) (8 * parent.getResources().getDisplayMetrics().density);
        view.setLayoutParams(params);
        return new SessionHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        AiHistoryRows.Row row = rows.get(position);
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

        void bind(AiHistoryRows.Row row) {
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
        private final TextView name;
        private final TextView detail;
        private final TextView status;

        SessionHolder(@NonNull View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.tv_ai_history_name);
            detail = itemView.findViewById(R.id.tv_ai_history_detail);
            status = itemView.findViewById(R.id.tv_ai_history_status);
        }

        void bind(@NonNull AiSession session, @NonNull OnItemClick onClick) {
            Context context = itemView.getContext();
            name.setText(session.scenarioTitle == null ? "" : session.scenarioTitle);
            detail.setText(context.getString(R.string.history_ai_row_format, session.turnCount, session.speakingSeconds / 60, timeOf(session.startedAt)));
            boolean active = "ACTIVE".equals(session.status);
            status.setVisibility(active ? View.VISIBLE : View.GONE);
            itemView.setOnClickListener(v -> onClick.onClick(session));
        }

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
