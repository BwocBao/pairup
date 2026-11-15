import type { AdminSession, ApiErrorBody } from "./types";

/** Địa chỉ backend. Để trống nghĩa là cùng địa chỉ đang mở trang (chạy sau nginx, /api được chuyển tiếp). */
export const API_BASE: string = (import.meta.env.VITE_API_BASE ?? "").replace(/\/$/, "");

/** Lỗi do backend trả (có mã nghiệp vụ như CANNOT_BAN_ADMIN) hoặc lỗi mạng (status = 0). */
export class ApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string,
  ) {
    super(message);
    this.name = "ApiError";
  }
}

type Listener = (session: AdminSession | null) => void;

/**
 * Máy khách gọi API admin.
 *
 * BẢO MẬT: access token CHỈ nằm trong biến của đối tượng này (bộ nhớ), không ghi vào localStorage hay sessionStorage, nên mã độc đọc storage không lấy được.
 * Refresh token nằm trong cookie HttpOnly mà trình duyệt tự gửi (credentials: "include"), JavaScript không đọc được. Tải lại trang thì mất access token và
 * được lấy lại bằng cookie qua {@link restore}.
 *
 * Gặp 401 ở một API thường: làm mới MỘT lần (nhiều yêu cầu cùng lúc dùng chung một lần làm mới) rồi gọi lại; làm mới thất bại thì coi như hết phiên.
 */
export class ApiClient {
  private accessToken: string | null = null;
  private refreshing: Promise<AdminSession | null> | null = null;
  private listener: Listener = () => {};

  constructor(private readonly base: string = API_BASE) {}

  /** Đăng ký nơi nhận thông báo khi phiên đổi (đăng nhập, làm mới, hết phiên). */
  onSessionChange(listener: Listener): void {
    this.listener = listener;
  }

  hasToken(): boolean {
    return this.accessToken !== null;
  }

  async login(email: string, password: string): Promise<AdminSession> {
    const session = await this.raw<AdminSession>("POST", "/api/admin/auth/login", { email, password, deviceName: "Web admin" }, null);
    this.setSession(session);
    return session;
  }

  /** Lấy lại phiên bằng cookie refresh (lúc mở trang). Không có phiên thì trả null, không ném lỗi. */
  async restore(): Promise<AdminSession | null> {
    return this.refresh();
  }

  async logout(): Promise<void> {
    try {
      await this.raw<void>("POST", "/api/admin/auth/logout", undefined, null);
    } catch {
      // Mạng lỗi cũng vẫn xóa phiên phía trình duyệt.
    }
    this.setSession(null);
  }

  get<T>(path: string, params?: Record<string, string | number | undefined | null>): Promise<T> {
    return this.request<T>("GET", path + query(params));
  }

  post<T>(path: string, body?: unknown): Promise<T> {
    return this.request<T>("POST", path, body);
  }

  put<T>(path: string, body?: unknown): Promise<T> {
    return this.request<T>("PUT", path, body);
  }

  private async request<T>(method: string, path: string, body?: unknown): Promise<T> {
    try {
      return await this.raw<T>(method, path, body, this.accessToken);
    } catch (e) {
      if (!(e instanceof ApiError) || e.status !== 401 || this.accessToken === null) {
        throw e;
      }
      const renewed = await this.refresh();
      if (renewed === null) {
        throw e;
      }
      return this.raw<T>(method, path, body, renewed.accessToken);
    }
  }

  /** Một lần làm mới dùng chung cho mọi yêu cầu đang chờ. */
  private refresh(): Promise<AdminSession | null> {
    if (this.refreshing === null) {
      this.refreshing = this.raw<AdminSession>("POST", "/api/admin/auth/refresh", undefined, null)
        .then((session) => {
          this.setSession(session);
          return session;
        })
        .catch(() => {
          this.setSession(null);
          return null;
        })
        .finally(() => {
          this.refreshing = null;
        });
    }
    return this.refreshing;
  }

  private setSession(session: AdminSession | null): void {
    this.accessToken = session ? session.accessToken : null;
    this.listener(session);
  }

  private async raw<T>(method: string, path: string, body: unknown, token: string | null): Promise<T> {
    const headers: Record<string, string> = {};
    if (body !== undefined) {
      headers["Content-Type"] = "application/json";
    }
    if (token) {
      headers["Authorization"] = `Bearer ${token}`;
    }
    let response: Response;
    try {
      response = await fetch(this.base + path, {
        method,
        headers,
        body: body === undefined ? undefined : JSON.stringify(body),
        credentials: "include",
      });
    } catch {
      throw new ApiError(0, "NETWORK", "Không kết nối được máy chủ");
    }
    if (response.status === 204) {
      return undefined as T;
    }
    const text = await response.text();
    const data = text ? safeJson(text) : null;
    if (!response.ok) {
      const err = data as Partial<ApiErrorBody> | null;
      throw new ApiError(response.status, err?.code ?? "ERROR", err?.message ?? `Lỗi ${response.status}`);
    }
    return data as T;
  }
}

function safeJson(text: string): unknown {
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

/** Ghép tham số truy vấn, bỏ qua giá trị rỗng. */
export function query(params?: Record<string, string | number | undefined | null>): string {
  if (!params) {
    return "";
  }
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== "") {
      search.set(key, String(value));
    }
  }
  const text = search.toString();
  return text ? `?${text}` : "";
}

/** Thể hiện dùng chung cho cả ứng dụng. */
export const api = new ApiClient();
