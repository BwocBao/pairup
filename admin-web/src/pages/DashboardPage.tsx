import { useEffect, useState } from "react";
import { Bar, BarChart, CartesianGrid, ComposedChart, Legend, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { metricsApi } from "../api/endpoints";
import { ErrorBox, Loading, PageHeader, Select, StatCard } from "../components/ui";
import { useAsync } from "../hooks";
import { REASON_LABEL, formatDuration, formatPercent, shortDate } from "../utils/format";

const REFRESH_MS = 30_000;
const DAY_OPTIONS: [string, string][] = [
  ["7", "7 ngày"],
  ["14", "14 ngày"],
  ["30", "30 ngày"],
];

const COLORS = { primary: "#2563eb", green: "#059669", amber: "#d97706", red: "#dc2626", grey: "#94a3b8" };

/** Trang tổng quan: số liệu tức thời (tự làm mới 30 giây), biểu đồ theo ngày, chất lượng ghép cặp và an toàn. */
export default function DashboardPage() {
  const [days, setDays] = useState("14");
  const overview = useAsync(() => metricsApi.overview(), []);
  const daily = useAsync(() => metricsApi.daily(Number(days)), [days]);
  const matching = useAsync(() => metricsApi.matching(Number(days)), [days]);
  const safety = useAsync(() => metricsApi.safety(Number(days)), [days]);

  useEffect(() => {
    const t = setInterval(overview.reload, REFRESH_MS);
    return () => clearInterval(t);
  }, [overview.reload]);

  const o = overview.data;
  const reasons = safety.data ? Object.entries(safety.data.reportsByReason).map(([k, v]) => ({ name: REASON_LABEL[k] ?? k, value: v })) : [];
  const m = matching.data;
  // Ghép cặp theo giờ: tỉ lệ tìm được bạn đổi sang phần trăm cho dễ đọc; giờ chưa có lượt nào để trống (null) chứ không vẽ 0%.
  const byHour = (m?.byHour ?? []).map((b) => ({
    label: `${b.hour}h`,
    matchPercent: b.matchRate === null ? null : Math.round(b.matchRate * 100),
    avgWait: b.avgWaitSeconds,
    searches: b.searches,
  }));
  const ai = safety.data?.ai;

  return (
    <>
      <PageHeader title="Tổng quan">
        <Select label="Khoảng thời gian" value={days} onChange={setDays} options={DAY_OPTIONS} />
      </PageHeader>

      {overview.error && <ErrorBox message={overview.error} onRetry={overview.reload} />}
      {o ? (
        <section className="stat-grid" aria-label="Số liệu tức thời">
          <StatCard title="Đang online" value={o.onlineUsers} hint="Kết nối đang mở" />
          <StatCard title="Phiên đang chạy" value={o.activeSessions} hint="Ghép cặp và gọi bạn bè" />
          <StatCard title="Đang chờ ghép" value={o.waitingUsers} />
          <StatCard title="Báo cáo chờ xử lý" value={o.pendingReports} tone={o.pendingReports > 0 ? "warn" : undefined} />
          <StatCard title="Tổng tài khoản" value={o.totalUsers} />
          <StatCard title="Đang bị khóa" value={o.bannedUsers} tone={o.bannedUsers > 0 ? "bad" : undefined} />
        </section>
      ) : (
        !overview.error && <Loading />
      )}

      <div className="chart-grid">
        <section className="card">
          <h2>Người dùng theo ngày</h2>
          {daily.error ? (
            <ErrorBox message={daily.error} onRetry={daily.reload} />
          ) : daily.data ? (
            <ResponsiveContainer width="100%" height={240}>
              <LineChart data={daily.data.days} margin={{ left: -16, right: 8 }}>
                <CartesianGrid strokeDasharray="3 3" />
                <XAxis dataKey="date" tickFormatter={shortDate} />
                <YAxis allowDecimals={false} />
                <Tooltip labelFormatter={(d: string) => shortDate(d)} />
                <Legend />
                <Line type="monotone" dataKey="newUsers" name="Tài khoản mới" stroke={COLORS.primary} strokeWidth={2} dot={false} />
                <Line type="monotone" dataKey="activeUsers" name="Người hoạt động" stroke={COLORS.green} strokeWidth={2} dot={false} />
              </LineChart>
            </ResponsiveContainer>
          ) : (
            <Loading />
          )}
        </section>

        <section className="card">
          <h2>Phút nói theo ngày</h2>
          {daily.data ? (
            <ResponsiveContainer width="100%" height={240}>
              <BarChart data={daily.data.days} margin={{ left: -16, right: 8 }}>
                <CartesianGrid strokeDasharray="3 3" />
                <XAxis dataKey="date" tickFormatter={shortDate} />
                <YAxis />
                <Tooltip labelFormatter={(d: string) => shortDate(d)} />
                <Legend />
                <Bar dataKey="minutesHuman" name="Với người" stackId="m" fill={COLORS.primary} />
                <Bar dataKey="minutesAi" name="Với AI" stackId="m" fill={COLORS.amber} />
              </BarChart>
            </ResponsiveContainer>
          ) : (
            <Loading />
          )}
          <p className="muted small">Số phút với AI tính từ các buổi luyện với gia sư AI đã kết thúc; độ trễ, lỗi và mô hình xem ở trang "Gia sư AI".</p>
        </section>

        <section className="card">
          <h2>Ghép cặp ({days} ngày)</h2>
          {matching.error ? (
            <ErrorBox message={matching.error} onRetry={matching.reload} />
          ) : m ? (
            <dl className="kv">
              <dt>Số buổi ghép</dt>
              <dd>{m.sessions}</dd>
              <dt>Tỉ lệ thành công (nói từ 60 giây)</dt>
              <dd>{formatPercent(m.successRate)}</dd>
              <dt>Tỉ lệ bấm Next</dt>
              <dd>{formatPercent(m.nextRate)}</dd>
              <dt>Tỉ lệ rớt mạng</dt>
              <dd>{formatPercent(m.disconnectRate)}</dd>
              <dt>Thời lượng trung bình</dt>
              <dd>{formatDuration(m.avgDurationSeconds)}</dd>
              <dt>Đánh giá tốt</dt>
              <dd>{formatPercent(m.positiveRatingRate)}</dd>
              <dt>Lượt tìm bạn đã kết thúc</dt>
              <dd>{m.searches}</dd>
              <dt>Chờ ghép trung bình</dt>
              <dd>{formatDuration(m.avgWaitSeconds)}</dd>
              <dt>Chờ ghép p95 (95% lượt chờ không quá)</dt>
              <dd>{formatDuration(m.p95WaitSeconds)}</dd>
              <dt>Tỉ lệ hủy tìm</dt>
              <dd>{formatPercent(m.cancelRate)}</dd>
            </dl>
          ) : (
            <Loading />
          )}
          <p className="muted small">
            Thời gian chờ chỉ tính các lượt được ghép. Số liệu hàng đợi chỉ có từ khi hệ thống bắt đầu ghi nhật ký hàng đợi; người còn đang chờ chưa được tính.
          </p>
        </section>

        <section className="card wide">
          <h2>Ghép cặp theo giờ trong ngày ({days} ngày)</h2>
          {matching.error ? (
            <p className="muted">Chưa tải được số liệu ghép cặp (xem lỗi ở khối Ghép cặp).</p>
          ) : m ? (
            <ResponsiveContainer width="100%" height={260}>
              <ComposedChart data={byHour} margin={{ left: -8, right: 8 }}>
                <CartesianGrid strokeDasharray="3 3" />
                <XAxis dataKey="label" interval={1} />
                <YAxis yAxisId="rate" domain={[0, 100]} unit="%" />
                <YAxis yAxisId="wait" orientation="right" unit="s" />
                <Tooltip />
                <Legend />
                <Bar yAxisId="rate" dataKey="matchPercent" name="Tỉ lệ tìm được bạn (%)" fill={COLORS.green} />
                <Line yAxisId="wait" type="monotone" dataKey="avgWait" name="Chờ ghép trung bình (giây)" stroke={COLORS.amber} strokeWidth={2} dot={false} connectNulls />
              </ComposedChart>
            </ResponsiveContainer>
          ) : (
            <Loading />
          )}
          <p className="muted small">
            Giờ Việt Nam, gộp mọi ngày của khoảng. Tỉ lệ tìm được bạn = lượt được ghép chia cho mọi lượt tìm đã kết thúc trong giờ đó (được ghép, tự hủy, rớt mạng); thời gian chờ chỉ tính các lượt
            được ghép. Giờ chưa có lượt nào để trống. Khác với "tỉ lệ thành công" ở khối Ghép cặp (buổi nói được từ 60 giây).
          </p>
        </section>

        <section className="card">
          <h2>Báo cáo theo lý do ({days} ngày)</h2>
          {safety.error ? (
            <ErrorBox message={safety.error} onRetry={safety.reload} />
          ) : safety.data ? (
            <ResponsiveContainer width="100%" height={200}>
              <BarChart data={reasons} layout="vertical" margin={{ left: 24, right: 16 }}>
                <CartesianGrid strokeDasharray="3 3" />
                <XAxis type="number" allowDecimals={false} />
                <YAxis type="category" dataKey="name" width={80} />
                <Tooltip />
                <Bar dataKey="value" name="Số báo cáo" fill={COLORS.red} />
              </BarChart>
            </ResponsiveContainer>
          ) : (
            <Loading />
          )}
        </section>

        <section className="card wide">
          <h2>Báo cáo theo ngày</h2>
          {safety.data ? (
            <ResponsiveContainer width="100%" height={180}>
              <BarChart data={safety.data.reportsByDay} margin={{ left: -16, right: 8 }}>
                <CartesianGrid strokeDasharray="3 3" />
                <XAxis dataKey="date" tickFormatter={shortDate} />
                <YAxis allowDecimals={false} />
                <Tooltip labelFormatter={(d: string) => shortDate(d)} />
                <Bar dataKey="count" name="Báo cáo" fill={COLORS.red} />
              </BarChart>
            </ResponsiveContainer>
          ) : (
            <Loading />
          )}
        </section>

        <section className="card">
          <h2>Chấm điểm độc hại tự động ({days} ngày)</h2>
          {safety.error ? (
            <ErrorBox message={safety.error} onRetry={safety.reload} />
          ) : ai ? (
            <dl className="kv" aria-label="Chấm điểm tự động">
              <dt>Báo cáo đã chấm xong</dt>
              <dd>{ai.done}</dd>
              <dt>Trong đó bị chấm độc hại</dt>
              <dd>
                {ai.toxicReports} ({formatPercent(ai.toxicReportRate)})
              </dd>
              <dt>Tin của người bị báo cáo đã chấm</dt>
              <dd>{ai.scoredMessages}</dd>
              <dt>Trong đó bị chấm độc hại</dt>
              <dd>
                {ai.toxicMessages} ({formatPercent(ai.toxicMessageRate)})
              </dd>
              <dt>Chấm lỗi (cần chấm lại ở trang Báo cáo)</dt>
              <dd>{ai.failed}</dd>
              <dt>Đang chờ chấm</dt>
              <dd>{ai.pending}</dd>
              <dt>Chưa chấm (không có tin chữ hoặc chưa bật)</dt>
              <dd>{ai.none}</dd>
            </dl>
          ) : (
            <Loading />
          )}
          <p className="muted small">
            Chỉ là gợi ý. Tỉ lệ tin độc hại chỉ tính trên tin của người bị báo cáo trong các cuộc trò chuyện đã bị báo cáo, không phải tỉ lệ độc hại của toàn bộ chat. Báo cáo theo buổi gọi tiếng không có tin chữ nên không được
            chấm.
          </p>
        </section>

        <section className="card wide">
          <h2>Khóa tài khoản theo ngày</h2>
          {safety.data ? (
            <ResponsiveContainer width="100%" height={180}>
              <BarChart data={safety.data.bannedByDay} margin={{ left: -16, right: 8 }}>
                <CartesianGrid strokeDasharray="3 3" />
                <XAxis dataKey="date" tickFormatter={shortDate} />
                <YAxis allowDecimals={false} />
                <Tooltip labelFormatter={(d: string) => shortDate(d)} />
                <Bar dataKey="count" name="Bị khóa" fill={COLORS.grey} />
              </BarChart>
            </ResponsiveContainer>
          ) : (
            <Loading />
          )}
        </section>
      </div>
    </>
  );
}
