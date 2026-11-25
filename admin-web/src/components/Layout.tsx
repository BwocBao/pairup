import { useState } from "react";
import { NavLink, Outlet } from "react-router-dom";
import { useAuth } from "../auth/AuthContext";
import { currentTheme, saveTheme, type Theme } from "../theme";

const NAV: [string, string][] = [
  ["/", "Tổng quan"],
  ["/users", "Người dùng"],
  ["/reports", "Báo cáo"],
  ["/sessions", "Phiên"],
  ["/logs", "Nhật ký"],
  ["/feedback", "Góp ý"],
  ["/topics", "Chủ đề"],
  ["/scenarios", "Kịch bản AI"],
  ["/ai", "Gia sư AI"],
  ["/system", "Hệ thống"],
];

/** Khung chung: thanh bên điều hướng, tên admin và nút đăng xuất. */
export default function Layout() {
  const { admin, logout } = useAuth();
  const [theme, setTheme] = useState<Theme>(currentTheme);
  const toggleTheme = () => {
    const next: Theme = theme === "dark" ? "light" : "dark";
    saveTheme(next);
    setTheme(next);
  };
  return (
    <div className="shell">
      <aside className="sidebar">
        <div className="brand">PairUp Admin</div>
        <nav aria-label="Điều hướng chính">
          {NAV.map(([to, text]) => (
            <NavLink key={to} to={to} end={to === "/"} className={({ isActive }) => `nav-link${isActive ? " active" : ""}`}>
              {text}
            </NavLink>
          ))}
        </nav>
        <div className="sidebar-foot">
          <div className="admin-name" title={admin?.email}>
            {admin?.displayName}
          </div>
          <div className="muted small">{admin?.email}</div>
          <button type="button" role="switch" aria-checked={theme === "dark"} className="theme-switch" onClick={toggleTheme}>
            <span>Giao diện tối</span>
            <span className="switch-track" aria-hidden="true">
              <span className="switch-thumb" />
            </span>
          </button>
          <button className="btn btn-small" onClick={() => void logout()}>
            Đăng xuất
          </button>
        </div>
      </aside>
      <main className="content">
        <Outlet />
      </main>
    </div>
  );
}
