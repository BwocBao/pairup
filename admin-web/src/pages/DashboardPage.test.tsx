import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import DashboardPage from "./DashboardPage";

const overview = vi.fn();
const daily = vi.fn();
const matching = vi.fn();
const safety = vi.fn();
vi.mock("../api/endpoints", () => ({
  metricsApi: { overview: () => overview(), daily: (d: number) => daily(d), matching: (d: number) => matching(d), safety: (d: number) => safety(d) },
}));
// Biểu đồ cần kích thước thật của trình duyệt; trong jsdom thay bằng khung rỗng để chỉ kiểm tra dữ liệu và chữ.
vi.mock("recharts", () => {
  const Box = ({ children }: { children?: React.ReactNode }) => <div>{children}</div>;
  return { ResponsiveContainer: Box, LineChart: Box, BarChart: Box, ComposedChart: Box, Line: Box, Bar: Box, XAxis: Box, YAxis: Box, CartesianGrid: Box, Tooltip: Box, Legend: Box };
});

describe("DashboardPage", () => {
  beforeEach(() => {
    overview.mockReset().mockResolvedValue({ onlineUsers: 12, activeSessions: 3, waitingUsers: 2, pendingReports: 5, totalUsers: 250, bannedUsers: 4 });
    daily.mockReset().mockResolvedValue({ days: [{ date: "2026-11-07", newUsers: 1, activeUsers: 2, sessionsHuman: 3, sessionsAi: 0, minutesHuman: 10, minutesAi: 0 }] });
    matching.mockReset().mockResolvedValue({
      days: 14,
      sessions: 120,
      endedSessions: 118,
      successRate: 0.625,
      nextRate: 0.3,
      disconnectRate: null,
      avgDurationSeconds: 185,
      positiveRatingRate: null,
      searches: 240,
      avgWaitSeconds: 12.4,
      p95WaitSeconds: 75,
      cancelRate: 0.175,
      byHour: Array.from({ length: 24 }, (_, hour) => ({
        hour,
        searches: hour === 20 ? 34 : 0,
        matched: hour === 20 ? 26 : 0,
        matchRate: hour === 20 ? 0.765 : null,
        avgWaitSeconds: hour === 20 ? 9.8 : null,
      })),
    });
    safety.mockReset().mockResolvedValue({
      days: 14,
      reportsByReason: { INSULT: 4, HARASSMENT: 2, SPAM: 7, OTHER: 1 },
      reportsByStatus: { PENDING: 5, RESOLVED: 6, IGNORED: 3 },
      bannedByDay: [{ date: "2026-11-07", count: 1 }],
      reportsByDay: [{ date: "2026-11-07", count: 3 }],
      ai: { done: 40, pending: 1, failed: 2, none: 5, toxicReports: 12, toxicReportRate: 0.3, scoredMessages: 380, toxicMessages: 25, toxicMessageRate: 0.066 },
    });
  });

  it("hiện số liệu tức thời và chất lượng ghép cặp; tỉ lệ chưa có mẫu hiện dấu gạch, thời lượng đổi sang phút", async () => {
    render(<DashboardPage />);

    expect(await screen.findByText("250")).toBeInTheDocument();
    const live = screen.getByLabelText("Số liệu tức thời");
    expect(live).toHaveTextContent("Đang online");
    expect(live).toHaveTextContent("12");
    expect(live).toHaveTextContent("Báo cáo chờ xử lý");
    expect(live).toHaveTextContent("5");

    expect(await screen.findByText("62,5%")).toBeInTheDocument();
    expect(screen.getByText("3 phút 5 giây")).toBeInTheDocument();
    expect(screen.getAllByText("-").length).toBeGreaterThanOrEqual(2);
  });

  it("hiện số liệu hàng đợi: lượt tìm, thời gian chờ ghép trung bình và p95 đổi sang giây hoặc phút, tỉ lệ hủy tìm", async () => {
    render(<DashboardPage />);

    expect(await screen.findByText("Lượt tìm bạn đã kết thúc")).toBeInTheDocument();
    expect(screen.getByText("240")).toBeInTheDocument();
    expect(screen.getByText("12 giây")).toBeInTheDocument();          // 12,4 giây làm tròn
    expect(screen.getByText("1 phút 15 giây")).toBeInTheDocument();    // p95 = 75 giây
    expect(screen.getByText("17,5%")).toBeInTheDocument();
  });

  it("chưa có lượt tìm nào: thời gian chờ và tỉ lệ hủy hiện dấu gạch, không hiện 0", async () => {
    matching.mockReset().mockResolvedValue({
      days: 14, sessions: 0, endedSessions: 0, successRate: null, nextRate: null, disconnectRate: null, avgDurationSeconds: null,
      positiveRatingRate: null, searches: 0, avgWaitSeconds: null, p95WaitSeconds: null, cancelRate: null,
      byHour: Array.from({ length: 24 }, (_, hour) => ({ hour, searches: 0, matched: 0, matchRate: null, avgWaitSeconds: null })),
    });
    render(<DashboardPage />);

    expect(await screen.findByText("Lượt tìm bạn đã kết thúc")).toBeInTheDocument();
    // 4 tỉ lệ ghép cặp + trung bình thời lượng + chờ trung bình + p95 + tỉ lệ hủy đều trống
    expect(screen.getAllByText("-").length).toBeGreaterThanOrEqual(8);
  });

  it("ghép cặp theo giờ: có biểu đồ 24 giờ kèm chú thích cách tính (tỉ lệ tìm được bạn khác tỉ lệ thành công)", async () => {
    render(<DashboardPage />);

    expect(await screen.findByText(/Ghép cặp theo giờ trong ngày/)).toBeInTheDocument();
    expect(screen.getByText(/Tỉ lệ tìm được bạn = lượt được ghép chia cho mọi lượt tìm/)).toBeInTheDocument();
    expect(screen.getByText(/Khác với "tỉ lệ thành công"/)).toBeInTheDocument();
  });

  it("chấm điểm tự động: số báo cáo đã chấm, tỉ lệ báo cáo và tỉ lệ TIN bị chấm độc hại, số báo cáo lỗi; có chú thích đây không phải tỉ lệ của toàn bộ chat", async () => {
    render(<DashboardPage />);

    const box = await screen.findByLabelText("Chấm điểm tự động");
    expect(box).toHaveTextContent("Báo cáo đã chấm xong");
    expect(box).toHaveTextContent("40");
    expect(box).toHaveTextContent("12 (30%)");
    expect(box).toHaveTextContent("380");
    expect(box).toHaveTextContent("25 (6,6%)");
    expect(box).toHaveTextContent("Chấm lỗi (cần chấm lại ở trang Báo cáo)");
    expect(screen.getByText(/không phải tỉ lệ độc hại của toàn bộ chat/)).toBeInTheDocument();
    expect(screen.getByText("Báo cáo theo ngày")).toBeInTheDocument();
  });

  it("chưa chấm báo cáo nào: các tỉ lệ hiện dấu gạch chứ không phải 0%", async () => {
    safety.mockReset().mockResolvedValue({
      days: 14,
      reportsByReason: { INSULT: 0, HARASSMENT: 0, SPAM: 0, OTHER: 0 },
      reportsByStatus: { PENDING: 0, RESOLVED: 0, IGNORED: 0 },
      bannedByDay: [],
      reportsByDay: [],
      ai: { done: 0, pending: 0, failed: 0, none: 0, toxicReports: 0, toxicReportRate: null, scoredMessages: 0, toxicMessages: 0, toxicMessageRate: null },
    });
    render(<DashboardPage />);

    const box = await screen.findByLabelText("Chấm điểm tự động");
    expect(box).toHaveTextContent("0 (-)");
    expect(box).not.toHaveTextContent("0%");
  });

  it("mặc định xem 14 ngày và gọi các API số liệu theo khoảng đó", async () => {
    render(<DashboardPage />);
    await screen.findByText("250");

    expect(daily).toHaveBeenCalledWith(14);
    expect(matching).toHaveBeenCalledWith(14);
    expect(safety).toHaveBeenCalledWith(14);
  });

  it("một khối lỗi không làm hỏng các khối còn lại", async () => {
    matching.mockReset().mockRejectedValue(new Error("Lỗi ghép cặp"));
    render(<DashboardPage />);

    expect(await screen.findByText("Lỗi ghép cặp")).toBeInTheDocument();
    expect(await screen.findByText("250")).toBeInTheDocument();
  });
});
