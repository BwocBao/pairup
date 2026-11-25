import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../api/client";
import type { ReportSummary } from "../api/types";
import ReportsPage from "./ReportsPage";

const list = vi.fn();
const retriageFailed = vi.fn();
vi.mock("../api/endpoints", () => ({
  reportsApi: { list: (...a: unknown[]) => list(...a), retriageFailed: () => retriageFailed() },
}));

function row(id: number, over: Partial<ReportSummary> = {}): ReportSummary {
  return {
    id,
    status: "PENDING",
    reason: "INSULT",
    description: null,
    createdAt: "2026-11-06T14:30:00Z",
    targetType: "CONVERSATION",
    targetId: "7",
    reporter: { id: 1, email: "a@test.com", displayName: "An", status: "ACTIVE" },
    reported: { id: 2, email: "b@test.com", displayName: "Bình", status: "ACTIVE" },
    distinctReporters: 1,
    aiStatus: "NONE",
    aiLabel: null,
    aiScore: null,
    aiReason: null,
    handledById: null,
    handledByName: null,
    handledAt: null,
    ...over,
  };
}

function renderPage() {
  return render(
    <MemoryRouter>
      <ReportsPage />
    </MemoryRouter>,
  );
}

describe("ReportsPage", () => {
  beforeEach(() => {
    list.mockReset().mockResolvedValue({
      items: [row(1), row(2, { aiStatus: "FAILED" }), row(3, { aiStatus: "PENDING" }), row(4, { aiStatus: "DONE", aiLabel: "TOXIC", aiScore: 0.973 })],
      page: 0,
      hasMore: false,
      total: 4,
    });
    retriageFailed.mockReset();
  });

  it("cột Điểm AI: điểm làm tròn 2 chữ số, 'Chấm lỗi' cho báo cáo lỗi, 'Đang chấm' cho báo cáo đang chờ, dấu gạch khi chưa có", async () => {
    renderPage();

    await screen.findByText("#4");
    const cells = Array.from(document.querySelectorAll("tbody tr")).map((tr) => tr.querySelectorAll("td")[4].textContent);
    expect(cells).toEqual(["-", "Chấm lỗi", "Đang chấm", "0.97"]);
  });

  it("Chấm lại báo cáo lỗi: gọi API, báo số báo cáo đã xếp lại và số việc đã dọn ở hàng thư chết, rồi tải lại danh sách", async () => {
    retriageFailed.mockResolvedValue({ requeued: 2, deadLettersPurged: 3 });
    renderPage();
    await screen.findByText("#4");

    await userEvent.click(screen.getByRole("button", { name: "Chấm lại báo cáo lỗi" }));

    expect(await screen.findByRole("status")).toHaveTextContent("Đã xếp lại 2 báo cáo để chấm điểm, đã dọn 3 việc ở hàng thư chết");
    await waitFor(() => expect(list).toHaveBeenCalledTimes(2));
    expect(screen.getByRole("button", { name: "Chấm lại báo cáo lỗi" })).toBeEnabled();
  });

  it("không có báo cáo lỗi nào: nói rõ; không hỏi được RabbitMQ (số dọn là null): không nêu số dọn", async () => {
    retriageFailed.mockResolvedValueOnce({ requeued: 0, deadLettersPurged: 0 }).mockResolvedValueOnce({ requeued: 1, deadLettersPurged: null });
    renderPage();
    await screen.findByText("#4");

    await userEvent.click(screen.getByRole("button", { name: "Chấm lại báo cáo lỗi" }));
    expect(await screen.findByText("Không có báo cáo lỗi nào cần chấm lại.")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Chấm lại báo cáo lỗi" }));
    await waitFor(() => expect(screen.getByRole("status")).toHaveTextContent("Đã xếp lại 1 báo cáo"));
    expect(screen.getByRole("status")).not.toHaveTextContent("hàng thư chết");
  });

  it("bấm vào bất kỳ ô nào của hàng (kể cả tên) đều mở chi tiết báo cáo đó", async () => {
    render(
      <MemoryRouter>
        <Routes>
          <Route path="/" element={<ReportsPage />} />
          <Route path="/reports/:id" element={<div>trang chi tiết</div>} />
        </Routes>
      </MemoryRouter>,
    );
    await screen.findByText("#4");

    await userEvent.click(screen.getAllByText("Bình")[0]);

    expect(screen.getByText("trang chi tiết")).toBeInTheDocument();
  });

  it("ml-service đang tắt: hiện lỗi của backend, không báo thành công", async () => {
    retriageFailed.mockRejectedValue(new ApiError(409, "ML_DISABLED", "Bộ chấm điểm độc hại (ml-service) đang tắt"));
    renderPage();
    await screen.findByText("#4");

    await userEvent.click(screen.getByRole("button", { name: "Chấm lại báo cáo lỗi" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("ml-service");
    expect(screen.queryByText(/Đã xếp lại/)).not.toBeInTheDocument();
  });
});
