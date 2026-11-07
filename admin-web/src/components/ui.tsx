import type { ReactNode } from "react";

type Tone = "neutral" | "good" | "warn" | "bad" | "info";

/** Nhãn nhỏ có màu theo trạng thái. */
export function Badge({ tone = "neutral", children }: { tone?: Tone; children: ReactNode }) {
  return <span className={`badge badge-${tone}`}>{children}</span>;
}

export function Loading({ text = "Đang tải..." }: { text?: string }) {
  return (
    <div className="muted" role="status">
      {text}
    </div>
  );
}

export function ErrorBox({ message, onRetry }: { message: string; onRetry?: () => void }) {
  return (
    <div className="error-box" role="alert">
      <span>{message}</span>
      {onRetry && (
        <button className="btn btn-small" onClick={onRetry}>
          Thử lại
        </button>
      )}
    </div>
  );
}

export function Empty({ children }: { children: ReactNode }) {
  return <div className="empty">{children}</div>;
}

export function PageHeader({ title, children }: { title: string; children?: ReactNode }) {
  return (
    <div className="page-header">
      <h1>{title}</h1>
      <div className="page-actions">{children}</div>
    </div>
  );
}

/** Nút "Tải thêm" cho danh sách phân trang theo mã. */
export function LoadMore({ hasMore, loading, onClick }: { hasMore: boolean; loading: boolean; onClick: () => void }) {
  if (!hasMore) {
    return null;
  }
  return (
    <div className="load-more">
      <button className="btn" onClick={onClick} disabled={loading}>
        {loading ? "Đang tải..." : "Tải thêm"}
      </button>
    </div>
  );
}

/** Điều khiển trang cho danh sách phân trang theo số trang (báo cáo, phiên). {@code page} bắt đầu từ 0. */
export function Pagination({ page, hasMore, total, onPage }: { page: number; hasMore: boolean; total: number; onPage: (page: number) => void }) {
  return (
    <div className="pagination">
      <button className="btn btn-small" disabled={page === 0} onClick={() => onPage(page - 1)}>
        Trang trước
      </button>
      <span className="muted">
        Trang {page + 1} · {total} mục
      </span>
      <button className="btn btn-small" disabled={!hasMore} onClick={() => onPage(page + 1)}>
        Trang sau
      </button>
    </div>
  );
}

/** Hộp chọn lọc có nhãn. {@code options} là cặp [giá trị, nhãn]; giá trị rỗng nghĩa là "tất cả". */
export function Select({
  label,
  value,
  onChange,
  options,
}: {
  label: string;
  value: string;
  onChange: (value: string) => void;
  options: [string, string][];
}) {
  return (
    <label className="field-inline">
      <span>{label}</span>
      <select value={value} onChange={(e) => onChange(e.target.value)}>
        {options.map(([v, text]) => (
          <option key={v} value={v}>
            {text}
          </option>
        ))}
      </select>
    </label>
  );
}

export function StatCard({ title, value, hint, tone }: { title: string; value: ReactNode; hint?: string; tone?: Tone }) {
  return (
    <div className={`stat-card ${tone ? `stat-${tone}` : ""}`}>
      <div className="stat-title">{title}</div>
      <div className="stat-value">{value}</div>
      {hint && <div className="stat-hint">{hint}</div>}
    </div>
  );
}
