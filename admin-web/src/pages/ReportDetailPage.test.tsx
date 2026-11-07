import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../api/client";
import type { ReportDetail } from "../api/types";
import ReportDetailPage from "./ReportDetailPage";

const detail = vi.fn();
const resolve = vi.fn();
const ignore = vi.fn();
vi.mock("../api/endpoints", () => ({
  reportsApi: { detail: (id: number) => detail(id), resolve: (...a: unknown[]) => resolve(...a), ignore: (...a: unknown[]) => ignore(...a) },
}));

/** Một tin chữ bình thường (chưa sửa, chưa thu hồi); truyền {@code over} để đổi từng trường. */
function msg(over: Partial<ReportDetail["transcript"][number]> = {}): ReportDetail["transcript"][number] {
  return {
    id: 1,
    senderId: 2,
    role: "REPORTED",
    content: "tin xúc phạm",
    createdAt: "2026-11-06T14:00:00Z",
    type: "TEXT",
    imageUrl: null,
    editedAt: null,
    originalContent: null,
    deleted: false,
    ...over,
  };
}

function report(over: Partial<ReportDetail["report"]> = {}, transcript?: ReportDetail["transcript"]): ReportDetail {
  return {
    report: {
      id: 12,
      status: "PENDING",
      reason: "HARASSMENT",
      description: "Nhắn liên tục",
      createdAt: "2026-11-06T14:30:00Z",
      targetType: "CONVERSATION",
      targetId: "7",
      reporter: { id: 1, email: "a@test.com", displayName: "An", status: "ACTIVE" },
      reported: { id: 2, email: "b@test.com", displayName: "Bình", status: "ACTIVE" },
      distinctReporters: 3,
      aiStatus: "NONE",
      aiLabel: null,
      aiScore: null,
      aiReason: null,
      handledById: null,
      handledByName: null,
      handledAt: null,
      ...over,
    },
    session: null,
    conversationId: 7,
    transcript: transcript ?? [msg(), msg({ id: 2, senderId: 1, role: "REPORTER", content: "đừng nhắn nữa", createdAt: "2026-11-06T14:01:00Z" })],
    transcriptTruncated: false,
    related: [],
  };
}

