import { useEffect } from "react";
import { metricsApi } from "../api/endpoints";
import { Badge, ErrorBox, Loading, PageHeader, StatCard } from "../components/ui";
import { useAsync } from "../hooks";
import { formatDuration, formatPercent } from "../utils/format";

const REFRESH_MS = 15_000;
/** Heap dùng quá mức này so với mức tối đa thì cảnh báo. */
const HEAP_WARN = 0.85;

/** Tên dễ hiểu của các hàng đợi việc nền (tên kỹ thuật vẫn hiện bên cạnh). */
const QUEUE_LABEL: Record<string, string> = {
  "ai.chat": "Lời đáp của gia sư AI",
  "ai.correction": "Sửa lỗi từng câu",
  "ai.feedback": "Nhận xét cuối buổi",
  "ai.memory": "Bộ nhớ gia sư",
  "report.triage": "Chấm điểm độc hại cho báo cáo",
};

const count = (n: number | null) => (n === null ? "-" : n);

/**
 * Trang Hệ thống: sức khỏe của máy chủ backend (thời gian chạy, bộ nhớ, CPU, PostgreSQL, Redis, WebSocket, yêu cầu HTTP) và các hàng đợi việc nền
 * (số việc đang chờ, số việc ở hàng thư chết). Tự làm mới 15 giây.
 */
export default function SystemPage() {
  const system = useAsync(() => metricsApi.system(), []);

  useEffect(() => {
    const t = setInterval(system.reload, REFRESH_MS);
    return () => clearInterval(t);
  }, [system.reload]);

  const s = system.data;
  const heapRatio = s && s.memory.heapMaxMb ? s.memory.heapUsedMb / s.memory.heapMaxMb : null;

  return (
    <>
      <PageHeader title="Hệ thống">
        <button className="btn btn-small" onClick={system.reload}>
          Làm mới
        </button>
      </PageHeader>
      <p className="muted small">Số liệu của một máy chủ backend (máy đang trả lời), tính từ lúc nó khởi động.</p>

      {system.error && <ErrorBox message={system.error} onRetry={system.reload} />}
      {s ? (
        <section className="stat-grid" aria-label="Sức khỏe hệ thống">
          <StatCard title="Đã chạy" value={formatDuration(s.uptimeSeconds)} />
          <StatCard
            title="Bộ nhớ heap"
            value={`${s.memory.heapUsedMb} MB`}
            hint={s.memory.heapMaxMb === null ? "Không đặt mức tối đa" : `Tối đa ${s.memory.heapMaxMb} MB`}
            tone={heapRatio !== null && heapRatio > HEAP_WARN ? "warn" : undefined}
          />
          <StatCard title="CPU của backend" value={formatPercent(s.processCpu)} hint={`CPU cả máy: ${formatPercent(s.systemCpu)}`} />
          <StatCard title="Luồng đang chạy" value={s.liveThreads} />
          <StatCard
            title="PostgreSQL"
            value={s.database.ok ? "Hoạt động" : "Không trả lời"}
            tone={s.database.ok ? "good" : "bad"}
            hint={[
              s.database.pingMillis === null ? null : `Phản hồi ${s.database.pingMillis} ms`,
              s.database.poolMax === null ? null : `Bể kết nối: ${s.database.poolActive ?? "?"} bận / ${s.database.poolMax}`,
            ]
              .filter(Boolean)
              .join(" · ")}
          />
          <StatCard
            title="Redis"
            value={s.redis.ok ? "Hoạt động" : "Không trả lời"}
            tone={s.redis.ok ? "good" : "bad"}
            hint={s.redis.pingMillis === null ? undefined : `Phản hồi ${s.redis.pingMillis} ms`}
          />
          <StatCard title="Kết nối WebSocket" value={s.realtime.connections} hint={`${s.realtime.onlineUsers} người đang online`} />
          <StatCard
            title="Yêu cầu HTTP"
            value={s.http.requests}
            tone={s.http.serverErrors > 0 ? "warn" : undefined}
            hint={[
              `Lỗi 5xx: ${s.http.serverErrors}`,
              s.http.avgMillis === null ? null : `trung bình ${s.http.avgMillis} ms`,
              s.http.maxMillis === null ? null : `chậm nhất ${s.http.maxMillis} ms`,
            ]
              .filter(Boolean)
              .join(" · ")}
          />
        </section>
      ) : (
        !system.error && <Loading />
      )}

      {s && (
        <section className="card" aria-label="Hàng đợi việc nền">
          <h2>Hàng đợi việc nền</h2>
          {!s.queues ? (
            <p className="muted">Không hỏi được RabbitMQ lúc này. Việc đã ghi vẫn được gửi khi RabbitMQ chạy lại.</p>
          ) : (
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Hàng đợi</th>
                    <th>Đang chờ</th>
                    <th>Hàng thư chết</th>
                  </tr>
                </thead>
                <tbody>
                  {s.queues.map((q) => (
                    <tr key={q.name}>
                      <td>
                        {QUEUE_LABEL[q.name] ?? q.name} <span className="muted small">{q.name}</span>
                      </td>
                      <td>{count(q.waiting)}</td>
                      <td>{q.deadLetters ? <Badge tone="bad">{q.deadLetters}</Badge> : count(q.deadLetters)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          <p className="muted small">
            Hàng thư chết chứa các việc đã thử lại hết số lần mà vẫn lỗi. Với "Chấm điểm độc hại cho báo cáo", các báo cáo tương ứng có trạng thái chấm lỗi và chấm lại được bằng nút "Chấm lại báo cáo lỗi" ở trang Báo cáo
            (nút đó cũng dọn hàng thư chết này). Các hàng đợi khác có việc ở hàng thư chết thì cần người vận hành xem trong RabbitMQ.
          </p>
        </section>
      )}
    </>
  );
}
