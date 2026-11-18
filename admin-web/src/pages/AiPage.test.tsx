import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../api/client";
import type { AiMetrics } from "../api/types";
import AiPage from "./AiPage";

const ai = vi.fn();
vi.mock("../api/endpoints", () => ({ metricsApi: { ai: (days: number) => ai(days) } }));

const METRICS: AiMetrics = {
  days: 7,
  sessions: { total: 120, active: 2, ended: 100, abandoned: 18, resumed: 9, learners: 34, avgTurns: 9.4 },
  replies: {
    done: 900,
    failed: 6,
    cancelled: 12,
    errorRate: 0.007,
    latencyMs: { avg: 1450.5, p50: 1200, p95: 3100 },
    ttftMs: { avg: 800, p50: 700, p95: 1500 },
    tokensIn: 540000,
    tokensOut: 26000,
    avgTokensPerSecond: 28.4,
  },
  corrections: { done: 880, failed: 4, pending: 1, failRate: 0.005 },
  feedbacks: { ok: 80, insufficient: 12, failed: 1, failRate: 0.012 },
  hints: { calls: 240, ok: 228, invalid: 7, error: 5, limited: 31, failRate: 0.05, latencyMs: { avg: 900, p50: 800, p95: 2100 } },
  memory: { calls: 80, ok: 76, invalid: 3, error: 1, limited: 0, failRate: 0.05, latencyMs: { avg: 1500, p50: 1400, p95: 2600 } },
  models: [
    { provider: "FREE_API", model: "gemini-3.5-flash-lite", replies: 880, avgLatencyMs: 1400, avgTtftMs: 780 },
    { provider: "FREE_API", model: "gemini-3.1-flash-lite", replies: 20, avgLatencyMs: 7000, avgTtftMs: 3000 },
  ],
  promptVersions: [{ version: "tutor.v1", replies: 900 }],
  quota: {
    sessionsToday: 42,
    perUserDailyLimit: 20,
    usersAtLimitToday: 1,
    llmCallsToday: [
      { model: "gemini-3.5-flash-lite", calls: 380, dailyBudget: 450 },
      { model: "gemini-3.1-flash-lite", calls: 12, dailyBudget: 450 },
    ],
  },
};

const EMPTY: AiMetrics = {
  days: 7,
  sessions: { total: 0, active: 0, ended: 0, abandoned: 0, resumed: 0, learners: 0, avgTurns: null },
  replies: {
    done: 0,
    failed: 0,
    cancelled: 0,
    errorRate: null,
    latencyMs: { avg: null, p50: null, p95: null },
    ttftMs: { avg: null, p50: null, p95: null },
    tokensIn: 0,
    tokensOut: 0,
    avgTokensPerSecond: null,
  },
  corrections: { done: 0, failed: 0, pending: 0, failRate: null },
  feedbacks: { ok: 0, insufficient: 0, failed: 0, failRate: null },
  hints: { calls: 0, ok: 0, invalid: 0, error: 0, limited: 0, failRate: null, latencyMs: { avg: null, p50: null, p95: null } },
  memory: { calls: 0, ok: 0, invalid: 0, error: 0, limited: 0, failRate: null, latencyMs: { avg: null, p50: null, p95: null } },
  models: [],
  promptVersions: [],
  quota: { sessionsToday: 0, perUserDailyLimit: 20, usersAtLimitToday: 0, llmCallsToday: [] },
};

