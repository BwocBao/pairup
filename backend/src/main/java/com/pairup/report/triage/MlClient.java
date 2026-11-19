package com.pairup.report.triage;

import java.util.List;

/**
 * Cổng gọi {@code ml-service}: chấm điểm độc hại cho một danh sách tin nhắn. Có bản thật ({@link HttpMlClient}) và bản điều khiển được cho test.
 * Mọi lỗi (không nối được, quá hạn, trả sai) là {@link MlException}: việc nền sẽ thử lại, hết lần thì báo cáo vẫn nằm trong hàng chờ, chỉ thiếu điểm AI.
 */
public interface MlClient {

    /** Kết quả cho MỘT tin. {@code label} là TOXIC hoặc OK; {@code score} từ 0 đến 1; {@code language} là "en" hoặc "vi". */
    record Result(String language, double score, String label) {
        public boolean toxic() {
            return "TOXIC".equals(label);
        }
    }

    /** Kết quả cả lô, cùng thứ tự và số lượng với tin đã gửi, kèm phiên bản mô hình đã chấm. */
    record Response(String modelVersion, List<Result> results) {
    }

    /** {@code texts} không rỗng, tối đa {@code pairup.ml.max-messages} tin. */
    Response classify(List<String> texts);
}
