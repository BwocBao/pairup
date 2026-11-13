package com.example.pairup.ai;

import androidx.annotation.NonNull;

/** Một lượt trong hội thoại luyện nói (của AI hoặc của người học). */
public final class TutorTurn {

    public static final String ROLE_AI = "ai";
    public static final String ROLE_USER = "user";

    private final String role;
    private final String text;

    public TutorTurn(@NonNull String role, @NonNull String text) {
        this.role = role;
        this.text = text;
    }

    @NonNull
    public String getRole() {
        return role;
    }

    @NonNull
    public String getText() {
        return text;
    }

    public boolean isUser() {
        return ROLE_USER.equals(role);
    }
}
