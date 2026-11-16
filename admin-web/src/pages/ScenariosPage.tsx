import { useEffect, useMemo, useState } from "react";
import { scenariosApi } from "../api/endpoints";
import type { AdminScenario, ScenarioInput } from "../api/types";
import { Badge, Empty, ErrorBox, Loading, PageHeader, Select } from "../components/ui";
import { errorMessage, useAsync } from "../hooks";

const LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"];
/** Cùng bộ giá trị với mục tiêu trong hồ sơ người dùng (backend kiểm tra lại). */
const GOALS: [string, string][] = [
  ["DAILY", "Giao tiếp hằng ngày"],
  ["TRAVEL", "Du lịch"],
  ["WORK", "Công việc"],
  ["EXAM", "Thi cử"],
  ["FUN", "Giải trí"],
];
const GOAL_LABEL = Object.fromEntries(GOALS);

const ID_PATTERN = /^[a-z][a-z0-9_]{2,39}$/;
const MINUTES_PATTERN = /^(\d{1,2})-(\d{1,2})$/;
const MAX = { title: 80, role: 120, setting: 1000, learnerGoal: 500, openingLine: 500, phrase: 120 };

/** Mã tự viết thường, bỏ ký tự không hợp lệ (khoảng trắng thành dấu gạch dưới) khi gõ, tối đa 40 ký tự. */
function cleanId(raw: string): string {
  return raw
    .toLowerCase()
    .replace(/\s+/g, "_")
    .replace(/[^a-z0-9_]/g, "")
    .slice(0, 40);
}

/** Mỗi dòng một mẫu câu; bỏ dòng trống và khoảng trắng hai đầu. */
export function parsePhrases(text: string): string[] {
  return text
    .split("\n")
    .map((line) => line.trim())
    .filter((line) => line.length > 0);
}

/** Thời lượng hợp lệ: "thấp-cao" phút, thấp từ 1, không lớn hơn cao, cao tối đa 60. */
export function validMinutes(value: string): boolean {
  const m = MINUTES_PATTERN.exec(value.trim());
  if (!m) {
    return false;
  }
  const low = Number(m[1]);
  const high = Number(m[2]);
  return low >= 1 && low <= high && high <= 60;
}

function within(text: string, max: number): boolean {
  const n = text.trim().length;
  return n >= 1 && n <= max;
}

interface DialogProps {
  /** null = thêm kịch bản mới; có giá trị = sửa kịch bản đó (không đổi được mã). */
  scenario: AdminScenario | null;
  onCancel: () => void;
  onSaved: (scenario: AdminScenario) => void;
}

