import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiClient, ApiError, query } from "./client";
import type { AdminSession } from "./types";

const BASE = "http://api.test";

function session(token: string): AdminSession {
  return { accessToken: token, expiresIn: 900, admin: { id: 1, email: "admin@pairup.test", displayName: "Quản trị viên" } };
}

function reply(status: number, body?: unknown): Response {
  return new Response(body === undefined ? null : JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

describe("ApiClient", () => {
  const fetchMock = vi.fn();

  beforeEach(() => {
    fetchMock.mockReset();
    vi.stubGlobal("fetch", fetchMock);
  });
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  function headersOf(call: number): Record<string, string> {
    return (fetchMock.mock.calls[call][1] as RequestInit).headers as Record<string, string>;
  }

  it("đăng nhập: giữ access token trong bộ nhớ, gửi kèm cookie, và KHÔNG ghi vào localStorage hay sessionStorage", async () => {
    fetchMock.mockResolvedValueOnce(reply(200, session("tok-1")));
    const client = new ApiClient(BASE);

    const result = await client.login("admin@pairup.test", "Admin1234");

    expect(result.accessToken).toBe("tok-1");
    expect(client.hasToken()).toBe(true);
    expect(fetchMock.mock.calls[0][0]).toBe(`${BASE}/api/admin/auth/login`);
    expect((fetchMock.mock.calls[0][1] as RequestInit).credentials).toBe("include");
    expect(JSON.parse((fetchMock.mock.calls[0][1] as RequestInit).body as string)).toMatchObject({ email: "admin@pairup.test", password: "Admin1234" });
    expect(JSON.stringify({ ...localStorage })).not.toContain("tok-1");
    expect(JSON.stringify({ ...sessionStorage })).not.toContain("tok-1");
  });

  it("đăng nhập sai: ném ApiError mang mã và thông điệp của backend, chưa có token", async () => {
    fetchMock.mockResolvedValueOnce(reply(401, { code: "INVALID_CREDENTIALS", message: "Sai email hoặc mật khẩu" }));
    const client = new ApiClient(BASE);

    const error = await client.login("a@b.c", "x").catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 401, code: "INVALID_CREDENTIALS", message: "Sai email hoặc mật khẩu" });
    expect(client.hasToken()).toBe(false);
  });

  it("gọi API sau khi đăng nhập thì gắn Authorization: Bearer và credentials include", async () => {
    fetchMock.mockResolvedValueOnce(reply(200, session("tok-1"))).mockResolvedValueOnce(reply(200, { items: [] }));
    const client = new ApiClient(BASE);
    await client.login("a@b.c", "x");

    await client.get("/api/admin/users", { q: "an", status: "" });

    expect(fetchMock.mock.calls[1][0]).toBe(`${BASE}/api/admin/users?q=an`);
    expect(headersOf(1).Authorization).toBe("Bearer tok-1");
    expect((fetchMock.mock.calls[1][1] as RequestInit).credentials).toBe("include");
  });

  it("gặp 401 thì làm mới bằng cookie MỘT lần rồi gọi lại với token mới", async () => {
    fetchMock
      .mockResolvedValueOnce(reply(200, session("old")))
      .mockResolvedValueOnce(reply(401, { code: "UNAUTHORIZED", message: "Hết hạn" }))
      .mockResolvedValueOnce(reply(200, session("new")))
      .mockResolvedValueOnce(reply(200, { ok: true }));
    const client = new ApiClient(BASE);
    await client.login("a@b.c", "x");

    const data = await client.get<{ ok: boolean }>("/api/admin/users");

    expect(data).toEqual({ ok: true });
    expect(fetchMock.mock.calls[2][0]).toBe(`${BASE}/api/admin/auth/refresh`);
    expect(headersOf(3).Authorization).toBe("Bearer new");
  });

  it("nhiều yêu cầu cùng bị 401: chỉ MỘT lần làm mới dùng chung, tất cả đều được gọi lại thành công", async () => {
    let refreshCalls = 0;
    fetchMock.mockImplementation((url: string, init: RequestInit) => {
      if (url.endsWith("/auth/login")) {
        return Promise.resolve(reply(200, session("old")));
      }
      if (url.endsWith("/auth/refresh")) {
        refreshCalls++;
        return new Promise((resolve) => setTimeout(() => resolve(reply(200, session("new"))), 20));
      }
      const auth = (init.headers as Record<string, string>).Authorization;
      return Promise.resolve(auth === "Bearer new" ? reply(200, { path: url }) : reply(401, { code: "UNAUTHORIZED", message: "Hết hạn" }));
    });
    const client = new ApiClient(BASE);
    await client.login("a@b.c", "x");

    const results = await Promise.all([client.get("/api/admin/a"), client.get("/api/admin/b"), client.get("/api/admin/c")]);

    expect(refreshCalls).toBe(1);
    expect(results).toHaveLength(3);
  });

  it("làm mới thất bại: báo hết phiên (listener nhận null), xóa token và ném lỗi 401 gốc", async () => {
    fetchMock
      .mockResolvedValueOnce(reply(200, session("old")))
      .mockResolvedValueOnce(reply(401, { code: "UNAUTHORIZED", message: "Hết hạn" }))
      .mockResolvedValueOnce(reply(401, { code: "INVALID_REFRESH", message: "Phiên hết hạn" }));
    const client = new ApiClient(BASE);
    const listener = vi.fn();
    client.onSessionChange(listener);
    await client.login("a@b.c", "x");

    const error = await client.get("/api/admin/users").catch((e: unknown) => e);

    expect(error).toMatchObject({ status: 401, code: "UNAUTHORIZED" });
    expect(client.hasToken()).toBe(false);
    expect(listener).toHaveBeenLastCalledWith(null);
  });

  it("put gửi PUT kèm thân JSON và token", async () => {
    fetchMock.mockResolvedValueOnce(reply(200, session("tok"))).mockResolvedValueOnce(reply(200, { code: "TRAVEL" }));
    const client = new ApiClient(BASE);
    await client.login("a@b.c", "x");

    await expect(client.put("/api/admin/topics/TRAVEL", { active: false })).resolves.toEqual({ code: "TRAVEL" });

    const [url, init] = fetchMock.mock.calls[1];
    expect(String(url)).toBe(BASE + "/api/admin/topics/TRAVEL");
    expect(init.method).toBe("PUT");
    expect(init.body).toBe(JSON.stringify({ active: false }));
  });

  it("lỗi khác 401 (403, 409...) không làm mới và được ném nguyên mã nghiệp vụ", async () => {
    fetchMock
      .mockResolvedValueOnce(reply(200, session("tok")))
      .mockResolvedValueOnce(reply(409, { code: "CANNOT_BAN_ADMIN", message: "Không khóa được tài khoản admin" }));
    const client = new ApiClient(BASE);
    await client.login("a@b.c", "x");

    const error = await client.post("/api/admin/users/1/ban").catch((e: unknown) => e);

    expect(error).toMatchObject({ status: 409, code: "CANNOT_BAN_ADMIN" });
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("restore: có cookie hợp lệ thì lấy lại phiên; không có thì trả null và không ném lỗi", async () => {
    fetchMock.mockResolvedValueOnce(reply(200, session("tok"))).mockResolvedValueOnce(reply(401, { code: "INVALID_REFRESH", message: "x" }));

    expect((await new ApiClient(BASE).restore())?.accessToken).toBe("tok");
    expect(await new ApiClient(BASE).restore()).toBeNull();
  });

  it("lỗi mạng: ApiError với status 0", async () => {
    fetchMock.mockRejectedValueOnce(new TypeError("Failed to fetch"));

    const error = await new ApiClient(BASE).login("a@b.c", "x").catch((e: unknown) => e);

    expect(error).toMatchObject({ status: 0, code: "NETWORK" });
  });

  it("đăng xuất: gọi logout, xóa token, listener nhận null; mạng lỗi vẫn xóa phiên phía trình duyệt", async () => {
    fetchMock.mockResolvedValueOnce(reply(200, session("tok"))).mockRejectedValueOnce(new TypeError("offline"));
    const client = new ApiClient(BASE);
    const listener = vi.fn();
    client.onSessionChange(listener);
    await client.login("a@b.c", "x");

    await client.logout();

    expect(client.hasToken()).toBe(false);
    expect(listener).toHaveBeenLastCalledWith(null);
  });

  it("phản hồi 204 không có nội dung được xử lý bình thường", async () => {
    fetchMock.mockResolvedValueOnce(new Response(null, { status: 204 }));

    await expect(new ApiClient(BASE).post("/api/admin/auth/logout")).resolves.toBeUndefined();
  });
});

describe("query", () => {
  it("bỏ giá trị rỗng, null, undefined và mã hóa ký tự đặc biệt", () => {
    expect(query({ a: "x y", b: "", c: undefined, d: null, e: 0 })).toBe("?a=x+y&e=0");
    expect(query({})).toBe("");
    expect(query()).toBe("");
  });
});
