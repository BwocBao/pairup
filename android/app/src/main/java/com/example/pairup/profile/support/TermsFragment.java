package com.example.pairup.profile.support;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import com.example.pairup.R;

/**
 * Màn Điều khoản sử dụng - Figma 266:1774.
 *
 * <p>Nội dung tĩnh: ngày cập nhật + 3 nhóm điều khoản.</p>
 */
public class TermsFragment extends Fragment {

    public TermsFragment() {
        super(R.layout.fragment_terms);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        view.findViewById(R.id.btn_back).setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigateUp());
    }
}