/** Hộp thêm hoặc sửa kịch bản. Lỗi từ backend (ví dụ mã đã có) hiện ngay trong hộp, hộp không đóng. */
function ScenarioDialog({ scenario, onCancel, onSaved }: DialogProps) {
  const [id, setId] = useState(scenario?.id ?? "");
  const [title, setTitle] = useState(scenario?.title ?? "");
  const [level, setLevel] = useState(scenario?.level ?? "A2");
  const [goals, setGoals] = useState<string[]>(scenario?.goals ?? []);
  const [role, setRole] = useState(scenario?.role ?? "");
  const [setting, setSetting] = useState(scenario?.setting ?? "");
  const [learnerGoal, setLearnerGoal] = useState(scenario?.learnerGoal ?? "");
  const [openingLine, setOpeningLine] = useState(scenario?.openingLine ?? "");
  const [phrasesText, setPhrasesText] = useState((scenario?.suggestedPhrases ?? []).join("\n"));
  const [minutes, setMinutes] = useState(scenario?.estimatedMinutes ?? "5-10");
  const [active, setActive] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const phrases = parsePhrases(phrasesText);
  const phrasesOk = phrases.length >= 3 && phrases.length <= 5 && phrases.every((p) => p.length <= MAX.phrase);
  const valid =
    (scenario !== null || ID_PATTERN.test(id)) &&
    within(title, MAX.title) &&
    goals.length >= 1 &&
    within(role, MAX.role) &&
    within(setting, MAX.setting) &&
    within(learnerGoal, MAX.learnerGoal) &&
    within(openingLine, MAX.openingLine) &&
    phrasesOk &&
    validMinutes(minutes);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !busy) {
        onCancel();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [busy, onCancel]);

  const toggleGoal = (goal: string) => setGoals((list) => (list.includes(goal) ? list.filter((g) => g !== goal) : [...list, goal]));

  const submit = async () => {
    setBusy(true);
    setError(null);
    const input: ScenarioInput = {
      title: title.trim(),
      level,
      goals,
      role: role.trim(),
      setting: setting.trim(),
      learnerGoal: learnerGoal.trim(),
      openingLine: openingLine.trim(),
      suggestedPhrases: phrases,
      estimatedMinutes: minutes.trim(),
    };
    try {
      const saved = scenario ? await scenariosApi.update(scenario.id, input) : await scenariosApi.create({ id, ...input, active });
      onSaved(saved);
    } catch (e) {
      setError(errorMessage(e));
      setBusy(false);
    }
  };

  return (
    <div className="modal-backdrop" role="presentation">
      <div className="modal modal-wide" role="dialog" aria-modal="true" aria-labelledby="scenario-dialog-title">
        <h2 id="scenario-dialog-title">{scenario ? `Sửa kịch bản ${scenario.id}` : "Thêm kịch bản"}</h2>
        <p className="muted small">Các ô chữ viết bằng tiếng Anh, vì được thay vào lời dặn cho gia sư AI.</p>

        {!scenario && (
          <label className="field">
            <span>Mã kịch bản</span>
            <input value={id} onChange={(e) => setId(cleanId(e.target.value))} placeholder="booking_a_taxi" autoFocus />
            <span className="muted small">3 đến 40 ký tự: chữ thường, số, dấu gạch dưới, bắt đầu bằng chữ cái. Không đổi được sau khi tạo.</span>
          </label>
        )}
        <label className="field">
          <span>Tên kịch bản</span>
          <input value={title} onChange={(e) => setTitle(e.target.value)} maxLength={MAX.title} placeholder="Booking a taxi" autoFocus={scenario !== null} />
        </label>
        <label className="field">
          <span>Mức khó</span>
          <select value={level} onChange={(e) => setLevel(e.target.value)}>
            {LEVELS.map((l) => (
              <option key={l} value={l}>
                {l}
              </option>
            ))}
          </select>
        </label>
        <fieldset className="field" style={{ border: 0, padding: 0 }}>
          <span>Mục tiêu liên quan (chọn ít nhất một)</span>
          <div className="check-row">
            {GOALS.map(([value, text]) => (
              <label key={value} className="check">
                <input type="checkbox" checked={goals.includes(value)} onChange={() => toggleGoal(value)} />
                {text}
              </label>
            ))}
          </div>
        </fieldset>
        <label className="field">
          <span>Vai gia sư AI đóng</span>
          <input value={role} onChange={(e) => setRole(e.target.value)} maxLength={MAX.role} placeholder="a taxi driver" />
        </label>
        <label className="field">
          <span>Bối cảnh</span>
          <textarea rows={2} value={setting} onChange={(e) => setSetting(e.target.value)} maxLength={MAX.setting} placeholder="The learner needs a taxi to get to the airport." />
        </label>
        <label className="field">
          <span>Việc người học cần làm</span>
          <textarea rows={2} value={learnerGoal} onChange={(e) => setLearnerGoal(e.target.value)} maxLength={MAX.learnerGoal} placeholder="Say where you want to go and ask about the price." />
        </label>
        <label className="field">
          <span>Câu mở đầu của AI</span>
          <textarea rows={2} value={openingLine} onChange={(e) => setOpeningLine(e.target.value)} maxLength={MAX.openingLine} placeholder="Hello! Where would you like to go?" />
        </label>
        <label className="field">
          <span>Mẫu câu gợi ý (mỗi dòng một câu, từ 3 đến 5 câu)</span>
          <textarea rows={5} value={phrasesText} onChange={(e) => setPhrasesText(e.target.value)} placeholder={"To the airport, please.\nHow much will it cost?\nPlease stop here."} />
          <span className={phrasesOk ? "muted small" : "small"} role="status">
            Đang có {phrases.length} câu
          </span>
        </label>
        <label className="field">
          <span>Thời lượng dự kiến (phút, dạng thấp-cao)</span>
          <input value={minutes} onChange={(e) => setMinutes(e.target.value)} maxLength={5} placeholder="5-10" />
        </label>
        {!scenario && (
          <label className="check">
            <input type="checkbox" checked={active} onChange={(e) => setActive(e.target.checked)} />
            Hiện ngay ở app (bỏ chọn để soạn trước, hiện sau)
          </label>
        )}

        {error && (
          <div className="error-box" role="alert">
            {error}
          </div>
        )}
        <div className="modal-actions">
          <button className="btn" onClick={onCancel} disabled={busy}>
            Hủy
          </button>
          <button className="btn btn-primary" onClick={() => void submit()} disabled={!valid || busy}>
            {busy ? "Đang lưu..." : scenario ? "Lưu" : "Thêm"}
          </button>
        </div>
      </div>
    </div>
  );
}

/** Mức khó tăng dần rồi theo tên, giống thứ tự server trả về. */
function sortScenarios(list: AdminScenario[]): AdminScenario[] {
  return [...list].sort((a, b) => a.level.localeCompare(b.level) || a.title.localeCompare(b.title));
}

/**
 * Kịch bản luyện với gia sư AI: xem, thêm, sửa, ẩn hoặc hiện lại. Nội dung do admin tự viết. App Android đọc danh sách từ server nên thay đổi ở đây
 * có hiệu lực ngay. Không có nút xóa: kịch bản đã được dùng thì chỉ ẩn (xem docs/admin-web.md).
 */
