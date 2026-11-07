import { useState, type FormEvent } from "react";
import { useAuth } from "../auth/AuthContext";

/**
 * Đăng nhập admin. Mọi lỗi (sai mật khẩu, tài khoản không phải admin, bị khóa, thử quá nhiều lần) hiện đúng thông điệp backend trả về;
 * backend cố ý trả cùng một thông điệp cho "sai mật khẩu" và "không phải admin" để không lộ email nào là admin.
 */
export default function LoginPage() {
  const { login } = useAuth();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await login(email.trim(), password);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Đăng nhập thất bại");
      setBusy(false);
    }
  };

  return (
    <div className="login-wrap">
      <form className="login-card" onSubmit={submit} aria-label="Đăng nhập admin">
        <h1>PairUp Admin</h1>
        <p className="muted">Đăng nhập bằng tài khoản quản trị.</p>
        <label className="field">
          <span>Email</span>
          <input type="email" autoComplete="username" required value={email} onChange={(e) => setEmail(e.target.value)} />
        </label>
        <label className="field">
          <span>Mật khẩu</span>
          <input type="password" autoComplete="current-password" required value={password} onChange={(e) => setPassword(e.target.value)} />
        </label>
        {error && (
          <div className="error-box" role="alert">
            {error}
          </div>
        )}
        <button className="btn btn-primary btn-block" type="submit" disabled={busy}>
          {busy ? "Đang đăng nhập..." : "Đăng nhập"}
        </button>
      </form>
    </div>
  );
}
