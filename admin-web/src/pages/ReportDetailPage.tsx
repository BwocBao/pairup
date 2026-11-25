import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { reportsApi } from "../api/endpoints";
import ReasonDialog from "../components/ReasonDialog";
import { Badge, Empty, ErrorBox, Loading, PageHeader } from "../components/ui";
import { errorMessage, useAsync } from "../hooks";
import { END_REASON_LABEL, REASON_LABEL, formatDateTime, formatDuration, label } from "../utils/format";
import { StatusBadge } from "./ReportsPage";

type Action = "resolve" | "ignore" | null;

/** Chu kỳ tải lại khi báo cáo đang chờ chấm điểm AI. */
const AI_POLL_MS = 3000;

/**
 * Chi tiết báo cáo: thông tin, gợi ý AI (nếu có), buổi ghép cặp, đoạn chat đến lúc báo cáo, các báo cáo khác của cùng người. Từ đây admin
 * XÁC NHẬN VI PHẠM (tùy chọn khóa luôn người bị báo cáo, một bước duy nhất) hoặc BỎ QUA. Đoạn chat chỉ hiện ở đây, tức là chỉ với cuộc trò chuyện đã bị báo cáo.
 */
export default function ReportDetailPage() {
  const id = Number(useParams().id);
  const detail = useAsync(() => reportsApi.detail(id), [id]);
  const [action, setAction] = useState<Action>(null);
  const [retrying, setRetrying] = useState(false);
  const [retryError, setRetryError] = useState<string | null>(null);

  // Báo cáo đang chờ chấm điểm AI (sau khi chấm lại): tự tải lại vài giây một lần cho tới khi có kết quả.
  const aiStatus = detail.data?.report.aiStatus;
  useEffect(() => {
    if (aiStatus !== "PENDING") {
      return;
    }
    const t = setInterval(detail.reload, AI_POLL_MS);
    return () => clearInterval(t);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [aiStatus]);

  if (detail.error) {
    return <ErrorBox message={detail.error} onRetry={detail.reload} />;
  }
  if (!detail.data) {
    return <Loading />;
  }
  const { report: r, session, transcript, transcriptTruncated, related } = detail.data;
  const pending = r.status === "PENDING";

  /** Chấm lại điểm AI (báo cáo lỗi hoặc chưa chấm). Lỗi từ backend (ví dụ ml-service đang tắt) hiện ngay dưới nút. */
  const retriage = async () => {
    setRetrying(true);
    setRetryError(null);
    try {
      await reportsApi.retriage(id);
      detail.reload();
    } catch (e) {
      setRetryError(errorMessage(e));
    } finally {
      setRetrying(false);
    }
  };

  const confirm = async (reason: string, ban: boolean) => {
    if (action === "resolve") {
      await reportsApi.resolve(id, { reason, banUser: ban });
    } else {
      await reportsApi.ignore(id, reason);
    }
    setAction(null);
    detail.reload();
  };

  return (
    <>
      <p>
        <Link to="/reports">← Danh sách báo cáo</Link>
      </p>
      <PageHeader title={`Báo cáo #${r.id}`}>
        {pending && (
          <>
            <button className="btn" onClick={() => setAction("ignore")}>
              Bỏ qua
            </button>
            <button className="btn btn-danger" onClick={() => setAction("resolve")}>
              Xác nhận vi phạm
            </button>
          </>
        )}
      </PageHeader>

      {!pending && (
        <div className="info-box" role="status">
          <StatusBadge status={r.status} /> bởi {r.handledByName ?? "-"} lúc {formatDateTime(r.handledAt)}.
        </div>
      )}

      <div className="chart-grid">
        <section className="card">
          <h2>Thông tin</h2>
          <dl className="kv">
            <dt>Lý do</dt>
            <dd>{label(REASON_LABEL, r.reason)}</dd>
            <dt>Mô tả của người báo cáo</dt>
            <dd>{r.description ?? "-"}</dd>
            <dt>Gửi lúc</dt>
            <dd>{formatDateTime(r.createdAt)}</dd>
            <dt>Nơi bị báo cáo</dt>
            <dd>{r.targetType === "SESSION" ? "Một buổi ghép cặp" : "Một cuộc trò chuyện"}</dd>
            <dt>Người báo cáo</dt>
            <dd>
              <Link to={`/users/${r.reporter.id}`}>{r.reporter.displayName}</Link> <span className="muted small">{r.reporter.email}</span>
            </dd>
            <dt>Người bị báo cáo</dt>
            <dd>
              <Link to={`/users/${r.reported.id}`}>{r.reported.displayName}</Link> <span className="muted small">{r.reported.email}</span>{" "}
              {r.reported.status === "BANNED" && <Badge tone="bad">Bị khóa</Badge>}
            </dd>
            <dt>Số người khác nhau đã báo cáo người này</dt>
            <dd>{r.distinctReporters}</dd>
          </dl>
        </section>

        <section className="card">
          <h2>Gợi ý của AI</h2>
          {r.aiStatus === "DONE" ? (
            <dl className="kv">
              <dt>Nhãn</dt>
              <dd>{r.aiLabel ?? "-"}</dd>
              <dt>Điểm độc hại</dt>
              <dd>{r.aiScore === null ? "-" : r.aiScore.toFixed(2)}</dd>
              <dt>Lý do</dt>
              <dd>{r.aiReason ?? "-"}</dd>
            </dl>
          ) : r.aiStatus === "PENDING" ? (
            <p className="muted" role="status">
              Đang chấm điểm, kết quả sẽ tự hiện sau ít giây...
            </p>
          ) : r.aiStatus === "FAILED" ? (
            <p className="muted">{r.aiReason ?? "Chưa chấm được tự động."} AI chỉ gợi ý, báo cáo vẫn xử lý được bình thường.</p>
          ) : r.targetType === "SESSION" ? (
            <p className="muted">Báo cáo theo buổi gọi tiếng không có tin chữ nên không được chấm tự động. AI chỉ gợi ý, admin là người quyết định.</p>
          ) : (
            <p className="muted">
              Chưa có gợi ý AI cho báo cáo này (người bị báo cáo chưa gửi tin chữ nào, hoặc báo cáo được gửi khi chưa bật chấm điểm tự động). AI chỉ gợi ý, admin là người quyết định.
            </p>
          )}
          {(r.aiStatus === "FAILED" || (r.aiStatus === "NONE" && r.targetType === "CONVERSATION")) && (
            <p>
              <button className="btn btn-small" onClick={retriage} disabled={retrying}>
                {retrying ? "Đang gửi..." : "Chấm lại"}
              </button>
            </p>
          )}
          {retryError && <ErrorBox message={retryError} />}
          {session && (
            <>
              <h2>Buổi ghép cặp</h2>
              <dl className="kv">
                <dt>Chủ đề</dt>
                <dd>{session.topic ?? "-"}</dd>
                <dt>Bắt đầu</dt>
                <dd>{formatDateTime(session.startedAt)}</dd>
                <dt>Thời lượng nói chuyện</dt>
                <dd>{formatDuration(session.durationSeconds)}</dd>
                <dt>Kết thúc</dt>
                <dd>{session.endReason ? label(END_REASON_LABEL, session.endReason) : "Đang diễn ra"}</dd>
              </dl>
            </>
          )}
        </section>
      </div>

      <section className="card">
        <h2>Đoạn chat đến lúc báo cáo</h2>
        {transcriptTruncated && <p className="muted small">Chỉ hiện 200 tin gần nhất, các tin cũ hơn đã bị cắt.</p>}
        {transcript.length === 0 ? (
          <Empty>Hai người chưa nhắn tin với nhau.</Empty>
        ) : (
          <ol className="transcript" aria-label="Đoạn chat">
            {transcript.map((m) => (
              <li key={m.id} className={`msg msg-${m.role.toLowerCase()}`}>
                <div className="msg-meta">
                  {m.role === "REPORTED" ? "Người bị báo cáo" : "Người báo cáo"} · {formatDateTime(m.createdAt)}
                  {m.editedAt && <Badge tone="warn">Đã chỉnh sửa {formatDateTime(m.editedAt)}</Badge>}
                  {m.deleted && <Badge tone="bad">Người gửi đã thu hồi</Badge>}
                </div>
                {m.type === "IMAGE" ? (
                  m.imageUrl ? (
                    <a href={m.imageUrl} target="_blank" rel="noreferrer noopener">
                      <img className="msg-image" src={m.imageUrl} alt="Ảnh trong đoạn chat" loading="lazy" />
                    </a>
                  ) : (
                    <div className="msg-text muted">[Ảnh đã bị người gửi xóa trước khi có báo cáo]</div>
                  )
                ) : m.content ? (
                  <div className="msg-text">{m.content}</div>
                ) : (
                  <div className="msg-text muted">[Nội dung đã bị người gửi xóa trước khi có báo cáo]</div>
                )}
                {m.originalContent !== null && (
                  <div className="msg-original small muted">
                    Bản gốc trước khi sửa: <span className="msg-original-text">{m.originalContent}</span>
                  </div>
                )}
              </li>
            ))}
          </ol>
        )}
      </section>

      <section className="card">
        <h2>Các báo cáo khác nhắm vào người này</h2>
        {related.length === 0 ? (
          <Empty>Đây là báo cáo duy nhất.</Empty>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Mã</th>
                  <th>Người báo cáo</th>
                  <th>Lý do</th>
                  <th>Trạng thái</th>
                  <th>Gửi lúc</th>
                </tr>
              </thead>
              <tbody>
                {related.map((x) => (
                  <tr key={x.id}>
                    <td>
                      <Link to={`/reports/${x.id}`}>#{x.id}</Link>
                    </td>
                    <td>{x.reporterName}</td>
                    <td>{label(REASON_LABEL, x.reason)}</td>
                    <td>
                      <StatusBadge status={x.status} />
                    </td>
                    <td>{formatDateTime(x.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {action && (
        <ReasonDialog
          title={action === "resolve" ? `Xác nhận báo cáo #${r.id} là vi phạm?` : `Bỏ qua báo cáo #${r.id}?`}
          confirmLabel={action === "resolve" ? "Xác nhận vi phạm" : "Bỏ qua"}
          danger={action === "resolve"}
          extraLabel={action === "resolve" ? `Khóa luôn tài khoản ${r.reported.displayName}` : undefined}
          description={
            action === "resolve"
              ? "Báo cáo chuyển sang đã xử lý. Nếu chọn khóa, người bị báo cáo bị đăng xuất, rút khỏi ghép cặp và các cuộc gọi đang diễn ra bị kết thúc."
              : "Báo cáo chuyển sang đã bỏ qua, không ảnh hưởng gì đến người bị báo cáo."
          }
          onCancel={() => setAction(null)}
          onConfirm={confirm}
        />
      )}
    </>
  );
}
