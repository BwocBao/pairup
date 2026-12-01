package com.example.pairup.ai;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.pairup.R;
import com.example.pairup.network.ApiModels.AiScenario;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Danh sách chủ đề (một dòng một chủ đề) ở màn "Tất cả chủ đề". */
class TopicListAdapter extends RecyclerView.Adapter<TopicListAdapter.Holder> {

    private final List<AiScenario> items = new ArrayList<>();
    private final Consumer<AiScenario> onClick;

    TopicListAdapter(@NonNull Consumer<AiScenario> onClick) {
        this.onClick = onClick;
    }

    void submit(@NonNull List<AiScenario> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_topic_row, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        AiScenario s = items.get(position);
        Context context = holder.itemView.getContext();
        holder.image.setImageResource(AiScenarios.imageFor(s));
        holder.title.setText(s.title);
        holder.meta.setText(context.getString(R.string.topics_row_meta, s.level,
                s.estimatedMinutes == null ? "5-10" : s.estimatedMinutes, goalNames(context, s)));
        holder.notCounted.setVisibility(s.countsForLevel ? View.GONE : View.VISIBLE);
        holder.itemView.setOnClickListener(v -> onClick.accept(s));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private static String goalNames(Context context, AiScenario s) {
        StringBuilder sb = new StringBuilder();
        if (s.goals != null) {
            for (String code : s.goals) {
                int res = TopicsFragment.goalLabel(code);
                if (sb.length() > 0) {
                    sb.append(", ");
                }
                sb.append(res == 0 ? code : context.getString(res));
            }
        }
        return sb.toString();
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ImageView image;
        final TextView title;
        final TextView meta;
        final TextView notCounted;

        Holder(@NonNull View view) {
            super(view);
            image = view.findViewById(R.id.iv_topic_row);
            title = view.findViewById(R.id.tv_topic_row_title);
            meta = view.findViewById(R.id.tv_topic_row_meta);
            notCounted = view.findViewById(R.id.tv_topic_row_not_counted);
        }
    }
}
