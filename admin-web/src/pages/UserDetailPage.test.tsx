import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { UserDetail } from "../api/types";
import UserDetailPage from "./UserDetailPage";

const detail = vi.fn();
const ban = vi.fn();
const unban = vi.fn();
const sessions = vi.fn();
vi.mock("../api/endpoints", () => ({
  usersApi: { detail: (id: number) => detail(id), ban: (...a: unknown[]) => ban(...a), unban: (...a: unknown[]) => unban(...a) },
  sessionsApi: { list: (p: unknown) => sessions(p) },
}));

function userDetail(over: { status?: "ACTIVE" | "BANNED"; role?: "USER" | "ADMIN"; ban?: UserDetail["ban"] } = {}): UserDetail {
  return {
    user: {
      id: 42,
      email: "an@test.com",
      displayName: "Nguyễn An",
      avatarUrl: null,
      level: "B1",
      role: over.role ?? "USER",
      status: over.status ?? "ACTIVE",
      emailVerified: true,
      createdAt: "2026-10-20T08:15:00Z",
      lastLoginAt: "2026-11-06T14:00:00Z",
    },
    goals: ["TRAVEL"],
    dailyGoalMinutes: 10,
    streakCurrent: 3,
    streakBest: 7,
    levelChangedAt: null,
    stats: { totalSeconds: 3725, matchSessions: 4, friends: 2, reportsReceived: 3, distinctReporters: 2, reportsSent: 1 },
    devices: [{ familyId: "f1", deviceName: "Pixel 9", deviceInfo: "okhttp/4.12.0", ip: "203.0.113.7", lastActiveAt: "2026-11-06T14:00:00Z", active: true }],
    ban: over.ban ?? null,
  };
}

function renderPage() {
  return render(
    <MemoryRouter initialEntries={["/users/42"]}>
      <Routes>
        <Route path="/users/:id" element={<UserDetailPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

function dialogButton(name: string): HTMLElement {
  const found = Array.from(screen.getByRole("dialog").querySelectorAll("button")).find((b) => b.textContent === name);
  if (!found) {
    throw new Error(name);
  }
  return found;
}

describe("UserDetailPage", () => {
  beforeEach(() => {
    detail.mockReset();
    ban.mockReset();
    unban.mockReset();
    sessions.mockReset().mockResolvedValue({ items: [], page: 0, hasMore: false, total: 0 });
  });

  it("hiện hồ sơ, số liệu (thời gian luyện đổi sang giờ phút, số người báo cáo khác nhau) và thiết bị", async () => {
    detail.mockResolvedValue(userDetail());
    renderPage();

    expect(await screen.findByRole("heading", { name: "Nguyễn An" })).toBeInTheDocument();
    expect(screen.getByText("1 giờ 2 phút")).toBeInTheDocument();
    expect(screen.getByText(/3 \(từ 2 người khác nhau\)/)).toBeInTheDocument();
    expect(screen.getByText("Pixel 9")).toBeInTheDocument();
    expect(screen.getByText("203.0.113.7")).toBeInTheDocument();
    expect(screen.getByText("Còn đăng nhập")).toBeInTheDocument();
    expect(sessions).toHaveBeenCalledWith({ userId: 42, limit: 10 });
  });

  it("khóa: mở hộp thoại, gửi lý do rồi tải lại chi tiết", async () => {
    detail.mockResolvedValueOnce(userDetail()).mockResolvedValueOnce(userDetail({ status: "BANNED" }));
    ban.mockResolvedValue({});
    renderPage();
    await userEvent.click(await screen.findByRole("button", { name: "Khóa tài khoản" }));

    await userEvent.type(screen.getByLabelText(/Lý do/), "Quấy rối");
    await userEvent.click(dialogButton("Khóa tài khoản"));

    await waitFor(() => expect(ban).toHaveBeenCalledWith(42, "Quấy rối"));
    expect(await screen.findByRole("button", { name: "Mở khóa" })).toBeInTheDocument();
  });

  it("đang bị khóa: hiện ai khóa, lúc nào, vì sao và nút Mở khóa (không có nút Khóa)", async () => {
    detail.mockResolvedValue(userDetail({ status: "BANNED", ban: { adminId: 1, adminName: "Quản trị viên", reason: "Spam liên tục", bannedAt: "2026-11-06T15:00:00Z" } }));
    unban.mockResolvedValue({});
    renderPage();

    await screen.findByRole("heading", { name: "Nguyễn An" });
    const alert = screen.getByRole("status");
    expect(alert).toHaveTextContent("Quản trị viên");
    expect(alert).toHaveTextContent("Spam liên tục");
    expect(screen.queryByRole("button", { name: "Khóa tài khoản" })).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Mở khóa" }));
    await userEvent.click(dialogButton("Mở khóa"));

    await waitFor(() => expect(unban).toHaveBeenCalledWith(42, ""));
  });

  it("tài khoản admin: nút Khóa bị vô hiệu hóa", async () => {
    detail.mockResolvedValue(userDetail({ role: "ADMIN" }));
    renderPage();

    expect(await screen.findByRole("button", { name: "Khóa tài khoản" })).toBeDisabled();
  });

  it("không tìm thấy người dùng: hiện lỗi của backend", async () => {
    detail.mockRejectedValue(new Error("Không tìm thấy người dùng"));
    renderPage();

    expect(await screen.findByRole("alert")).toHaveTextContent("Không tìm thấy người dùng");
  });
});
