import { act, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import SystemPage from "./SystemPage";

const system = vi.fn();
vi.mock("../api/endpoints", () => ({ metricsApi: { system: () => system() } }));

const HEALTHY = {
  uptimeSeconds: 93_784, // 26 giờ 3 phút
  memory: { heapUsedMb: 312, heapMaxMb: 1024 },
  processCpu: 0.04,
  systemCpu: 0.125,
  liveThreads: 64,
  database: { ok: true, pingMillis: 2, poolActive: 1, poolIdle: 9, poolMax: 10 },
  redis: { ok: true, pingMillis: 1 },
  realtime: { connections: 42, onlineUsers: 35 },
  http: { requests: 15230, serverErrors: 0, avgMillis: 18.4, maxMillis: 412 },
  queues: [
    { name: "ai.chat", waiting: 0, deadLetters: 0 },
    { name: "ai.correction", waiting: 3, deadLetters: 0 },
    { name: "ai.feedback", waiting: 0, deadLetters: 0 },
    { name: "ai.memory", waiting: 0, deadLetters: 0 },
    { name: "report.triage", waiting: 1, deadLetters: 2 },
  ],
};

describe("SystemPage", () => {
  beforeEach(() => {
    system.mockReset().mockResolvedValue(HEALTHY);
  });
  afterEach(() => {
    vi.useRealTimers();
  });

  it("hiện thời gian chạy, bộ nhớ, CPU, PostgreSQL, Redis, WebSocket và yêu cầu HTTP", async () => {
    render(<SystemPage />);

    const grid = await screen.findByLabelText("Sức khỏe hệ thống");
    expect(grid).toHaveTextContent("26 giờ 3 phút");
    expect(grid).toHaveTextContent("312 MB");
    expect(grid).toHaveTextContent("Tối đa 1024 MB");
    expect(grid).toHaveTextContent("4%");
    expect(grid).toHaveTextContent("CPU cả máy: 12,5%");
    expect(grid).toHaveTextContent("Bể kết nối: 1 bận / 10");
    expect(grid).toHaveTextContent("Phản hồi 2 ms");
    expect(grid).toHaveTextContent("35 người đang online");
    expect(grid).toHaveTextContent("15230");
    expect(grid).toHaveTextContent("trung bình 18.4 ms");
    expect(grid.textContent?.match(/Hoạt động/g)).toHaveLength(2);
  });

  it("hàng đợi việc nền: tên dễ hiểu kèm tên kỹ thuật, số việc đang chờ, và số việc ở hàng thư chết nổi bật khi lớn hơn 0", async () => {
    render(<SystemPage />);

    const box = await screen.findByLabelText("Hàng đợi việc nền");
    expect(box).toHaveTextContent("Chấm điểm độc hại cho báo cáo");
    expect(box).toHaveTextContent("report.triage");
    const rows = box.querySelectorAll("tbody tr");
    expect(rows).toHaveLength(5);
    expect(rows[1]).toHaveTextContent("ai.correction");
    expect(rows[1].querySelectorAll("td")[1]).toHaveTextContent("3");
    expect(rows[4].querySelectorAll("td")[2].querySelector(".badge-bad")).toHaveTextContent("2");
    expect(rows[0].querySelector(".badge-bad")).toBeNull();
    expect(box).toHaveTextContent("Chấm lại báo cáo lỗi");
  });

  it("không hỏi được RabbitMQ (queues = null): báo rõ, các khối khác vẫn hiện; hàng chưa tạo hiện dấu gạch", async () => {
    system.mockResolvedValue({ ...HEALTHY, queues: null });
    const { unmount } = render(<SystemPage />);
    const box = await screen.findByLabelText("Hàng đợi việc nền");
    expect(box).toHaveTextContent("Không hỏi được RabbitMQ");
    expect(screen.getByLabelText("Sức khỏe hệ thống")).toHaveTextContent("26 giờ 3 phút");
    unmount();

    system.mockResolvedValue({ ...HEALTHY, queues: [{ name: "ai.chat", waiting: null, deadLetters: null }] });
    render(<SystemPage />);
    const table = await screen.findByLabelText("Hàng đợi việc nền");
    expect(table.querySelectorAll("tbody td")[1]).toHaveTextContent("-");
    expect(table.querySelectorAll("tbody td")[2]).toHaveTextContent("-");
  });

  it("PostgreSQL hoặc Redis không trả lời thì báo rõ, số không đọc được hiện là không có chứ không phải 0", async () => {
    system.mockResolvedValue({
      ...HEALTHY,
      processCpu: null,
      systemCpu: null,
      memory: { heapUsedMb: 100, heapMaxMb: null },
      database: { ok: false, pingMillis: null, poolActive: null, poolIdle: null, poolMax: null },
      redis: { ok: false, pingMillis: null },
      http: { requests: 0, serverErrors: 0, avgMillis: null, maxMillis: null },
    });
    render(<SystemPage />);

    const grid = await screen.findByLabelText("Sức khỏe hệ thống");
    expect(grid.textContent?.match(/Không trả lời/g)).toHaveLength(2);
    expect(grid).toHaveTextContent("Không đặt mức tối đa");
    expect(grid).toHaveTextContent("CPU cả máy: -");
    expect(grid).not.toHaveTextContent("Bể kết nối");
    expect(grid).not.toHaveTextContent("trung bình");
  });

  it("có lỗi 5xx thì ô yêu cầu HTTP được tô cảnh báo; heap gần đầy cũng vậy", async () => {
    system.mockResolvedValue({ ...HEALTHY, memory: { heapUsedMb: 950, heapMaxMb: 1024 }, http: { ...HEALTHY.http, serverErrors: 3 } });
    render(<SystemPage />);

    const grid = await screen.findByLabelText("Sức khỏe hệ thống");
    expect(grid).toHaveTextContent("Lỗi 5xx: 3");
    expect(grid.querySelectorAll(".stat-warn")).toHaveLength(2);
  });

  it("lỗi tải thì hiện thông báo và nút thử lại gọi lại API", async () => {
    system.mockReset().mockRejectedValueOnce(new Error("Máy chủ không phản hồi")).mockResolvedValue(HEALTHY);
    render(<SystemPage />);

    expect(await screen.findByText("Máy chủ không phản hồi")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));

    expect(await screen.findByLabelText("Sức khỏe hệ thống")).toBeInTheDocument();
    expect(system).toHaveBeenCalledTimes(2);
  });

  it("tự làm mới sau 15 giây", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    render(<SystemPage />);
    await screen.findByLabelText("Sức khỏe hệ thống");
    expect(system).toHaveBeenCalledTimes(1);

    await act(async () => {
      await vi.advanceTimersByTimeAsync(15_000);
    });

    expect(system).toHaveBeenCalledTimes(2);
  });
});
