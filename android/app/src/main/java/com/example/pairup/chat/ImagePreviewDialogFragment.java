package com.example.pairup.chat;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.DialogFragment;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.example.pairup.R;
import com.example.pairup.core.ui.ZoomableImageView;

/**
 * Xem ảnh của một tin nhắn ở chế độ toàn màn hình: chạm vào ảnh trong đoạn chat để mở.
 *
 * <p>Nền đen, ảnh vừa khung; chụm hai ngón để phóng to / thu nhỏ, kéo để di chuyển, chạm đúp để
 * phóng to rồi thu nhỏ lại (xem {@link com.example.pairup.core.ui.ZoomableImageView}). Nút X ở
 * góc trái phía trên (hoặc nút Back) để thoát.</p>
 */
public class ImagePreviewDialogFragment extends DialogFragment {

    public static final String TAG = "image_preview";

    private static final String ARG_IMAGE_URL = "imageUrl";
    private static final String ARG_LOCAL_IMAGE = "localImage";

    /**
     * Mở ảnh của một tin nhắn. Ưu tiên ảnh trên server; tin đang gửi (chưa có mã) thì dùng ảnh
     * vừa chọn trên máy.
     */
    @NonNull
    public static ImagePreviewDialogFragment newInstance(@Nullable String imageUrl,
                                                         @Nullable String localImage) {
        ImagePreviewDialogFragment fragment = new ImagePreviewDialogFragment();
        Bundle args = new Bundle();
        args.putString(ARG_IMAGE_URL, imageUrl);
        args.putString(ARG_LOCAL_IMAGE, localImage);
        fragment.setArguments(args);
        return fragment;
    }

    public ImagePreviewDialogFragment() {
        super(R.layout.dialog_image_preview);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(STYLE_NO_TITLE, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        view.findViewById(R.id.btn_image_preview_close).setOnClickListener(v -> dismiss());

        // Thanh hệ thống đã ẩn nên không cần né status bar; chỉ né "tai thỏ" để nút X không bị che.
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            Insets cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
            v.setPadding(cutout.left, cutout.top, cutout.right, cutout.bottom);
            return insets;
        });

        Bundle args = getArguments();
        String imageUrl = args == null ? null : args.getString(ARG_IMAGE_URL);
        String localImage = args == null ? null : args.getString(ARG_LOCAL_IMAGE);
        Object source = imageUrl != null ? imageUrl
                : localImage != null ? Uri.parse(localImage) : null;
        if (source == null) {
            dismiss();
            return;
        }

        ZoomableImageView imageView = view.findViewById(R.id.iv_image_preview);
        Glide.with(this)
                .load(source)
                .listener(new RequestListener<Drawable>() {
                    @Override
                    public boolean onLoadFailed(@Nullable GlideException e, Object model,
                                                @NonNull Target<Drawable> target,
                                                boolean isFirstResource) {
                        if (isAdded()) {
                            Toast.makeText(requireContext(), R.string.chat_image_preview_error,
                                    Toast.LENGTH_SHORT).show();
                        }
                        return false;
                    }

                    @Override
                    public boolean onResourceReady(@NonNull Drawable resource, @NonNull Object model,
                                                   @NonNull Target<Drawable> target,
                                                   @NonNull DataSource dataSource,
                                                   boolean isFirstResource) {
                        return false;
                    }
                })
                .into(imageView);
    }

    @Override
    public void onStart() {
        super.onStart();

        Dialog dialog = getDialog();
        if (dialog == null) {
            return;
        }
        Window window = dialog.getWindow();
        if (window == null) {
            return;
        }
        window.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        window.setDimAmount(0f);
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);

        // Ảnh chiếm trọn màn hình; thanh hệ thống ẩn đi, vuốt từ mép để hiện tạm.
        WindowCompat.setDecorFitsSystemWindows(window, false);
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(window, window.getDecorView());
        controller.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        controller.hide(WindowInsetsCompat.Type.systemBars());
    }
}
