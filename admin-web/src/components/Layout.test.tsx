import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import Layout from "./Layout";

vi.mock("../auth/AuthContext", () => ({
  useAuth: () => ({ admin: { email: "admin@test.com", displayName: "Quản trị viên" }, logout: vi.fn() }),
}));

describe("Layout", () => {
  afterEach(() => {
    localStorage.clear();
    delete document.documentElement.dataset.theme;
  });

  it("công tắc giao diện tối: gạt qua lại thì đổi giao diện và nhớ lựa chọn", async () => {
    localStorage.setItem("pairup-admin-theme", "light");
    render(
      <MemoryRouter>
        <Layout />
      </MemoryRouter>,
    );
    const toggle = screen.getByRole("switch", { name: "Giao diện tối" });
    expect(toggle).toHaveAttribute("aria-checked", "false");

    await userEvent.click(toggle);

    expect(toggle).toHaveAttribute("aria-checked", "true");
    expect(document.documentElement.dataset.theme).toBe("dark");
    expect(localStorage.getItem("pairup-admin-theme")).toBe("dark");

    await userEvent.click(toggle);

    expect(toggle).toHaveAttribute("aria-checked", "false");
    expect(document.documentElement.dataset.theme).toBe("light");
  });
});
