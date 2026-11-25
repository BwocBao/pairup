package com.pairup.admin.metrics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Sức khỏe của chính máy chủ backend đang trả lời (trang "Hệ thống" của web admin). Mọi số là của MỘT máy chủ và tính từ lúc nó khởi động.
 * Giá trị không đo được (ví dụ hệ điều hành không cho đọc CPU) là null, không phải 0.
 */
public record AdminSystemResponse(
        @Schema(description = "Máy chủ đã chạy được bao nhiêu giây kể từ lúc khởi động.", example = "86400")
        long uptimeSeconds,
        @Schema(description = "Bộ nhớ heap của máy ảo Java.")
        Memory memory,
        @Schema(description = "CPU mà tiến trình backend đang dùng, số từ 0 đến 1 (1 = dùng hết mọi nhân). Null nếu hệ điều hành không cho đọc.", nullable = true, example = "0.04")
        Double processCpu,
        @Schema(description = "CPU của cả máy (hoặc của container), số từ 0 đến 1. Null nếu hệ điều hành không cho đọc.", nullable = true, example = "0.12")
        Double systemCpu,
        @Schema(description = "Số luồng (thread) đang sống trong tiến trình backend.", example = "64")
        int liveThreads,
        @Schema(description = "PostgreSQL: có trả lời được một câu truy vấn thử không, mất bao lâu, và tình trạng bể kết nối.")
        Database database,
        @Schema(description = "Redis: có trả lời được lệnh PING không và mất bao lâu. (Khi Redis ngừng, chính API này cũng báo lỗi 500 vì kiểm tra thu hồi token cần Redis, nên admin chỉ thấy `ok = false` trong khoảng ngắn khi Redis chập chờn.)")
        Redis redis,
        @Schema(description = "Kết nối thời gian thực (WebSocket) đang mở trên máy chủ này.")
        Realtime realtime,
        @Schema(description = "Các yêu cầu HTTP máy chủ đã phục vụ từ lúc khởi động.")
        Http http,
        @Schema(description = "Hàng đợi việc nền trong RabbitMQ (gia sư AI, chấm điểm báo cáo...): số việc đang chờ và số việc nằm ở hàng THƯ CHẾT (việc đã lỗi hết số lần thử). Null nếu không hỏi được RabbitMQ.", nullable = true)
        List<QueueInfo> queues) {

    @Schema(description = "Một hàng đợi việc nền.")
    public record QueueInfo(
            @Schema(description = "Tên hàng đợi.", example = "report.triage")
            String name,
            @Schema(description = "Số việc đang chờ trong hàng đợi (chưa có người nhận hoặc đang xử lý). Null nếu hàng đợi chưa được tạo.", nullable = true, example = "0")
            Long waiting,
            @Schema(description = "Số việc nằm ở hàng thư chết `{tên}.dlq`: việc đã thử lại hết số lần mà vẫn lỗi, chờ người vận hành xem. Với `report.triage`, báo cáo tương ứng có ai_status = FAILED và chấm lại được ở web admin. Null nếu hàng chưa được tạo.", nullable = true, example = "2")
            Long deadLetters) {
    }

    @Schema(description = "Bộ nhớ heap (megabyte).")
    public record Memory(
            @Schema(description = "Heap đang dùng (MB).", example = "312")
            long heapUsedMb,
            @Schema(description = "Heap tối đa được phép dùng (MB). Null nếu máy ảo Java không đặt giới hạn.", nullable = true, example = "1024")
            Long heapMaxMb) {
    }

    @Schema(description = "Tình trạng PostgreSQL.")
    public record Database(
            @Schema(description = "`true` nếu chạy được câu `SELECT 1` thành công.", example = "true")
            boolean ok,
            @Schema(description = "Thời gian chạy câu truy vấn thử (mili giây). Null nếu không chạy được.", nullable = true, example = "2")
            Long pingMillis,
            @Schema(description = "Số kết nối trong bể đang bận. Null nếu không đọc được.", nullable = true, example = "1")
            Integer poolActive,
            @Schema(description = "Số kết nối trong bể đang rảnh. Null nếu không đọc được.", nullable = true, example = "9")
            Integer poolIdle,
            @Schema(description = "Số kết nối tối đa của bể. Null nếu không đọc được.", nullable = true, example = "10")
            Integer poolMax) {
    }

    @Schema(description = "Tình trạng Redis.")
    public record Redis(
            @Schema(description = "`true` nếu lệnh PING được trả lời.", example = "true")
            boolean ok,
            @Schema(description = "Thời gian một lệnh PING (mili giây). Null nếu không trả lời được.", nullable = true, example = "1")
            Long pingMillis) {
    }

    @Schema(description = "Kết nối WebSocket.")
    public record Realtime(
            @Schema(description = "Số kết nối WebSocket đã xác thực đang mở (một người nhiều máy tính nhiều kết nối).", example = "42")
            long connections,
            @Schema(description = "Số người khác nhau đang có kết nối (một người nhiều máy chỉ tính một).", example = "35")
            long onlineUsers) {
    }

    @Schema(description = "Thống kê yêu cầu HTTP từ lúc khởi động.")
    public record Http(
            @Schema(description = "Tổng số yêu cầu đã phục vụ xong.", example = "15230")
            long requests,
            @Schema(description = "Số yêu cầu kết thúc bằng lỗi máy chủ (mã 5xx).", example = "3")
            long serverErrors,
            @Schema(description = "Thời gian xử lý trung bình của một yêu cầu (mili giây). Null nếu chưa có yêu cầu nào.", nullable = true, example = "18.4")
            Double avgMillis,
            @Schema(description = "Yêu cầu chậm nhất gần đây (mili giây; Micrometer giữ mức cao nhất trong một khoảng thời gian rồi giảm dần). Null nếu chưa có yêu cầu nào.", nullable = true, example = "412.0")
            Double maxMillis) {
    }
}
