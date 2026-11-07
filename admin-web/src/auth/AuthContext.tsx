import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import { api } from "../api/client";
import type { AdminProfile, AdminSession } from "../api/types";

type Status = "loading" | "anonymous" | "authenticated";

interface AuthValue {
  status: Status;
  admin: AdminProfile | null;
  login: (email: string, password: string) => Promise<void>;
  logout: () => Promise<void>;
}

const AuthContext = createContext<AuthValue | null>(null);

/**
 * Giữ trạng thái đăng nhập của admin. Lúc mở trang thử lấy lại phiên bằng cookie refresh (không có thì hiện trang đăng nhập).
 * Khi phiên hết hạn giữa chừng (làm mới thất bại), ApiClient báo null và ta quay về trang đăng nhập.
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<Status>("loading");
  const [admin, setAdmin] = useState<AdminProfile | null>(null);

  useEffect(() => {
    api.onSessionChange((session: AdminSession | null) => {
      setAdmin(session ? session.admin : null);
      setStatus(session ? "authenticated" : "anonymous");
    });
    void api.restore().then((session) => {
      if (session === null) {
        setStatus("anonymous");
      }
    });
  }, []);

  const login = useCallback(async (email: string, password: string) => {
    await api.login(email, password);
  }, []);

  const logout = useCallback(async () => {
    await api.logout();
  }, []);

  const value = useMemo(() => ({ status, admin, login, logout }), [status, admin, login, logout]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthValue {
  const ctx = useContext(AuthContext);
  if (ctx === null) {
    throw new Error("useAuth phải nằm trong AuthProvider");
  }
  return ctx;
}
