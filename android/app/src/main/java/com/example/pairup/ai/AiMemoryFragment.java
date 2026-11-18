package com.example.pairup.ai;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.pairup.R;
import com.example.pairup.network.ApiModels.AiMemory;

import java.util.List;

/**
 * Màn "AI nhớ gì về bạn" (mở từ Quyền riêng tư): ghi chú của gia sư (tiếng Anh), lỗi hay mắc, từ vựng cần ôn, sở thích; nút "Xóa bộ nhớ" có hỏi lại.
 * Đang tắt "Cho AI nhớ buổi trước" thì có dòng nhắc (gia sư không dùng và không cập nhật bộ nhớ, nhưng nội dung cũ vẫn xóa được).
 */
public class AiMemoryFragment extends Fragment {

    private AiMemoryViewModel viewModel;
    private View content;
    private View progress;
    private TextView tvEmpty;
    private TextView tvOff;
    private View sectionSummary;
    private TextView tvSummary;
    private View sectionErrors;
    private LinearLayout llErrors;
    private View sectionVocab;
    private LinearLayout llVocab;
    private View sectionInterests;
    private LinearLayout llInterests;
    private View btnDelete;

    public AiMemoryFragment() {
        super(R.layout.fragment_ai_memory);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        content = view.findViewById(R.id.memory_content);
        progress = view.findViewById(R.id.memory_progress);
        tvEmpty = view.findViewById(R.id.tv_memory_empty);
        tvOff = view.findViewById(R.id.tv_memory_off);
        sectionSummary = view.findViewById(R.id.section_summary);
        tvSummary = view.findViewById(R.id.tv_memory_summary);
        sectionErrors = view.findViewById(R.id.section_errors);
        llErrors = view.findViewById(R.id.ll_errors);
        sectionVocab = view.findViewById(R.id.section_vocab);
        llVocab = view.findViewById(R.id.ll_vocab);
        sectionInterests = view.findViewById(R.id.section_interests);
        llInterests = view.findViewById(R.id.ll_interests);
        btnDelete = view.findViewById(R.id.btn_memory_delete);

        view.findViewById(R.id.btn_back).setOnClickListener(v -> NavHostFragment.findNavController(this).navigateUp());
        btnDelete.setOnClickListener(v -> confirmDelete());

        viewModel = new ViewModelProvider(this).get(AiMemoryViewModel.class);
        viewModel.getMemory().observe(getViewLifecycleOwner(), memory -> render());
        viewModel.getLoading().observe(getViewLifecycleOwner(), loading -> render());
        viewModel.getMessage().observe(getViewLifecycleOwner(), event -> {
            String text = event == null ? null : event.getContentIfNotHandled();
            if (text != null && isAdded()) {
                Toast.makeText(requireContext(), text, Toast.LENGTH_LONG).show();
            }
        });
        render();
    }

    private void render() {
        AiMemory memory = viewModel.getMemory().getValue();
        boolean loading = Boolean.TRUE.equals(viewModel.getLoading().getValue());
        progress.setVisibility(loading && memory == null ? View.VISIBLE : View.GONE);
        if (memory == null) {
            content.setVisibility(View.GONE);
            return;
        }
        content.setVisibility(View.VISIBLE);
        tvOff.setVisibility(memory.enabled ? View.GONE : View.VISIBLE);

        boolean empty = AiMemoryContent.isEmpty(memory);
        tvEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        btnDelete.setVisibility(empty ? View.GONE : View.VISIBLE);

        String summary = AiMemoryContent.summaryOf(memory);
        sectionSummary.setVisibility(summary.isEmpty() ? View.GONE : View.VISIBLE);
        tvSummary.setText(summary);
        fill(sectionErrors, llErrors, AiMemoryContent.clean(memory.frequentErrors));
        fill(sectionVocab, llVocab, AiMemoryContent.clean(memory.vocabToReview));
        fill(sectionInterests, llInterests, AiMemoryContent.clean(memory.interests));
    }

    private void fill(@NonNull View section, @NonNull LinearLayout container, @NonNull List<String> items) {
        container.removeAllViews();
        section.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (String item : items) {
            TextView row = (TextView) inflater.inflate(R.layout.item_memory_line, container, false);
            row.setText(item);
            container.addView(row);
        }
    }

    private void confirmDelete() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.ai_memory_delete_title)
                .setMessage(R.string.ai_memory_delete_message)
                .setPositiveButton(R.string.ai_memory_delete_confirm, (d, w) -> viewModel.delete())
                .setNegativeButton(R.string.ai_memory_delete_cancel, null)
                .show();
    }
}
