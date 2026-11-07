import { useState } from "react";
import { Link } from "react-router-dom";
import { sessionsApi } from "../api/endpoints";
import { Badge, Empty, ErrorBox, Loading, PageHeader, Pagination, Select } from "../components/ui";
import { useAsync } from "../hooks";
import { END_REASON_LABEL, SESSION_STATUS_LABEL, formatDateTime, formatDuration, label } from "../utils/format";

const PAGE_SIZE = 20;

/** Các phiên gần đây: buổi ghép cặp và cuộc gọi bạn bè gộp một danh sách, mới bắt đầu nhất trước. */
export default function SessionsPage() {
  const [kind, setKind] = useState("");
  const [status, setStatus] = useState("");
  const [page, setPage] = useState(0);
  const list = useAsync(() => sessionsApi.list({ kind, status, page, limit: PAGE_SIZE }), [kind, status, page]);

  const change = (setter: (v: string) => void) => (value: string) => {
    setter(value);
    setPage(0);
  };

  return (
    <>
      <PageHeader title="Phiên">
        <Select
          label="Loại"
          value={kind}
          onChange={change(setKind)}
          options={[
            ["", "Tất cả"],
            ["MATCH", "Ghép cặp"],
            ["DIRECT", "Gọi bạn bè"],
          ]}
        />
        <Select label="Trạng thái" value={status} onChange={change(setStatus)} options={[["", "Tất cả"], ...Object.entries(SESSION_STATUS_LABEL)]} />
      </PageHeader>

      {list.error && <ErrorBox message={list.error} onRetry={list.reload} />}
      {list.data && list.data.items.length > 0 && (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Loại</th>
                <th>Người tham gia</th>
                <th>Bắt đầu</th>
                <th>Thời lượng</th>
                <th>Trạng thái</th>
                <th>Chủ đề</th>
              </tr>
            </thead>
            <tbody>
              {list.data.items.map((s) => (
                <tr key={s.id}>
                  <td>{s.kind === "MATCH" ? <Badge tone="info">Ghép cặp</Badge> : <Badge>Gọi bạn bè</Badge>}</td>
                  <td>
                    <Link to={`/users/${s.first.id}`}>{s.first.displayName}</Link> và <Link to={`/users/${s.second.id}`}>{s.second.displayName}</Link>
                  </td>
                  <td>{formatDateTime(s.startedAt)}</td>
                  <td>{formatDuration(s.durationSeconds)}</td>
                  <td>
                    {label(SESSION_STATUS_LABEL, s.status)}
                    {s.endReason && <div className="muted small">{label(END_REASON_LABEL, s.endReason)}</div>}
                  </td>
                  <td>{s.topic ?? "-"}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {list.loading && !list.data && <Loading />}
      {list.data && list.data.items.length === 0 && !list.error && <Empty>Không có phiên nào.</Empty>}
      {list.data && <Pagination page={page} hasMore={list.data.hasMore} total={list.data.total} onPage={setPage} />}
    </>
  );
}
