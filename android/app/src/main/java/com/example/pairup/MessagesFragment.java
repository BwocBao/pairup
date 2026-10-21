package com.example.pairup;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

/**
 * Tab Tin nhắn - placeholder, chờ frame thiết kế.
 */
public class MessagesFragment extends Fragment {

    public MessagesFragment() {
        super(R.layout.fragment_placeholder);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        ((TextView) view.findViewById(R.id.tv_placeholder_title)).setText(R.string.nav_messages);
    }
}
