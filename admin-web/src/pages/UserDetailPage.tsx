import { useState } from "react";
import { Link, useParams } from "react-router-dom";
import { sessionsApi, usersApi } from "../api/endpoints";
import ReasonDialog from "../components/ReasonDialog";
import { Badge, Empty, ErrorBox, Loading, PageHeader } from "../components/ui";
import { useAsync } from "../hooks";
import { END_REASON_LABEL, SESSION_STATUS_LABEL, formatDateTime, formatDuration, label } from "../utils/format";

type Action = "ban" | "unban" | null;

/** Chi tiết một người dùng: hồ sơ, số liệu, thiết bị, phiên gần đây, và khóa hoặc mở khóa tài khoản. */
export default function UserDetailPage() {
  const id = Number(useParams().id);
  const detail = useAsync(() => usersApi.detail(id), [id]);
  const sessions = useAsync(() => sessionsApi.list({ userId: id, limit: 10 }), [id]);
  const [action, setAction] = useState<Action>(null);

  if (detail.error) {
    return <ErrorBox message={detail.error} onRetry={detail.reload} />;
  }
  if (!detail.data) {
    return <Loading />;
  }
  const d = detail.data;
  const u = d.user;
  const isAdmin = u.role === "ADMIN";

  const confirm = async (reason: string) => {
    if (action === "ban") {
      await usersApi.ban(id, reason);
    } else {
      await usersApi.unban(id, reason);
    }
    setAction(null);
    detail.reload();
  };

  return (
    <>
      <p>
        <Link to="/users">← Danh sách người dùng</Link>
      </p>
      <PageHeader title={u.displayName}>
        {u.status === "BANNED" ? (
          <button className="btn btn-primary" onClick={() => setAction("unban")}>
            Mở khóa
          </button>
        ) : (
          <button
            className="btn btn-danger"
            onClick={() => setAction("ban")}
            disabled={isAdmin}
            title={isAdmin ? "Không khóa được tài khoản admin" : undefined}
          >
            Khóa tài khoản
          </button>
        )}
      </PageHeader>
      <p className="muted">
        {u.email} · Mã {u.id} · {isAdmin ? <Badge tone="info">Admin</Badge> : "Người dùng"} ·{" "}
        {u.status === "BANNED" ? <Badge tone="bad">Bị khóa</Badge> : <Badge tone="good">Hoạt động</Badge>}
      </p>

      {d.ban && (
        <div className="error-box" role="status">
          <div>
            <strong>Đã bị khóa</strong> bởi {d.ban.adminName} lúc {formatDateTime(d.ban.bannedAt)}.
          </div>
          <div>Lý do: {d.ban.reason ?? "(không ghi)"}</div>
        </div>
      )}

      <div className="chart-grid">
        <section className="card">
          <h2>Hồ sơ</h2>
          <dl className="kv">
            <dt>Trình độ</dt>
            <dd>{u.level}</dd>
            <dt>Mục tiêu học</dt>
            <dd>{d.goals.length ? d.goals.join(", ") : "-"}</dd>
            <dt>Mục tiêu mỗi ngày</dt>
            <dd>{d.dailyGoalMinutes} phút</dd>
            <dt>Chuỗi ngày luyện</dt>
            <dd>
              {d.streakCurrent} ngày (dài nhất {d.streakBest})
            </dd>
            <dt>Đổi trình độ gần nhất</dt>
            <dd>{formatDateTime(d.levelChangedAt)}</dd>
            <dt>Email đã xác nhận</dt>
            <dd>{u.emailVerified ? "Có" : "Chưa"}</dd>
            <dt>Ngày tạo</dt>
            <dd>{formatDateTime(u.createdAt)}</dd>
            <dt>Đăng nhập gần nhất</dt>
            <dd>{formatDateTime(u.lastLoginAt)}</dd>
          </dl>
        </section>

        <section className="card">
          <h2>Số liệu</h2>
          <dl className="kv">
            <dt>Tổng thời gian luyện</dt>
            <dd>{formatDuration(d.stats.totalSeconds)}</dd>
            <dt>Buổi ghép cặp đã xong</dt>
            <dd>{d.stats.matchSessions}</dd>
            <dt>Bạn bè</dt>
            <dd>{d.stats.friends}</dd>
            <dt>Báo cáo nhận về</dt>
            <dd>
              {d.stats.reportsReceived} (từ {d.stats.distinctReporters} người khác nhau)
            </dd>
            <dt>Báo cáo đã gửi</dt>
            <dd>{d.stats.reportsSent}</dd>
          </dl>
        </section>
      </div>

      <section className="card">
        <h2>Thiết bị đăng nhập</h2>
        {d.devices.length === 0 ? (
          <Empty>Chưa có thiết bị nào.</Empty>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Thiết bị</th>
                  <th>Trình duyệt hoặc ứng dụng</th>
                  <th>IP</th>
                  <th>Hoạt động gần nhất</th>
                  <th>Trạng thái</th>
                </tr>
              </thead>
              <tbody>
                {d.devices.map((dev) => (
                  <tr key={dev.familyId}>
                    <td>{dev.deviceName ?? "-"}</td>
                    <td className="small">{dev.deviceInfo ?? "-"}</td>
                    <td>{dev.ip ?? "-"}</td>
                    <td>{formatDateTime(dev.lastActiveAt)}</td>
                    <td>{dev.active ? <Badge tone="good">Còn đăng nhập</Badge> : <Badge>Đã đăng xuất</Badge>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <section className="card">
        <h2>Phiên gần đây</h2>
        {sessions.error ? (
          <ErrorBox message={sessions.error} onRetry={sessions.reload} />
        ) : !sessions.data ? (
          <Loading />
        ) : sessions.data.items.length === 0 ? (
          <Empty>Chưa tham gia phiên nào.</Empty>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Loại</th>
                  <th>Người còn lại</th>
                  <th>Bắt đầu</th>
                  <th>Thời lượng</th>
                  <th>Kết quả</th>
                </tr>
              </thead>
              <tbody>
                {sessions.data.items.map((s) => {
                  const other = s.first.id === id ? s.second : s.first;
                  return (
                    <tr key={s.id}>
                      <td>{s.kind === "MATCH" ? "Ghép cặp" : "Gọi bạn bè"}</td>
                      <td>
                        <Link to={`/users/${other.id}`}>{other.displayName}</Link>
                      </td>
                      <td>{formatDateTime(s.startedAt)}</td>
                      <td>{formatDuration(s.durationSeconds)}</td>
                      <td>{s.endReason ? label(END_REASON_LABEL, s.endReason) : label(SESSION_STATUS_LABEL, s.status)}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {action && (
        <ReasonDialog
          title={action === "ban" ? `Khóa tài khoản ${u.displayName}?` : `Mở khóa tài khoản ${u.displayName}?`}
          confirmLabel={action === "ban" ? "Khóa tài khoản" : "Mở khóa"}
          danger={action === "ban"}
          description={
            action === "ban"
              ? "Người này bị đăng xuất khỏi mọi thiết bị, rút khỏi hàng đợi ghép cặp và các buổi hoặc cuộc gọi đang diễn ra bị kết thúc ngay."
              : "Người này đăng nhập lại được. Các phiên cũ không sống lại."
          }
          onCancel={() => setAction(null)}
          onConfirm={confirm}
        />
      )}
    </>
  );
}
