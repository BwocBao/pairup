import { useEffect, useRef, useState, type ReactNode } from "react";

export const MAX_REASON = 500;

interface Props {
  title: string;
  confirmLabel: string;
  danger?: boolean;
  /** Ô chọn thêm (ví dụ "Khóa luôn người bị báo cáo"); bỏ trống thì không hiện. */
  extraLabel?: string;
  description?: ReactNode;
  onCancel: () => void;
  /** Trả về lỗi để hiện trong hộp thoại (hộp không đóng); resolve nghĩa là xong. */
  onConfirm: (reason: string, extra: boolean) => Promise<void>;
}

/**
 * Hộp thoại xác nhận một thao tác của admin, kèm lý do tùy chọn (tối đa 500 ký tự, đúng giới hạn của backend) sẽ được ghi vào nhật ký.
 * Lỗi từ backend (ví dụ CANNOT_BAN_ADMIN, REPORT_ALREADY_HANDLED) hiện ngay trong hộp để admin đọc được.
 */
export default function ReasonDialog({ title, confirmLabel, danger, extraLabel, description, onCancel, onConfirm }: Props) {
  const [reason, setReason] = useState("");
  const [extra, setExtra] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const areaRef = useRef<HTMLTextAreaElement>(null);

  useEffect(() => {
    areaRef.current?.focus();
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !busy) {
        onCancel();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [busy, onCancel]);

  const submit = async () => {
    setBusy(true);
    setError(null);
    try {
      await onConfirm(reason.trim(), extra);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Đã xảy ra lỗi");
      setBusy(false);
    }
  };

  return (
    <div className="modal-backdrop" role="presentation">
      <div className="modal" role="dialog" aria-modal="true" aria-labelledby="dialog-title">
        <h2 id="dialog-title">{title}</h2>
        {description && <div className="muted modal-desc">{description}</div>}
        <label className="field">
          <span>Lý do (không bắt buộc, ghi vào nhật ký)</span>
          <textarea ref={areaRef} rows={3} maxLength={MAX_REASON} value={reason} onChange={(e) => setReason(e.target.value)} />
          <span className="muted small">
            {reason.length}/{MAX_REASON}
          </span>
        </label>
        {extraLabel && (
          <label className="check">
            <input type="checkbox" checked={extra} onChange={(e) => setExtra(e.target.checked)} />
            <span>{extraLabel}</span>
          </label>
        )}
        {error && (
          <div className="error-box" role="alert">
            {error}
          </div>
        )}
        <div className="modal-actions">
          <button className="btn" onClick={onCancel} disabled={busy}>
            Hủy
          </button>
          <button className={`btn ${danger ? "btn-danger" : "btn-primary"}`} onClick={submit} disabled={busy}>
            {busy ? "Đang xử lý..." : confirmLabel}
          </button>
        </div>
      </div>
    </div>
  );
}
