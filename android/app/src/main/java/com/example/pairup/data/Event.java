package com.example.pairup.data;

/**
 * Bọc một sự kiện dùng một lần (toast, điều hướng...) để LiveData không phát lại
 * sau khi xoay màn hình hoặc khi fragment được tạo lại.
 */
public final class Event<T> {

    private final T content;
    private boolean handled;

    public Event(T content) {
        this.content = content;
    }

    /** Trả về nội dung ở lần gọi đầu tiên, các lần sau trả null. */
    public T getContentIfNotHandled() {
        if (handled) {
            return null;
        }
        handled = true;
        return content;
    }

    public T peekContent() {
        return content;
    }
}
