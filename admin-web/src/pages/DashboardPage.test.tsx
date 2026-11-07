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
  return { ResponsiveContainer: Box, LineChart: Box, BarChart: Box, Line: Box, Bar: Box, XAxis: Box, YAxis: Box, CartesianGrid: Box, Tooltip: Box, Legend: Box };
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
    });
    safety.mockReset().mockResolvedValue({
      days: 14,
      reportsByReason: { INSULT: 4, HARASSMENT: 2, SPAM: 7, OTHER: 1 },
      reportsByStatus: { PENDING: 5, RESOLVED: 6, IGNORED: 3 },
      bannedByDay: [{ date: "2026-11-07", count: 1 }],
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
