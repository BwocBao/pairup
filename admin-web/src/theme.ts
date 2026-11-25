export type Theme = "light" | "dark";

const KEY = "pairup-admin-theme";

/** Giao diện đã chọn lần trước; chưa chọn (hoặc trình duyệt chặn bộ nhớ) thì theo hệ điều hành. */
export function currentTheme(): Theme {
  try {
    const saved = localStorage.getItem(KEY);
    if (saved === "light" || saved === "dark") {
      return saved;
    }
  } catch {
    // Không đọc được bộ nhớ trình duyệt: dùng theo hệ điều hành.
  }
  return window.matchMedia?.("(prefers-color-scheme: dark)").matches ? "dark" : "light";
}

export function applyTheme(theme: Theme): void {
  document.documentElement.dataset.theme = theme;
}

export function saveTheme(theme: Theme): void {
  applyTheme(theme);
  try {
    localStorage.setItem(KEY, theme);
  } catch {
    // Không lưu được thì lần mở sau dùng lại theo hệ điều hành.
  }
}
