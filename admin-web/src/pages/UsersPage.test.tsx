import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { UserSummary } from "../api/types";
import UsersPage from "./UsersPage";

const list = vi.fn();
vi.mock("../api/endpoints", () => ({ usersApi: { list: (p: unknown) => list(p) } }));

function user(id: number, over: Partial<UserSummary> = {}): UserSummary {
  return {
    id,
    email: `u${id}@test.com`,
    displayName: `Người ${id}`,
    avatarUrl: null,
    level: "B1",
    role: "USER",
    status: "ACTIVE",
    emailVerified: true,
    createdAt: "2026-11-01T00:00:00Z",
    lastLoginAt: null,
    ...over,
  };
}

function renderPage() {
  return render(
    <MemoryRouter>
      <UsersPage />
    </MemoryRouter>,
  );
}

describe("UsersPage", () => {
  beforeEach(() => {
    list.mockReset();
  });

  it("hiện danh sách với trạng thái, vai trò và liên kết sang chi tiết", async () => {
    list.mockResolvedValue({ items: [user(2, { status: "BANNED" }), user(1, { role: "ADMIN" })], hasMore: false });
    renderPage();

    const rows = await screen.findAllByRole("row");
    expect(rows).toHaveLength(3);
    expect(within(rows[1]).getByText("Bị khóa")).toBeInTheDocument();
    expect(within(rows[2]).getByText("Admin")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Người 2" })).toHaveAttribute("href", "/users/2");
    expect(list).toHaveBeenCalledWith(expect.objectContaining({ q: "", status: "", role: "", limit: 20 }));
  });

  it("đổi bộ lọc trạng thái thì tải lại từ đầu với bộ lọc đó", async () => {
    list.mockResolvedValue({ items: [user(1)], hasMore: false });
    renderPage();
    await screen.findByText("Người 1");

    await userEvent.selectOptions(screen.getByLabelText("Trạng thái"), "BANNED");

    await waitFor(() => expect(list).toHaveBeenLastCalledWith(expect.objectContaining({ status: "BANNED", before: undefined })));
  });

  it("tìm kiếm chờ ngừng gõ rồi mới gọi API, và gọi với từ khóa đã bỏ khoảng trắng", async () => {
    list.mockResolvedValue({ items: [], hasMore: false });
    renderPage();
    await screen.findByText("Không có người dùng nào khớp.");
    list.mockClear();

    await userEvent.type(screen.getByLabelText("Tìm người dùng"), " an ");

    expect(list).not.toHaveBeenCalled();
    await waitFor(() => expect(list).toHaveBeenCalledWith(expect.objectContaining({ q: "an" })), { timeout: 2000 });
    expect(list).toHaveBeenCalledTimes(1);
  });

  it("Tải thêm nối tiếp bằng mã của người cuối và ẩn nút khi hết", async () => {
    list
      .mockResolvedValueOnce({ items: [user(5), user(4)], hasMore: true })
      .mockResolvedValueOnce({ items: [user(3)], hasMore: false });
    renderPage();
    await screen.findByText("Người 4");

    await userEvent.click(screen.getByRole("button", { name: "Tải thêm" }));

    expect(await screen.findByText("Người 3")).toBeInTheDocument();
    expect(list).toHaveBeenLastCalledWith(expect.objectContaining({ before: 4 }));
    expect(screen.getByText("Người 5")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Tải thêm" })).not.toBeInTheDocument();
  });

  it("lỗi từ backend hiện thông báo và có nút Thử lại gọi lại API", async () => {
    list.mockRejectedValueOnce(new Error("Không kết nối được máy chủ")).mockResolvedValueOnce({ items: [user(1)], hasMore: false });
    renderPage();

    expect(await screen.findByRole("alert")).toHaveTextContent("Không kết nối được máy chủ");
    await userEvent.click(screen.getByRole("button", { name: "Thử lại" }));

    expect(await screen.findByText("Người 1")).toBeInTheDocument();
  });
});
