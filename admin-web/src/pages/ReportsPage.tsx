import { useState } from "react";
import { Link } from "react-router-dom";
import { reportsApi } from "../api/endpoints";
import type { ReportStatus } from "../api/types";
import { Badge, Empty, ErrorBox, Loading, PageHeader, Pagination, Select } from "../components/ui";
import { useAsync } from "../hooks";
import { REASON_LABEL, REPORT_STATUS_LABEL, formatDateTime, label } from "../utils/format";

export function StatusBadge({ status }: { status: ReportStatus }) {
  const tone = status === "PENDING" ? "warn" : status === "RESOLVED" ? "bad" : "neutral";
  return <Badge tone={tone}>{label(REPORT_STATUS_LABEL, status)}</Badge>;
}

const PAGE_SIZE = 20;

/**
 * Hàng chờ báo cáo. Mặc định chỉ hiện báo cáo CHỜ XỬ LÝ; thứ tự do backend quyết định (người bị nhiều người khác nhau báo cáo nhất lên đầu,
 * rồi điểm AI cao, rồi cũ trước), nên danh sách này là thứ tự nên xử lý.
 */
export default function ReportsPage() {
  const [status, setStatus] = useState("PENDING");
  const [reason, setReason] = useState("");
  const [page, setPage] = useState(0);
  const list = useAsync(() => reportsApi.list({ status, reason, page, limit: PAGE_SIZE }), [status, reason, page]);

  const change = (setter: (v: string) => void) => (value: string) => {
    setter(value);
    setPage(0);
  };

  return (
    <>
      <PageHeader title="Báo cáo">
        <Select
          label="Trạng thái"
          value={status}
          onChange={change(setStatus)}
          options={[
            ["PENDING", "Chờ xử lý"],
            ["RESOLVED", "Đã xác nhận vi phạm"],
            ["IGNORED", "Đã bỏ qua"],
            ["", "Tất cả"],
          ]}
        />
        <Select
          label="Lý do"
          value={reason}
          onChange={change(setReason)}
          options={[["", "Tất cả"], ...Object.entries(REASON_LABEL)]}
        />
      </PageHeader>

      {list.error && <ErrorBox message={list.error} onRetry={list.reload} />}
      {list.data && list.data.items.length > 0 && (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Mã</th>
                <th>Người bị báo cáo</th>
                <th>Người báo cáo</th>
                <th>Lý do</th>
                <th>Điểm AI</th>
                <th>Trạng thái</th>
                <th>Gửi lúc</th>
              </tr>
            </thead>
            <tbody>
              {list.data.items.map((r) => (
                <tr key={r.id}>
                  <td>
                    <Link to={`/reports/${r.id}`}>#{r.id}</Link>
                  </td>
                  <td>
                    <Link to={`/users/${r.reported.id}`}>{r.reported.displayName}</Link>
                    {r.reported.status === "BANNED" && <Badge tone="bad">Bị khóa</Badge>}
                    <div className="muted small">{r.distinctReporters} người khác nhau đã báo cáo</div>
                  </td>
                  <td>{r.reporter.displayName}</td>
                  <td>{label(REASON_LABEL, r.reason)}</td>
                  <td>{r.aiScore === null ? "-" : r.aiScore.toFixed(2)}</td>
                  <td>
                    <StatusBadge status={r.status} />
                  </td>
                  <td>{formatDateTime(r.createdAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {list.loading && !list.data && <Loading />}
      {list.data && list.data.items.length === 0 && !list.error && <Empty>Không có báo cáo nào.</Empty>}
      {list.data && <Pagination page={page} hasMore={list.data.hasMore} total={list.data.total} onPage={setPage} />}
    </>
  );
}
