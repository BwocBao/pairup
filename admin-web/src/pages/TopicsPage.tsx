import { useEffect, useState } from "react";
import { topicsApi } from "../api/endpoints";
import type { AdminTopic } from "../api/types";
import { Badge, Empty, ErrorBox, Loading, PageHeader } from "../components/ui";
import { errorMessage, useAsync } from "../hooks";

const MAX_NAME = 60;
const CODE_PATTERN = /^[A-Z][A-Z0-9_]{1,29}$/;

/** Mã chủ đề tự viết HOA, bỏ ký tự không hợp lệ (khoảng trắng thành dấu gạch dưới) khi gõ, tối đa 30 ký tự. */
function cleanCode(raw: string): string {
  return raw
    .toUpperCase()
    .replace(/\s+/g, "_")
    .replace(/[^A-Z0-9_]/g, "")
    .slice(0, 30);
}

interface DialogProps {
  /** null = thêm chủ đề mới; có giá trị = sửa chủ đề đó (không đổi được mã). */
  topic: AdminTopic | null;
  onCancel: () => void;
  onSaved: (topic: AdminTopic) => void;
}

/** Hộp thêm chủ đề hoặc đổi tên chủ đề. Lỗi từ backend (ví dụ mã đã có) hiện ngay trong hộp, hộp không đóng. */
function TopicDialog({ topic, onCancel, onSaved }: DialogProps) {
  const [code, setCode] = useState(topic?.code ?? "");
  const [name, setName] = useState(topic?.name ?? "");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const trimmedName = name.trim();
  const valid = (topic !== null || CODE_PATTERN.test(code)) && trimmedName.length >= 1 && trimmedName.length <= MAX_NAME;

  useEffect(() => {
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
      const saved = topic
        ? await topicsApi.update(topic.code, { name: trimmedName })
        : await topicsApi.create({ code, name: trimmedName });
      onSaved(saved);
    } catch (e) {
      setError(errorMessage(e));
      setBusy(false);
    }
  };

  return (
    <div className="modal-backdrop" role="presentation">
      <div className="modal" role="dialog" aria-modal="true" aria-labelledby="topic-dialog-title">
        <h2 id="topic-dialog-title">{topic ? `Đổi tên chủ đề ${topic.code}` : "Thêm chủ đề"}</h2>
        {!topic && (
          <label className="field">
            <span>Mã chủ đề</span>
            <input value={code} onChange={(e) => setCode(cleanCode(e.target.value))} placeholder="COOKING" autoFocus />
            <span className="muted small">2 đến 30 ký tự: chữ in hoa, số, dấu gạch dưới, bắt đầu bằng chữ cái. Không đổi được sau khi tạo.</span>
          </label>
        )}
        <label className="field">
          <span>Tên hiển thị</span>
          <input value={name} onChange={(e) => setName(e.target.value)} maxLength={MAX_NAME} placeholder="Nấu ăn" autoFocus={topic !== null} />
        </label>
        {error && (
          <div className="error-box" role="alert">
            {error}
          </div>
        )}
        <div className="modal-actions">
          <button className="btn" onClick={onCancel} disabled={busy}>
            Hủy
          </button>
          <button className="btn btn-primary" onClick={() => void submit()} disabled={!valid || busy}>
            {busy ? "Đang lưu..." : topic ? "Lưu" : "Thêm"}
          </button>
        </div>
      </div>
    </div>
  );
}

/**
 * Chủ đề muốn nói của màn "Luyện với người": thêm, đổi tên, ẩn hoặc hiện lại, đổi thứ tự. App Android đọc danh sách từ server nên thay đổi
 * ở đây có hiệu lực ở lần mở màn kế tiếp. Không có nút xóa: chủ đề đã có người chọn hoặc đã ghi vào buổi ghép thì chỉ ẩn (xem docs/admin-web.md).
 */
