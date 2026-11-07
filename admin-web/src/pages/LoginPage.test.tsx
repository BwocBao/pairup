import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import LoginPage from "./LoginPage";

const login = vi.fn();
vi.mock("../auth/AuthContext", () => ({ useAuth: () => ({ login }) }));

describe("LoginPage", () => {
  beforeEach(() => {
    login.mockReset();
  });

  it("gửi email đã bỏ khoảng trắng thừa và mật khẩu nguyên văn", async () => {
    login.mockResolvedValue(undefined);
    render(<LoginPage />);

    await userEvent.type(screen.getByLabelText("Email"), "  admin@pairup.test ");
    await userEvent.type(screen.getByLabelText("Mật khẩu"), "Admin 1234");
    await userEvent.click(screen.getByRole("button", { name: "Đăng nhập" }));

    expect(login).toHaveBeenCalledWith("admin@pairup.test", "Admin 1234");
  });

  it("hiện đúng thông điệp lỗi của backend và cho thử lại", async () => {
    login.mockImplementation(() => Promise.reject(new Error("Email hoặc mật khẩu không đúng")));
    render(<LoginPage />);

    await userEvent.type(screen.getByLabelText("Email"), "a@b.c");
    await userEvent.type(screen.getByLabelText("Mật khẩu"), "sai");
    await userEvent.click(screen.getByRole("button", { name: "Đăng nhập" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Email hoặc mật khẩu không đúng");
    await waitFor(() => expect(screen.getByRole("button", { name: "Đăng nhập" })).toBeEnabled());
  });

  it("khóa nút trong lúc đang đăng nhập để không gửi hai lần", async () => {
    let finish: () => void = () => {};
    login.mockReturnValue(new Promise<void>((resolve) => (finish = resolve)));
    render(<LoginPage />);

    await userEvent.type(screen.getByLabelText("Email"), "a@b.c");
    await userEvent.type(screen.getByLabelText("Mật khẩu"), "x");
    await userEvent.click(screen.getByRole("button", { name: "Đăng nhập" }));

    expect(screen.getByRole("button", { name: "Đang đăng nhập..." })).toBeDisabled();
    finish();
  });

  it("ô mật khẩu che ký tự, ô email đúng kiểu để trình duyệt gợi ý và kiểm tra", () => {
    render(<LoginPage />);

    expect(screen.getByLabelText("Mật khẩu")).toHaveAttribute("type", "password");
    expect(screen.getByLabelText("Email")).toHaveAttribute("type", "email");
  });
});
