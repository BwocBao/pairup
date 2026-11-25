package com.pairup.report.triage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pairup.report.triage.MlClient.Result;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Gộp kết quả từng tin thành kết luận của báo cáo (hàm thuần, không cần CSDL). */
class TriageVerdictTest {

    private static Result toxicEn(double s) {
        return new Result("en", s, "TOXIC");
    }

    private static Result toxicVi(double s) {
        return new Result("vi", s, "TOXIC");
    }

    private static Result ok(double s) {
        return new Result("en", s, "OK");
    }

    @Test
    @DisplayName("Có tin TOXIC: nhãn TOXIC, điểm = điểm CAO NHẤT, lý do đếm theo ngôn ngữ và ghi phiên bản mô hình")
    void toxicWhenAnyMessageIsToxic() {
        TriageVerdict v = TriageVerdict.of(List.of(ok(0.02), toxicEn(0.91), toxicVi(0.64), ok(0.1)), "logreg-v1");

        assertThat(v.label()).isEqualTo("TOXIC");
        assertThat(v.score()).isEqualByComparingTo(new BigDecimal("0.910"));
        assertThat(v.scored()).as("số tin đã chấm").isEqualTo(4);
        assertThat(v.toxic()).as("số tin độc hại").isEqualTo(2);
        assertThat(v.reason()).contains("2/4 tin").contains("0,91").contains("tiếng Anh 1").contains("tiếng Việt 1").contains("[logreg-v1]").contains("Chỉ là gợi ý");
    }

    @Test
    @DisplayName("Không tin nào vượt ngưỡng: nhãn OK, vẫn giữ điểm cao nhất")
    void okWhenNoMessageIsToxic() {
        TriageVerdict v = TriageVerdict.of(List.of(ok(0.05), ok(0.19)), "logreg-v1");

        assertThat(v.label()).isEqualTo("OK");
        assertThat(v.score()).isEqualByComparingTo(new BigDecimal("0.190"));
        assertThat(v.scored()).isEqualTo(2);
        assertThat(v.toxic()).isZero();
        assertThat(v.reason()).contains("đã chấm 2 tin").contains("0,19");
    }

    @Test
    @DisplayName("Điểm làm tròn 3 chữ số (khớp cột NUMERIC(4,3)); điểm 1 vẫn vừa cột")
    void scoreFitsTheColumn() {
        assertThat(TriageVerdict.of(List.of(toxicEn(0.123456)), "v").score()).isEqualByComparingTo(new BigDecimal("0.123"));
        assertThat(TriageVerdict.of(List.of(toxicEn(1.0)), "v").score()).isEqualByComparingTo(new BigDecimal("1.000"));
        assertThat(TriageVerdict.of(List.of(ok(0.0)), "v").score()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Lý do không chép nội dung tin và không thêm đuôi phiên bản khi thiếu")
    void noVersionSuffixWhenBlank() {
        assertThat(TriageVerdict.of(List.of(ok(0.1)), "").reason()).doesNotContain("[");
        assertThat(TriageVerdict.of(List.of(ok(0.1)), null).reason()).doesNotContain("[");
    }

    @Test
    @DisplayName("Danh sách rỗng là lỗi lập trình (worker phải xử lý 'không có tin' riêng)")
    void emptyIsRejected() {
        assertThatThrownBy(() -> TriageVerdict.of(List.of(), "v")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Chọn kết quả tốt nhất của từng tin: ưu tiên bản TOXIC, rồi điểm cao nhất (tin đã sửa có hai bản)")
    void bestPerMessagePrefersToxicThenHigherScore() {
        // tin 0 có hai bản (OK 0.3 và TOXIC 0.6); tin 1 một bản OK 0.1; tin 2 hai bản OK 0.05 và OK 0.4
        List<Result> results = List.of(ok(0.3), toxicEn(0.6), ok(0.1), ok(0.05), ok(0.4));
        List<Integer> owner = List.of(0, 0, 1, 2, 2);

        List<Result> best = ReportTriageWorker.bestPerMessage(3, owner, results);

        assertThat(best).containsExactly(toxicEn(0.6), ok(0.1), ok(0.4));
    }
}