export default function TopicsPage() {
  const loaded = useAsync(() => topicsApi.list(), []);
  const [items, setItems] = useState<AdminTopic[]>([]);
  const [busyCode, setBusyCode] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [dialog, setDialog] = useState<{ topic: AdminTopic | null } | null>(null);

  useEffect(() => {
    if (loaded.data) {
      setItems(loaded.data.items);
    }
  }, [loaded.data]);

  /** Chạy một thao tác trên một chủ đề: khóa nút của dòng đó trong lúc chờ, lỗi hiện phía trên bảng. */
  const run = async (code: string, action: () => Promise<void>) => {
    setBusyCode(code);
    setActionError(null);
    try {
      await action();
    } catch (e) {
      setActionError(errorMessage(e));
    } finally {
      setBusyCode(null);
    }
  };

  const move = (code: string, direction: "UP" | "DOWN") =>
    run(code, async () => {
      setItems((await topicsApi.move(code, direction)).items);
    });

  const toggleActive = (topic: AdminTopic) =>
    run(topic.code, async () => {
      const updated = await topicsApi.update(topic.code, { active: !topic.active });
      setItems((list) => list.map((t) => (t.code === updated.code ? updated : t)));
    });

  const saved = (topic: AdminTopic) => {
    setItems((list) => (list.some((t) => t.code === topic.code) ? list.map((t) => (t.code === topic.code ? topic : t)) : [...list, topic]));
    setDialog(null);
  };

  return (
    <>
      <PageHeader title="Chủ đề ghép cặp">
        <button className="btn btn-primary" onClick={() => setDialog({ topic: null })}>
          Thêm chủ đề
        </button>
      </PageHeader>
      <p className="muted">
        Danh sách chủ đề người dùng chọn ở màn "Luyện với người". Thay đổi có hiệu lực ngay ở lần mở màn kế tiếp, không cần cập nhật app. Chủ đề đã ẩn không hiện ở app và không chọn
        thêm được; người đã chọn từ trước vẫn giữ.
      </p>

      {loaded.error && <ErrorBox message={loaded.error} onRetry={loaded.reload} />}
      {actionError && <ErrorBox message={actionError} />}
      {loaded.loading && items.length === 0 && <Loading />}
      {!loaded.loading && !loaded.error && items.length === 0 && <Empty>Chưa có chủ đề nào.</Empty>}

      {items.length > 0 && (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Thứ tự</th>
                <th>Chủ đề</th>
                <th>Mã</th>
                <th>Số người chọn</th>
                <th>Trạng thái</th>
                <th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {items.map((t, i) => {
                const busy = busyCode === t.code;
                return (
                  <tr key={t.code}>
                    <td>
                      <button className="btn btn-small" aria-label={`Đưa ${t.name} lên`} disabled={busy || i === 0} onClick={() => void move(t.code, "UP")}>
                        ▲
                      </button>{" "}
                      <button
                        className="btn btn-small"
                        aria-label={`Đưa ${t.name} xuống`}
                        disabled={busy || i === items.length - 1}
                        onClick={() => void move(t.code, "DOWN")}
                      >
                        ▼
                      </button>
                    </td>
                    <td>{t.name}</td>
                    <td className="muted small">{t.code}</td>
                    <td>{t.usersCount}</td>
                    <td>{t.active ? <Badge tone="good">Đang hiện</Badge> : <Badge tone="warn">Đã ẩn</Badge>}</td>
                    <td>
                      <button className="btn btn-small" aria-label={`Sửa ${t.name}`} disabled={busy} onClick={() => setDialog({ topic: t })}>
                        Sửa
                      </button>{" "}
                      <button className="btn btn-small" aria-label={`${t.active ? "Ẩn" : "Hiện lại"} ${t.name}`} disabled={busy} onClick={() => void toggleActive(t)}>
                        {t.active ? "Ẩn" : "Hiện lại"}
                      </button>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      {dialog && <TopicDialog topic={dialog.topic} onCancel={() => setDialog(null)} onSaved={saved} />}
    </>
  );
}
