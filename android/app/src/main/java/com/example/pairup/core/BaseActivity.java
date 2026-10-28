package com.example.pairup.core;

import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import androidx.appcompat.app.AppCompatActivity;

/**
 * Activity cơ sở cho các màn có ô nhập liệu.
 *
 * <p>Chạm ra ngoài ô nhập (vùng trống, nút bấm, tiêu đề...) thì hạ bàn phím và bỏ focus
 * của ô đang nhập. Chạm vào một ô nhập khác thì giữ nguyên bàn phím để chuyển focus.</p>
 */
public class BaseActivity extends AppCompatActivity {

    /**
     * Khung bao rộng hơn ô nhập tối đa bao nhiêu dp thì vẫn coi là một phần của ô nhập.
     * 24dp đủ cho viền/nền field và nút hiện mật khẩu, nhưng loại các layout lớn.
     */
    private static final int MAX_WRAPPER_EXTRA_DP = 24;

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            hideKeyboardIfTouchOutsideInput(event);
        }
        return super.dispatchTouchEvent(event);
    }

    private void hideKeyboardIfTouchOutsideInput(MotionEvent event) {
        View focused = getCurrentFocus();
        if (!(focused instanceof EditText)) {
            return;
        }

        View content = findViewById(android.R.id.content);
        if (content == null || isTouchOnInput(content, event.getRawX(), event.getRawY())) {
            return;
        }

        hideKeyboard(focused);
        focused.clearFocus();
    }

    /**
     * Điểm chạm có nằm trong vùng nhập hay không.
     *
     * <p>Tính cả khung bao của ô nhập (nền/viền của field, nút hiện/ẩn mật khẩu) để các nút
     * phụ như hiện/ẩn mật khẩu vẫn giữ được bàn phím. Khung bao chỉ được tính khi nó "ôm sát"
     * ô nhập: nếu không, các layout lớn (ví dụ cả một tab của màn Gửi góp ý) sẽ bị coi là
     * vùng nhập và bàn phím không hạ xuống khi người dùng chạm ra ngoài ô.</p>
     */
    private static boolean isTouchOnInput(View view, float x, float y) {
        if (view == null || !view.isShown()) {
            return false;
        }

        if (view instanceof EditText) {
            if (isInside(view, x, y)) {
                return true;
            }
            ViewParent parent = view.getParent();
            return parent instanceof View
                    && isSnugWrapperAround((View) parent, view)
                    && isInside((View) parent, x, y);
        }

        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (isTouchOnInput(group.getChildAt(i), x, y)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Khung bao được coi là một phần của ô nhập khi không cao hơn ô nhập quá ngưỡng cho phép. */
    private static boolean isSnugWrapperAround(View wrapper, View input) {
        return wrapper.getHeight() - input.getHeight() <= dpToPx(wrapper, MAX_WRAPPER_EXTRA_DP);
    }

    private static int dpToPx(View view, int dp) {
        return Math.round(dp * view.getResources().getDisplayMetrics().density);
    }

    private static boolean isInside(View view, float x, float y) {
        if (view == null || !view.isShown()) {
            return false;
        }
        Rect bounds = new Rect();
        return view.getGlobalVisibleRect(bounds) && bounds.contains((int) x, (int) y);
    }

    /** Ẩn bàn phím ảo đang gắn với {@code view}. */
    protected void hideKeyboard(View view) {
        InputMethodManager inputMethodManager =
                (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (inputMethodManager != null) {
            inputMethodManager.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }
}
