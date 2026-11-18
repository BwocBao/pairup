import { describe, expect, it } from "vitest";
import { ACTION_LABEL, formatDateTime, formatDuration, formatMillis, formatPercent, label, shortDate } from "./format";

describe("formatDuration", () => {
  it.each([
    [null, "-"],
    [undefined, "-"],
    [0, "0 giây"],
    [40, "40 giây"],
    [60, "1 phút"],
    [125, "2 phút 5 giây"],
    [3600, "1 giờ"],
    [3725, "1 giờ 2 phút"],
    [-5, "0 giây"],
  ])("%s thành %s", (input, expected) => {
    expect(formatDuration(input as number | null | undefined)).toBe(expected);
  });
});

describe("formatMillis", () => {
  it.each([
    [null, "-"],
    [undefined, "-"],
    [0, "0 ms"],
    [850, "850 ms"],
    [999.4, "999 ms"],
    [1000, "1 giây"],
    [1450, "1,45 giây"],
    [12000, "12 giây"],
  ])("%s thành %s", (input, expected) => {
    expect(formatMillis(input as number | null | undefined)).toBe(expected);
  });
});

describe("formatPercent", () => {
  it("đổi tỉ lệ 0..1 sang phần trăm, null thành dấu gạch", () => {
    expect(formatPercent(0.5)).toBe("50%");
    expect(formatPercent(0)).toBe("0%");
    expect(formatPercent(1)).toBe("100%");
    expect(formatPercent(null)).toBe("-");
  });
});

describe("formatDateTime", () => {
  it("hiển thị theo giờ Việt Nam (UTC+7), không phụ thuộc múi giờ máy", () => {
    const text = formatDateTime("2026-11-07T00:30:00Z");
    expect(text).toContain("07/11/2026");
    expect(text).toContain("07:30");
  });

  it("rỗng hoặc sai định dạng thì trả dấu gạch", () => {
    expect(formatDateTime(null)).toBe("-");
    expect(formatDateTime("khong-phai-ngay")).toBe("-");
  });

  it("qua nửa đêm UTC vẫn sang ngày kế tiếp ở Việt Nam", () => {
    expect(formatDateTime("2026-11-06T18:00:00Z")).toContain("07/11/2026");
  });
});

describe("shortDate và label", () => {
  it("shortDate lấy ngày/tháng", () => {
    expect(shortDate("2026-11-07")).toBe("07/11");
  });

  it("label trả nhãn tiếng Việt, giá trị lạ trả nguyên, rỗng trả dấu gạch", () => {
    expect(label(ACTION_LABEL, "BAN_USER")).toBe("Khóa tài khoản");
    expect(label(ACTION_LABEL, "HIDE_TOPIC")).toBe("Ẩn chủ đề");
    expect(label(ACTION_LABEL, "UPDATE_SCENARIO")).toBe("Sửa kịch bản AI");
    expect(label(ACTION_LABEL, "MOI_LA")).toBe("MOI_LA");
    expect(label(ACTION_LABEL, null)).toBe("-");
  });
});
