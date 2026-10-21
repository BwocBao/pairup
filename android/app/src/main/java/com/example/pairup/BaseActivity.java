package com.example.pairup;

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
     * <p>Tính cả khung bao của ô nhập (container có nền/viền chứa EditText) để các nút
     * phụ như hiện/ẩn mật khẩu vẫn giữ được bàn phím.</p>
     */
    private static boolean isTouchOnInput(View view, float x, float y) {
        if (view == null || !view.isShown()) {
            return false;
        }

        if (view instanceof EditText) {
            ViewParent parent = view.getParent();
            return isInside(view, x, y)
                    || (parent instanceof View && isInside((View) parent, x, y));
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