function renderPage() {
  return render(
    <MemoryRouter initialEntries={["/reports/12"]}>
      <Routes>
        <Route path="/reports/:id" element={<ReportDetailPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe("ReportDetailPage", () => {
  beforeEach(() => {
    detail.mockReset();
    resolve.mockReset();
    ignore.mockReset();
  });

  it("hiện thông tin, đoạn chat có vai trò người gửi, và hai nút xử lý khi còn chờ", async () => {
    detail.mockResolvedValue(report());
    renderPage();

    expect(await screen.findByText("tin xúc phạm")).toBeInTheDocument();
    expect(screen.getByText("đừng nhắn nữa")).toBeInTheDocument();
    expect(screen.getByLabelText("Đoạn chat")).toHaveTextContent("Người bị báo cáo");
    expect(screen.getByRole("button", { name: "Xác nhận vi phạm" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Bỏ qua" })).toBeInTheDocument();
    expect(screen.getByText(/Chưa có gợi ý AI/)).toBeInTheDocument();
  });

  it("tin đã sửa hiện nhãn đã chỉnh sửa kèm BẢN GỐC; tin thu hồi mà còn nội dung hiện nhãn thu hồi và vẫn đọc được", async () => {
    detail.mockResolvedValue(
      report({}, [
        msg({ id: 1, content: "Have a nice day", editedAt: "2026-11-06T14:05:00Z", originalContent: "You are an idiot" }),
        msg({ id: 2, content: "Send me money", deleted: true }),
      ]),
    );
    renderPage();

    expect(await screen.findByText("Have a nice day")).toBeInTheDocument();
    expect(screen.getByText(/Đã chỉnh sửa/)).toBeInTheDocument();
    expect(screen.getByText(/Bản gốc trước khi sửa/)).toHaveTextContent("You are an idiot");
    expect(screen.getByText("Send me money")).toBeInTheDocument();
    expect(screen.getByText("Người gửi đã thu hồi")).toBeInTheDocument();
  });

  it("tin ảnh hiện ảnh có liên kết mở ảnh gốc; ảnh hoặc chữ đã bị xóa thật trước khi có báo cáo hiện dòng giải thích, không hiện ô trống", async () => {
    detail.mockResolvedValue(
      report({}, [
        msg({ id: 1, type: "IMAGE", content: "", imageUrl: "https://res.cloudinary.com/demo/chat/7/a.jpg" }),
        msg({ id: 2, type: "IMAGE", content: "", imageUrl: null, deleted: true }),
        msg({ id: 3, content: "", deleted: true }),
      ]),
    );
    renderPage();

    const image = await screen.findByAltText("Ảnh trong đoạn chat");
    expect(image).toHaveAttribute("src", "https://res.cloudinary.com/demo/chat/7/a.jpg");
    expect(image.closest("a")).toHaveAttribute("href", "https://res.cloudinary.com/demo/chat/7/a.jpg");
    expect(image.closest("a")).toHaveAttribute("rel", expect.stringContaining("noopener"));
    expect(screen.getByText(/Ảnh đã bị người gửi xóa trước khi có báo cáo/)).toBeInTheDocument();
    expect(screen.getByText(/Nội dung đã bị người gửi xóa trước khi có báo cáo/)).toBeInTheDocument();
    expect(screen.getAllByText("Người gửi đã thu hồi")).toHaveLength(2);
  });

  it("báo cáo đã xử lý: không còn nút xử lý, hiện ai xử lý", async () => {
    detail.mockResolvedValue(report({ status: "RESOLVED", handledByName: "Quản trị viên", handledAt: "2026-11-06T15:00:00Z" }));
    renderPage();

    await screen.findByText("tin xúc phạm");
    expect(screen.getByRole("status")).toHaveTextContent("Quản trị viên");
    expect(screen.queryByRole("button", { name: "Xác nhận vi phạm" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Bỏ qua" })).not.toBeInTheDocument();
  });

  it("xác nhận kèm khóa: gửi lý do (đã bỏ khoảng trắng) và banUser = true, rồi tải lại báo cáo", async () => {
    detail.mockResolvedValueOnce(report()).mockResolvedValueOnce(report({ status: "RESOLVED" }));
    resolve.mockResolvedValue({});
    renderPage();
    await userEvent.click(await screen.findByRole("button", { name: "Xác nhận vi phạm" }));

    await userEvent.type(screen.getByLabelText(/Lý do/), "  Chat xúc phạm ");
    await userEvent.click(screen.getByLabelText(/Khóa luôn tài khoản Bình/));
    await userEvent.click(within_dialog("Xác nhận vi phạm"));

    await waitFor(() => expect(resolve).toHaveBeenCalledWith(12, { reason: "Chat xúc phạm", banUser: true }));
    await waitFor(() => expect(detail).toHaveBeenCalledTimes(2));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });

  it("xác nhận không tích khóa: banUser = false", async () => {
    detail.mockResolvedValue(report());
    resolve.mockResolvedValue({});
    renderPage();
    await userEvent.click(await screen.findByRole("button", { name: "Xác nhận vi phạm" }));

    await userEvent.click(within_dialog("Xác nhận vi phạm"));

    await waitFor(() => expect(resolve).toHaveBeenCalledWith(12, { reason: "", banUser: false }));
  });

  it("lỗi từ backend (người bị báo cáo là admin) hiện trong hộp thoại và hộp không đóng", async () => {
    detail.mockResolvedValue(report());
    resolve.mockRejectedValue(new ApiError(409, "CANNOT_BAN_ADMIN", "Không khóa được tài khoản admin"));
    renderPage();
    await userEvent.click(await screen.findByRole("button", { name: "Xác nhận vi phạm" }));
    await userEvent.click(screen.getByLabelText(/Khóa luôn tài khoản/));

    await userEvent.click(within_dialog("Xác nhận vi phạm"));

    expect(await screen.findByRole("dialog")).toHaveTextContent("Không khóa được tài khoản admin");
    expect(detail).toHaveBeenCalledTimes(1);
  });

  it("bỏ qua: gọi ignore với lý do, không có ô khóa", async () => {
    detail.mockResolvedValue(report());
    ignore.mockResolvedValue({});
    renderPage();
    await userEvent.click(await screen.findByRole("button", { name: "Bỏ qua" }));

    expect(screen.queryByLabelText(/Khóa luôn/)).not.toBeInTheDocument();
    await userEvent.type(screen.getByLabelText(/Lý do/), "Không đủ căn cứ");
    await userEvent.click(within_dialog("Bỏ qua"));

    await waitFor(() => expect(ignore).toHaveBeenCalledWith(12, "Không đủ căn cứ"));
  });

  it("nút Hủy và phím Escape đóng hộp thoại mà không gọi API", async () => {
    detail.mockResolvedValue(report());
    renderPage();
    await userEvent.click(await screen.findByRole("button", { name: "Bỏ qua" }));
    await userEvent.click(screen.getByRole("button", { name: "Hủy" }));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Xác nhận vi phạm" }));
    await userEvent.keyboard("{Escape}");

    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(resolve).not.toHaveBeenCalled();
    expect(ignore).not.toHaveBeenCalled();
  });

  it("ô lý do giới hạn 500 ký tự đúng như backend", async () => {
    detail.mockResolvedValue(report());
    renderPage();
    await userEvent.click(await screen.findByRole("button", { name: "Bỏ qua" }));

    expect(screen.getByLabelText(/Lý do/)).toHaveAttribute("maxlength", "500");
  });
});

/** Nút xác nhận BÊN TRONG hộp thoại (trên trang cũng có nút cùng tên). */
function within_dialog(name: string): HTMLElement {
  const dialog = screen.getByRole("dialog");
  const button = Array.from(dialog.querySelectorAll("button")).find((b) => b.textContent === name);
  if (!button) {
    throw new Error(`Không thấy nút ${name} trong hộp thoại`);
  }
  return button;
}