export default function ScenariosPage() {
  const loaded = useAsync(() => scenariosApi.list(), []);
  const [items, setItems] = useState<AdminScenario[]>([]);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [dialog, setDialog] = useState<{ scenario: AdminScenario | null } | null>(null);
  const [query, setQuery] = useState("");
  const [levelFilter, setLevelFilter] = useState("");
  const [statusFilter, setStatusFilter] = useState("");

  useEffect(() => {
    if (loaded.data) {
      setItems(sortScenarios(loaded.data.items));
    }
  }, [loaded.data]);

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    return items.filter(
      (s) =>
        (q === "" || s.title.toLowerCase().includes(q) || s.id.includes(q)) &&
        (levelFilter === "" || s.level === levelFilter) &&
        (statusFilter === "" || (statusFilter === "active") === s.active),
    );
  }, [items, query, levelFilter, statusFilter]);

  const toggleActive = async (s: AdminScenario) => {
    setBusyId(s.id);
    setActionError(null);
    try {
      const updated = await scenariosApi.update(s.id, { active: !s.active });
      setItems((list) => list.map((x) => (x.id === updated.id ? updated : x)));
    } catch (e) {
      setActionError(errorMessage(e));
    } finally {
      setBusyId(null);
    }
  };

  const saved = (s: AdminScenario) => {
    setItems((list) => sortScenarios(list.some((x) => x.id === s.id) ? list.map((x) => (x.id === s.id ? s : x)) : [...list, s]));
    setDialog(null);
  };

  return (
    <>
      <PageHeader title="Kịch bản luyện với AI">
        <button className="btn btn-primary" onClick={() => setDialog({ scenario: null })}>
          Thêm kịch bản
        </button>
      </PageHeader>
      <p className="muted">
        Danh sách tình huống người dùng chọn khi luyện nói với gia sư AI. Thay đổi có hiệu lực ngay, không cần cập nhật app. Kịch bản đã ẩn không hiện ở app; buổi luyện đã có không bị ảnh
        hưởng. Đây là danh sách riêng với "Chủ đề" của màn ghép cặp.
      </p>

      <div className="toolbar" style={{ display: "flex", flexWrap: "wrap", gap: 12, alignItems: "center", marginBottom: 12 }}>
        <input
          className="search"
          type="search"
          aria-label="Tìm kịch bản"
          placeholder="Tìm theo tên hoặc mã"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
        />
        <Select label="Mức" value={levelFilter} onChange={setLevelFilter} options={[["", "Tất cả"], ...LEVELS.map((l): [string, string] => [l, l])]} />
        <Select
          label="Trạng thái"
          value={statusFilter}
          onChange={setStatusFilter}
          options={[
            ["", "Tất cả"],
            ["active", "Đang hiện"],
            ["hidden", "Đã ẩn"],
          ]}
        />
        {items.length > 0 && (
          <span className="muted small" role="status">
            {visible.length} / {items.length} kịch bản
          </span>
        )}
      </div>

      {loaded.error && <ErrorBox message={loaded.error} onRetry={loaded.reload} />}
      {actionError && <ErrorBox message={actionError} />}
      {loaded.loading && items.length === 0 && <Loading />}
      {!loaded.loading && !loaded.error && items.length === 0 && <Empty>Chưa có kịch bản nào.</Empty>}
      {items.length > 0 && visible.length === 0 && <Empty>Không có kịch bản nào khớp bộ lọc.</Empty>}

      {visible.length > 0 && (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Kịch bản</th>
                <th>Mức</th>
                <th>Mục tiêu</th>
                <th>Thời lượng</th>
                <th>Trạng thái</th>
                <th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {visible.map((s) => {
                const busy = busyId === s.id;
                return (
                  <tr key={s.id}>
                    <td>
                      {s.title}
                      <div className="muted small">{s.id}</div>
                    </td>
                    <td>{s.level}</td>
                    <td>{s.goals.map((g) => GOAL_LABEL[g] ?? g).join(", ")}</td>
                    <td>{s.estimatedMinutes} phút</td>
                    <td>{s.active ? <Badge tone="good">Đang hiện</Badge> : <Badge tone="warn">Đã ẩn</Badge>}</td>
                    <td>
                      <button className="btn btn-small" aria-label={`Sửa ${s.title}`} disabled={busy} onClick={() => setDialog({ scenario: s })}>
                        Sửa
                      </button>{" "}
                      <button className="btn btn-small" aria-label={`${s.active ? "Ẩn" : "Hiện lại"} ${s.title}`} disabled={busy} onClick={() => void toggleActive(s)}>
                        {s.active ? "Ẩn" : "Hiện lại"}
                      </button>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      {dialog && <ScenarioDialog scenario={dialog.scenario} onCancel={() => setDialog(null)} onSaved={saved} />}
    </>
  );
}
