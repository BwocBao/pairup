import { useState } from "react";
import { Link } from "react-router-dom";
import { logsApi } from "../api/endpoints";
import type { LogEntry } from "../api/types";
import { Empty, ErrorBox, LoadMore, Loading, PageHeader, Select } from "../components/ui";
import { useKeysetList } from "../hooks";
import { ACTION_LABEL, formatDateTime, label } from "../utils/format";

function Target({ entry }: { entry: LogEntry }) {
  if (entry.targetType === "USER") {
    return <Link to={`/users/${entry.targetId}`}>Người dùng #{entry.targetId}</Link>;
  }
  if (entry.targetType === "TOPIC") {
    return <Link to="/topics">Chủ đề {entry.targetId}</Link>;
  }
  if (entry.targetType === "SCENARIO") {
    return <Link to="/scenarios">Kịch bản {entry.targetId}</Link>;
  }
  return <Link to={`/reports/${entry.targetId}`}>Báo cáo #{entry.targetId}</Link>;
}

/** Nhật ký thao tác của admin (chỉ đọc): ai làm gì, với đối tượng nào, lý do và IP. Mới nhất trước. */
export default function LogsPage() {
  const [action, setAction] = useState("");
  const list = useKeysetList((before) => logsApi.list({ action, before, limit: 30 }), [action]);

  return (
    <>
      <PageHeader title="Nhật ký thao tác">
        <Select label="Hành động" value={action} onChange={setAction} options={[["", "Tất cả"], ...Object.entries(ACTION_LABEL)]} />
      </PageHeader>

      {list.error && <ErrorBox message={list.error} onRetry={list.reload} />}
      {list.items.length > 0 && (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Thời gian</th>
                <th>Admin</th>
                <th>Hành động</th>
                <th>Đối tượng</th>
                <th>Lý do</th>
                <th>IP</th>
              </tr>
            </thead>
            <tbody>
              {list.items.map((e) => (
                <tr key={e.id}>
                  <td>{formatDateTime(e.createdAt)}</td>
                  <td>
                    {e.adminName}
                    <div className="muted small">{e.adminEmail}</div>
                  </td>
                  <td>{label(ACTION_LABEL, e.action)}</td>
                  <td>
                    <Target entry={e} />
                  </td>
                  <td>{e.reason ?? "-"}</td>
                  <td>{e.ip ?? "-"}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {list.loading && list.items.length === 0 && <Loading />}
      {!list.loading && !list.error && list.items.length === 0 && <Empty>Chưa có thao tác nào.</Empty>}
      <LoadMore hasMore={list.hasMore} loading={list.loading} onClick={list.loadMore} />
    </>
  );
}
