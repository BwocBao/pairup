import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { reportsApi } from "../api/endpoints";
import type { ReportStatus } from "../api/types";
import { Badge, Empty, ErrorBox, Loading, PageHeader, Pagination, Select } from "../components/ui";
import type { ReportSummary } from "../api/types";
import { errorMessage, useAsync } from "../hooks";
import { REASON_LABEL, REPORT_STATUS_LABEL, formatDateTime, label } from "../utils/format";
import { rowClick } from "../utils/rowClick";

export function StatusBadge({ status }: { status: ReportStatus }) {
  const tone = status === "PENDING" ? "warn" : status === "RESOLVED" ? "bad" : "neutral";
  return <Badge tone={tone}>{label(REPORT_STATUS_LABEL, status)}</Badge>;
}

const PAGE_SIZE = 20;

/** Ô "Điểm AI": điểm, hoặc lý do chưa có điểm (đang chấm, chấm lỗi). */
function AiCell({ report }: { report: ReportSummary }) {
  if (report.aiStatus === "FAILED") {
    return <Badge tone="bad">Chấm lỗi</Badge>;
  }
  if (report.aiStatus === "PENDING") {
    return <Badge tone="info">Đang chấm</Badge>;
  }
  return <>{report.aiScore === null ? "-" : report.aiScore.toFixed(2)}</>;
}

/**
 * Hàng chờ báo cáo. Mặc định chỉ hiện báo cáo CHỜ XỬ LÝ; thứ tự do backend quyết định (người bị nhiều người khác nhau báo cáo nhất lên đầu,
 * rồi điểm AI cao, rồi cũ trước), nên danh sách này là thứ tự nên xử lý.
 */
export default function ReportsPage() {
  const navigate = useNavigate();
  const [status, setStatus] = useState("PENDING");
  const [reason, setReason] = useState("");
  const [page, setPage] = useState(0);
  const list = useAsync(() => reportsApi.list({ status, reason, page, limit: PAGE_SIZE }), [status, reason, page]);
  const [retrying, setRetrying] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const [retryError, setRetryError] = useState<string | null>(null);

  /** Chấm lại mọi báo cáo chấm lỗi (và dọn hàng thư chết của việc chấm điểm). */
  const retriageAll = async () => {
    setRetrying(true);
    setNotice(null);
    setRetryError(null);
    try {
      const r = await reportsApi.retriageFailed();
      setNotice(
        r.requeued === 0
          ? "Không có báo cáo lỗi nào cần chấm lại."
          : `Đã xếp lại ${r.requeued} báo cáo để chấm điểm${r.deadLettersPurged === null ? "" : `, đã dọn ${r.deadLettersPurged} việc ở hàng thư chết`}. Kết quả hiện sau ít giây, bấm làm mới trang để xem.`,
      );
      list.reload();
    } catch (e) {
      setRetryError(errorMessage(e));
    } finally {
      setRetrying(false);
    }
  };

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
        <button className="btn btn-small" onClick={retriageAll} disabled={retrying} title="Chấm lại điểm AI cho mọi báo cáo bị lỗi khi chấm và dọn hàng thư chết">
          {retrying ? "Đang gửi..." : "Chấm lại báo cáo lỗi"}
        </button>
      </PageHeader>

      {notice && (
        <div className="info-box" role="status">
          {notice}
        </div>
      )}
      {retryError && <ErrorBox message={retryError} />}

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
                <tr key={r.id} className="row-link" onClick={rowClick(() => navigate(`/reports/${r.id}`))}>
                  <td>
                    <Link to={`/reports/${r.id}`}>#{r.id}</Link>
                  </td>
                  <td>
                    {r.reported.displayName}
                    {r.reported.status === "BANNED" && <Badge tone="bad">Bị khóa</Badge>}
                    <div className="muted small">{r.distinctReporters} người khác nhau đã báo cáo</div>
                  </td>
                  <td>{r.reporter.displayName}</td>
                  <td>{label(REASON_LABEL, r.reason)}</td>
                  <td>
                    <AiCell report={r} />
                  </td>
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