describe("AiPage", () => {
  beforeEach(() => {
    ai.mockReset().mockResolvedValue(METRICS);
  });

  it("hiện lời đáp, độ trễ p50/p95, TTFT, token và tốc độ sinh", async () => {
    render(<AiPage />);

    const grid = await screen.findByLabelText("Lời đáp của gia sư");
    expect(grid).toHaveTextContent("900");
    expect(grid).toHaveTextContent("12 lượt bị ngắt");
    expect(grid).toHaveTextContent("0,7%");
    expect(grid).toHaveTextContent("6 lượt gia sư không đáp được");
    expect(grid).toHaveTextContent("1,45 giây");
    expect(grid).toHaveTextContent("p50 1,2 giây · p95 3,1 giây");
    expect(grid).toHaveTextContent("800 ms");
    expect(grid).toHaveTextContent("p50 700 ms · p95 1,5 giây");
    expect(grid).toHaveTextContent("540.000 vào");
    expect(grid).toHaveTextContent("26.000 ra");
    expect(grid).toHaveTextContent("28,4 token/giây");
    expect(ai).toHaveBeenCalledWith(7);
  });

  it("hiện buổi luyện, việc trả JSON, mô hình (kể cả mô hình dự phòng) và phiên bản lời dặn", async () => {
    render(<AiPage />);

    await screen.findByLabelText("Lời đáp của gia sư");
    expect(screen.getByText("Là tiếp tục buổi cũ").nextElementSibling).toHaveTextContent("9");
    expect(screen.getByText("Số người học").nextElementSibling).toHaveTextContent("34");
    expect(screen.getByText("Kiểm lỗi: hỏng").nextElementSibling).toHaveTextContent("4 (0,5%)");
    expect(screen.getByText("Nhận xét: hỏng").nextElementSibling).toHaveTextContent("1 (1,2%)");
    expect(screen.getAllByText("gemini-3.5-flash-lite", { selector: "td" })).toHaveLength(2);   // trong bảng mô hình và bảng hạn mức
    expect(screen.getAllByText("gemini-3.1-flash-lite", { selector: "td" })).toHaveLength(2);
    expect(screen.getAllByText("API miễn phí (Gemini)", { selector: "td" })).toHaveLength(2);
    expect(screen.getByText("tutor.v1")).toBeInTheDocument();
  });

  it("gợi ý và bộ nhớ: số lượt gọi, sai định dạng / lỗi kèm tỉ lệ, số lần hết lượt dùng AI và độ trễ", async () => {
    render(<AiPage />);

    const card = await screen.findByLabelText("Gợi ý và bộ nhớ");
    expect(within(card).getByText("Gợi ý: lượt gọi mô hình").nextElementSibling).toHaveTextContent("240");
    expect(within(card).getByText("Gợi ý: sai định dạng / lỗi").nextElementSibling).toHaveTextContent("7 / 5 (5%)");
    expect(within(card).getByText("Gợi ý: hết lượt dùng AI của buổi").nextElementSibling).toHaveTextContent("31");
    expect(within(card).getByText("Gợi ý: độ trễ (TB · p95)").nextElementSibling).toHaveTextContent("900 ms · 2,1 giây");
    expect(within(card).getByText("Bộ nhớ: lượt gọi mô hình").nextElementSibling).toHaveTextContent("80");
    expect(within(card).getByText("Bộ nhớ: sai định dạng / lỗi").nextElementSibling).toHaveTextContent("3 / 1 (5%)");
    expect(within(card).getByText("Bộ nhớ: độ trễ (TB · p95)").nextElementSibling).toHaveTextContent("1,5 giây · 2,6 giây");
  });

  it("gợi ý và bộ nhớ chưa có lượt nào: tỉ lệ và độ trễ hiện dấu gạch, không phải 0 hay NaN", async () => {
    ai.mockResolvedValue(EMPTY);
    render(<AiPage />);

    const card = await screen.findByLabelText("Gợi ý và bộ nhớ");
    expect(card.textContent).not.toContain("NaN");
    expect(within(card).getByText("Gợi ý: sai định dạng / lỗi").nextElementSibling).toHaveTextContent("0 / 0 (-)");
    expect(within(card).getByText("Gợi ý: độ trễ (TB · p95)").nextElementSibling).toHaveTextContent("- · -");
  });

  it("hạn mức hôm nay: số buổi, người hết hạn mức, tỉ lệ dùng ngân sách; dòng từ 80% ngân sách được đánh dấu cảnh báo", async () => {
    render(<AiPage />);

    const quota = await screen.findByLabelText("Hạn mức hôm nay");
    expect(quota).toHaveTextContent("42");
    expect(quota).toHaveTextContent("20 buổi");
    const rows = within(quota).getAllByRole("row").slice(1);
    expect(rows[0]).toHaveTextContent("gemini-3.5-flash-lite");
    expect(rows[0]).toHaveTextContent("84,4%");
    expect(rows[0]).toHaveClass("row-warn");
    expect(rows[1]).toHaveTextContent("2,7%");
    expect(rows[1]).not.toHaveClass("row-warn");
  });

  it("chưa có dữ liệu: số không đọc được hiện là dấu gạch chứ không phải 0, bảng trống có lời giải thích", async () => {
    ai.mockResolvedValue(EMPTY);
    render(<AiPage />);

    const grid = await screen.findByLabelText("Lời đáp của gia sư");
    expect(grid.textContent).not.toContain("NaN");
    expect(within(grid).getAllByText("-").length).toBeGreaterThanOrEqual(3);
    expect(screen.getByText("Số lượt nói trung bình (buổi đã đóng)").nextElementSibling).toHaveTextContent("-");
    expect(screen.getAllByText("Chưa có lời đáp nào trong khoảng này.")).toHaveLength(2);
    expect(screen.getByText("Chưa có lượt gọi mô hình thật nào hôm nay.")).toBeInTheDocument();
  });

  it("đổi khoảng thời gian thì tải lại với số ngày mới", async () => {
    const user = userEvent.setup();
    render(<AiPage />);
    await screen.findByLabelText("Lời đáp của gia sư");

    await user.selectOptions(screen.getByLabelText("Khoảng thời gian"), "30");

    await waitFor(() => expect(ai).toHaveBeenLastCalledWith(30));
  });

  it("tỉ lệ lỗi được tô màu theo mức: dưới 2% bình thường, từ 2% cảnh báo, từ 10% báo đỏ", async () => {
    ai.mockResolvedValue({ ...METRICS, replies: { ...METRICS.replies, errorRate: 0.05 } });
    const { unmount } = render(<AiPage />);
    expect((await screen.findByText("5%")).closest(".stat-card")).toHaveClass("stat-warn");
    unmount();

    ai.mockResolvedValue({ ...METRICS, replies: { ...METRICS.replies, errorRate: 0.2 } });
    const second = render(<AiPage />);
    expect((await screen.findByText("20%")).closest(".stat-card")).toHaveClass("stat-bad");
    second.unmount();

    ai.mockResolvedValue(METRICS);
    render(<AiPage />);
    expect((await screen.findByText("0,7%")).closest(".stat-card")).toHaveClass("stat-good");
  });

  it("lỗi tải thì báo lỗi kèm nút thử lại, thử lại được", async () => {
    const user = userEvent.setup();
    ai.mockRejectedValueOnce(new ApiError(500, "INTERNAL_ERROR", "Máy chủ lỗi"));
    render(<AiPage />);

    expect(await screen.findByRole("alert")).toHaveTextContent("Máy chủ lỗi");
    await user.click(screen.getByRole("button", { name: "Thử lại" }));

    expect(await screen.findByLabelText("Lời đáp của gia sư")).toBeInTheDocument();
  });
});
