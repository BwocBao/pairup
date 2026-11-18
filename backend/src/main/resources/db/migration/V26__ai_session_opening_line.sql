-- Buổi luyện TIẾP TỤC từ buổi cũ (POST /api/ai/sessions/{id}/resume) mở đầu bằng một câu riêng ("Welcome back! ..." kèm câu cuối gia sư đã nói ở buổi cũ),
-- không phải câu mở đầu của kịch bản. NULL = buổi thường, dùng câu mở đầu của kịch bản.
ALTER TABLE ai_session ADD COLUMN opening_line TEXT;
