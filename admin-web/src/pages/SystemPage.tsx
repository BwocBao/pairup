import { useEffect } from "react";
import { metricsApi } from "../api/endpoints";
import { ErrorBox, Loading, PageHeader, StatCard } from "../components/ui";
import { useAsync } from "../hooks";
import { formatDuration, formatPercent } from "../utils/format";

const REFRESH_MS = 15_000;
/** Heap dùng quá mức này so với mức tối đa thì cảnh báo. */
const HEAP_WARN = 0.85;

/** Trang Hệ thống: sức khỏe của máy chủ backend (thời gian chạy, bộ nhớ, CPU, PostgreSQL, Redis, WebSocket, yêu cầu HTTP). Tự làm mới 15 giây. */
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
    </>
  );
}
