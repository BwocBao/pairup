import { useState } from "react";
import { Link } from "react-router-dom";
import { feedbackApi } from "../api/endpoints";
import { Badge, Empty, ErrorBox, LoadMore, Loading, PageHeader, Select } from "../components/ui";
import { useKeysetList } from "../hooks";
import { AREA_LABEL, formatDateTime, label } from "../utils/format";

/** Góp ý và báo lỗi người dùng gửi từ app (chỉ đọc), mới nhất trước. Lọc theo loại và theo khu vực lỗi. */
export default function FeedbackPage() {
  const [type, setType] = useState("");
  const [area, setArea] = useState("");
  const list = useKeysetList((before) => feedbackApi.list({ type, area, before, limit: 20 }), [type, area]);

  return (
    <>
      <PageHeader title="Góp ý và báo lỗi">
        <Select
          label="Loại"
          value={type}
          onChange={setType}
          options={[
            ["", "Tất cả"],
            ["SUGGESTION", "Góp ý"],
            ["BUG", "Báo lỗi"],
          ]}
        />
        <Select label="Khu vực" value={area} onChange={setArea} options={[["", "Tất cả"], ...Object.entries(AREA_LABEL)]} />
      </PageHeader>

      {list.error && <ErrorBox message={list.error} onRetry={list.reload} />}
      <div className="feedback-list">
        {list.items.map((f) => (
          <article key={f.id} className="card">
            <div className="feedback-head">
              {f.type === "BUG" ? <Badge tone="bad">Báo lỗi</Badge> : <Badge tone="info">Góp ý</Badge>}
              {f.areas.map((a) => (
                <Badge key={a}>{label(AREA_LABEL, a)}</Badge>
              ))}
              {f.rating !== null && <span aria-label={`${f.rating} sao`}>{"★".repeat(f.rating) + "☆".repeat(5 - f.rating)}</span>}
              <span className="muted small push-right">{formatDateTime(f.createdAt)}</span>
            </div>
            <p className="feedback-content">{f.content}</p>
            <div className="muted small">
              <Link to={`/users/${f.userId}`}>{f.userName}</Link> · {f.userEmail}
              {f.screenshotUrl && (
                <>
                  {" "}
                  ·{" "}
                  <a href={f.screenshotUrl} target="_blank" rel="noreferrer noopener">
                    Ảnh chụp màn hình
                  </a>
                </>
              )}
            </div>
          </article>
        ))}
      </div>
      {list.loading && list.items.length === 0 && <Loading />}
      {!list.loading && !list.error && list.items.length === 0 && <Empty>Chưa có góp ý nào.</Empty>}
      <LoadMore hasMore={list.hasMore} loading={list.loading} onClick={list.loadMore} />
    </>
  );
}
