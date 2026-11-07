import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import App from "./App";

let auth: { status: string; admin: unknown; login: () => void; logout: () => void };
vi.mock("./auth/AuthContext", () => ({ useAuth: () => auth }));
// Các trang có test riêng; ở đây chỉ kiểm tra việc chọn trang theo trạng thái đăng nhập và định tuyến.
vi.mock("./pages/DashboardPage", () => ({ default: () => <h1>TRANG-TỔNG-QUAN</h1> }));
vi.mock("./pages/UsersPage", () => ({ default: () => <h1>TRANG-NGƯỜI-DÙNG</h1> }));
vi.mock("./pages/UserDetailPage", () => ({ default: () => <h1>TRANG-CHI-TIẾT-NGƯỜI-DÙNG</h1> }));
vi.mock("./pages/ReportsPage", () => ({ default: () => <h1>TRANG-BÁO-CÁO</h1> }));
vi.mock("./pages/ReportDetailPage", () => ({ default: () => <h1>TRANG-CHI-TIẾT-BÁO-CÁO</h1> }));
vi.mock("./pages/SessionsPage", () => ({ default: () => <h1>TRANG-PHIÊN</h1> }));
vi.mock("./pages/LogsPage", () => ({ default: () => <h1>TRANG-NHẬT-KÝ</h1> }));
vi.mock("./pages/FeedbackPage", () => ({ default: () => <h1>TRANG-GÓP-Ý</h1> }));
vi.mock("./pages/SystemPage", () => ({ default: () => <h1>TRANG-HỆ-THỐNG</h1> }));

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  );
}

describe("App", () => {
  beforeEach(() => {
    auth = { status: "authenticated", admin: { id: 1, email: "admin@pairup.test", displayName: "Quản trị viên" }, login: vi.fn(), logout: vi.fn() };
  });

  it("đang kiểm tra phiên: chưa hiện trang quản trị cũng chưa hiện biểu mẫu đăng nhập", () => {
    auth.status = "loading";
    renderAt("/users");

    expect(screen.getByRole("status")).toHaveTextContent("Đang kiểm tra phiên đăng nhập");
    expect(screen.queryByText("TRANG-NGƯỜI-DÙNG")).not.toBeInTheDocument();
    expect(screen.queryByLabelText("Mật khẩu")).not.toBeInTheDocument();
  });

  it("chưa đăng nhập: mọi đường dẫn đều chỉ hiện trang đăng nhập, không lộ trang quản trị", () => {
    auth.status = "anonymous";
    renderAt("/reports/12");

    expect(screen.getByLabelText("Mật khẩu")).toBeInTheDocument();
    expect(screen.queryByText("TRANG-CHI-TIẾT-BÁO-CÁO")).not.toBeInTheDocument();
    expect(screen.queryByRole("navigation")).not.toBeInTheDocument();
  });

  it("đã đăng nhập: có thanh điều hướng, tên admin và định tuyến đúng từng trang", () => {
    renderAt("/users");

    expect(screen.getByText("TRANG-NGƯỜI-DÙNG")).toBeInTheDocument();
    expect(screen.getByRole("navigation", { name: "Điều hướng chính" })).toBeInTheDocument();
    expect(screen.getByText("Quản trị viên")).toBeInTheDocument();
    for (const name of ["Tổng quan", "Người dùng", "Báo cáo", "Phiên", "Nhật ký", "Góp ý", "Hệ thống"]) {
      expect(screen.getByRole("link", { name })).toBeInTheDocument();
    }
  });

  it.each([
    ["/", "TRANG-TỔNG-QUAN"],
    ["/users/42", "TRANG-CHI-TIẾT-NGƯỜI-DÙNG"],
    ["/reports", "TRANG-BÁO-CÁO"],
    ["/reports/12", "TRANG-CHI-TIẾT-BÁO-CÁO"],
    ["/sessions", "TRANG-PHIÊN"],
    ["/logs", "TRANG-NHẬT-KÝ"],
    ["/feedback", "TRANG-GÓP-Ý"],
    ["/system", "TRANG-HỆ-THỐNG"],
    ["/duong-dan-la", "TRANG-TỔNG-QUAN"],
  ])("đường dẫn %s hiện %s", (path, heading) => {
    renderAt(path);

    expect(screen.getByRole("heading", { name: heading })).toBeInTheDocument();
  });
});
