import { metricsApi } from "../api/endpoints";
import { Empty, ErrorBox, Loading, PageHeader, Select, StatCard } from "../components/ui";
import { useAsync } from "../hooks";
import { useState } from "react";
import { formatMillis, formatPercent } from "../utils/format";

const DAY_OPTIONS: [string, string][] = [
  ["7", "7 ngày"],
  ["14", "14 ngày"],
  ["30", "30 ngày"],
];

/** Tỉ lệ lỗi lời đáp từ mức này thì cảnh báo (vàng), từ mức cao hơn thì báo đỏ. */
const ERROR_WARN = 0.02;
const ERROR_BAD = 0.1;
/** Dùng từ ngần này của ngân sách lượt gọi mô hình trong ngày thì cảnh báo. */
const BUDGET_WARN = 0.8;

const PROVIDER_LABEL: Record<string, string> = { FREE_API: "API miễn phí (Gemini)", OLLAMA: "Ollama", FAKE: "Bản thử (không phải AI thật)" };

function errorTone(rate: number | null): "good" | "warn" | "bad" | undefined {
  if (rate === null) {
    return undefined;
  }
  return rate >= ERROR_BAD ? "bad" : rate >= ERROR_WARN ? "warn" : "good";
}

/** Trang Gia sư AI: lời đáp (lỗi, độ trễ, TTFT, token), buổi luyện, việc trả JSON (kiểm lỗi, nhận xét), mô hình và phiên bản lời dặn đang dùng, mức dùng hạn mức hôm nay. */
export default function AiPage() {
  const [days, setDays] = useState("7");
  const ai = useAsync(() => metricsApi.ai(Number(days)), [days]);
  const m = ai.data;

  return (
    <>
      <PageHeader title="Gia sư AI">
        <Select label="Khoảng thời gian" value={days} onChange={setDays} options={DAY_OPTIONS} />
        <button className="btn btn-small" onClick={ai.reload}>
          Làm mới
        </button>
      </PageHeader>

      {ai.error && <ErrorBox message={ai.error} onRetry={ai.reload} />}
      {!m && !ai.error && <Loading />}
      {m && (
        <>
          <section className="stat-grid" aria-label="Lời đáp của gia sư">
            <StatCard title="Lời đáp thành công" value={m.replies.done} hint={`${m.replies.cancelled} lượt bị ngắt`} />
            <StatCard title="Tỉ lệ lỗi" value={formatPercent(m.replies.errorRate)} tone={errorTone(m.replies.errorRate)} hint={`${m.replies.failed} lượt gia sư không đáp được`} />
            <StatCard
              title="Độ trễ cả lời đáp"
              value={formatMillis(m.replies.latencyMs.avg)}
              hint={`p50 ${formatMillis(m.replies.latencyMs.p50)} · p95 ${formatMillis(m.replies.latencyMs.p95)}`}
            />
            <StatCard
              title="TTFT (tới đoạn chữ đầu)"
              value={formatMillis(m.replies.ttftMs.avg)}
              hint={`p50 ${formatMillis(m.replies.ttftMs.p50)} · p95 ${formatMillis(m.replies.ttftMs.p95)}`}
            />
            <StatCard title="Token" value={`${m.replies.tokensIn.toLocaleString("vi-VN")} vào`} hint={`${m.replies.tokensOut.toLocaleString("vi-VN")} ra`} />
            <StatCard
              title="Tốc độ sinh"
              value={m.replies.avgTokensPerSecond === null ? "-" : `${m.replies.avgTokensPerSecond.toLocaleString("vi-VN")} token/giây`}
              hint="Tính cả thời gian chờ"
            />
          </section>

          <div className="chart-grid">
            <section className="card">
              <h2>Buổi luyện ({m.days} ngày)</h2>
              <dl className="kv">
                <dt>Tổng số buổi</dt>
                <dd>{m.sessions.total}</dd>
                <dt>Đang chạy</dt>
                <dd>{m.sessions.active}</dd>
                <dt>Người dùng kết thúc</dt>
                <dd>{m.sessions.ended}</dd>
                <dt>Tự đóng vì bỏ quên</dt>
                <dd>{m.sessions.abandoned}</dd>
                <dt>Là tiếp tục buổi cũ</dt>
                <dd>{m.sessions.resumed}</dd>
                <dt>Số người học</dt>
                <dd>{m.sessions.learners}</dd>
                <dt>Số lượt nói trung bình (buổi đã đóng)</dt>
                <dd>{m.sessions.avgTurns ?? "-"}</dd>
              </dl>
            </section>

            <section className="card">
              <h2>Việc trả JSON ({m.days} ngày)</h2>
              <dl className="kv">
                <dt>Kiểm lỗi: xong</dt>
                <dd>{m.corrections.done}</dd>
                <dt>Kiểm lỗi: hỏng</dt>
                <dd>
                  {m.corrections.failed} ({formatPercent(m.corrections.failRate)})
                </dd>
                <dt>Kiểm lỗi: đang chờ</dt>
                <dd>{m.corrections.pending}</dd>
                <dt>Nhận xét cuối buổi: có điểm</dt>
                <dd>{m.feedbacks.ok}</dd>
                <dt>Nhận xét: chưa đủ dữ liệu</dt>
                <dd>{m.feedbacks.insufficient}</dd>
                <dt>Nhận xét: hỏng</dt>
                <dd>
                  {m.feedbacks.failed} ({formatPercent(m.feedbacks.failRate)})
                </dd>
              </dl>
              <p className="muted small">
                "Hỏng" là AI trả sai định dạng hai lần hoặc lỗi hệ thống hết lần thử, nên đây cũng là tỉ lệ JSON không hợp lệ. Câu dưới 3 từ không gọi AI kiểm lỗi nhưng vẫn tính vào "xong".
              </p>
            </section>

            <section className="card" aria-label="Gợi ý và bộ nhớ">
              <h2>Gợi ý và bộ nhớ ({m.days} ngày)</h2>
              <dl className="kv">
                <dt>Gợi ý: lượt gọi mô hình</dt>
                <dd>{m.hints.calls}</dd>
                <dt>Gợi ý: sai định dạng / lỗi</dt>
                <dd>
                  {m.hints.invalid} / {m.hints.error} ({formatPercent(m.hints.failRate)})
                </dd>
                <dt>Gợi ý: hết lượt dùng AI của buổi</dt>
                <dd>{m.hints.limited}</dd>
                <dt>Gợi ý: độ trễ (TB · p95)</dt>
                <dd>
                  {formatMillis(m.hints.latencyMs.avg)} · {formatMillis(m.hints.latencyMs.p95)}
                </dd>
                <dt>Bộ nhớ: lượt gọi mô hình</dt>
                <dd>{m.memory.calls}</dd>
                <dt>Bộ nhớ: sai định dạng / lỗi</dt>
                <dd>
                  {m.memory.invalid} / {m.memory.error} ({formatPercent(m.memory.failRate)})
                </dd>
                <dt>Bộ nhớ: độ trễ (TB · p95)</dt>
                <dd>
                  {formatMillis(m.memory.latencyMs.avg)} · {formatMillis(m.memory.latencyMs.p95)}
                </dd>
              </dl>
              <p className="muted small">
                Mỗi lượt gọi mô hình một dòng; gợi ý thử lại một lần khi sai định dạng nên tính hai lượt. Sai định dạng của bộ nhớ thì giữ bản cũ. Độ trễ chỉ tính lượt mô hình có trả lời. Số liệu chỉ có từ khi hệ
                thống bắt đầu ghi nhật ký này.
              </p>
            </section>

            <section className="card">
              <h2>Mô hình đang trả lời</h2>
              {m.models.length === 0 ? (
                <Empty>Chưa có lời đáp nào trong khoảng này.</Empty>
              ) : (
                <div className="table-wrap">
                  <table>
                    <thead>
                      <tr>
                        <th>Nhà cung cấp</th>
                        <th>Mô hình</th>
                        <th>Lời đáp</th>
                        <th>Độ trễ TB</th>
                        <th>TTFT TB</th>
                      </tr>
                    </thead>
                    <tbody>
                      {m.models.map((x) => (
                        <tr key={`${x.provider}/${x.model}`}>
                          <td>{PROVIDER_LABEL[x.provider] ?? x.provider}</td>
                          <td>{x.model}</td>
                          <td>{x.replies}</td>
                          <td>{formatMillis(x.avgLatencyMs)}</td>
                          <td>{formatMillis(x.avgTtftMs)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
              <p className="muted small">Mô hình dự phòng xuất hiện khi mô hình chính hết hạn mức hoặc lỗi. Chưa có circuit breaker.</p>
            </section>

            <section className="card">
              <h2>Phiên bản lời dặn</h2>
              {m.promptVersions.length === 0 ? (
                <Empty>Chưa có lời đáp nào trong khoảng này.</Empty>
              ) : (
                <div className="table-wrap">
                  <table>
                    <thead>
                      <tr>
                        <th>Phiên bản</th>
                        <th>Lời đáp</th>
                      </tr>
                    </thead>
                    <tbody>
                      {m.promptVersions.map((v) => (
                        <tr key={v.version}>
                          <td>{v.version}</td>
                          <td>{v.replies}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </section>

            <section className="card wide" aria-label="Hạn mức hôm nay">
              <h2>Hạn mức hôm nay</h2>
              <dl className="kv">
                <dt>Số buổi AI hôm nay</dt>
                <dd>{m.quota.sessionsToday}</dd>
                <dt>Hạn mức mỗi người mỗi ngày</dt>
                <dd>{m.quota.perUserDailyLimit} buổi</dd>
                <dt>Người đã dùng hết hạn mức</dt>
                <dd>{m.quota.usersAtLimitToday}</dd>
              </dl>
              <h3>Lượt gọi mô hình hôm nay</h3>
              {m.quota.llmCallsToday.length === 0 ? (
                <Empty>Chưa có lượt gọi mô hình thật nào hôm nay.</Empty>
              ) : (
                <div className="table-wrap">
                  <table>
                    <thead>
                      <tr>
                        <th>Mô hình</th>
                        <th>Đã gọi</th>
                        <th>Ngân sách ngày</th>
                        <th>Đã dùng</th>
                      </tr>
                    </thead>
                    <tbody>
                      {m.quota.llmCallsToday.map((c) => {
                        const used = c.dailyBudget > 0 ? c.calls / c.dailyBudget : null;
                        return (
                          <tr key={c.model} className={used !== null && used >= BUDGET_WARN ? "row-warn" : undefined}>
                            <td>{c.model}</td>
                            <td>{c.calls}</td>
                            <td>{c.dailyBudget}</td>
                            <td>{formatPercent(used)}</td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              )}
              <p className="muted small">
                Lượt gọi mô hình đếm theo ngày Thái Bình Dương (như hạn mức của Google), khác ngày Việt Nam của các số liệu còn lại. Mỗi lượt gọi gợi ý, bộ nhớ, kiểm lỗi, đáp lời và nhận xét đều đã được đếm vào số lượt này.
              </p>
            </section>
          </div>
        </>
      )}
    </>
  );
}
