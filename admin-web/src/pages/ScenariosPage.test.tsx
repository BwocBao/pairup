import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../api/client";
import type { AdminScenario } from "../api/types";
import ScenariosPage, { parsePhrases, validMinutes } from "./ScenariosPage";

const list = vi.fn();
const create = vi.fn();
const update = vi.fn();
vi.mock("../api/endpoints", () => ({
  scenariosApi: {
    list: () => list(),
    create: (body: unknown) => create(body),
    update: (id: string, body: unknown) => update(id, body),
  },
}));

function scenario(id: string, level: string, over: Partial<AdminScenario> = {}): AdminScenario {
  return {
    id,
    title: `Tên ${id}`,
    level,
    goals: ["DAILY"],
    role: "a waiter",
    setting: "At a restaurant.",
    learnerGoal: "Order food.",
    openingLine: "Hello!",
    suggestedPhrases: ["One", "Two", "Three"],
    estimatedMinutes: "5-10",
    active: true,
    ...over,
  };
}

/** Các dòng dữ liệu của bảng (bỏ dòng tiêu đề). */
function rows() {
  return screen.getAllByRole("row").slice(1);
}

/** Điền một biểu mẫu hợp lệ vào hộp thoại đang mở (mã chỉ điền khi có ô mã). */
async function fillValid(dialog: HTMLElement, id = "booking_a_taxi") {
  if (within(dialog).queryByLabelText(/^Mã kịch bản/)) {
    await userEvent.type(within(dialog).getByLabelText(/^Mã kịch bản/), id);
  }
  await userEvent.type(within(dialog).getByLabelText("Tên kịch bản"), "Booking a taxi");
  await userEvent.click(within(dialog).getByLabelText("Du lịch"));
  await userEvent.type(within(dialog).getByLabelText("Vai gia sư AI đóng"), "a taxi driver");
  await userEvent.type(within(dialog).getByLabelText("Bối cảnh"), "The learner needs a taxi.");
  await userEvent.type(within(dialog).getByLabelText("Việc người học cần làm"), "Say where to go.");
  await userEvent.type(within(dialog).getByLabelText("Câu mở đầu của AI"), "Where to?");
  await userEvent.type(within(dialog).getByLabelText(/Mẫu câu gợi ý/), "To the airport.{Enter}How much?{Enter}Stop here.");
}

describe("hàm kiểm tra", () => {
  it("parsePhrases: mỗi dòng một câu, bỏ dòng trống và khoảng trắng hai đầu", () => {
    expect(parsePhrases("  a \n\n b\n   \nc  ")).toEqual(["a", "b", "c"]);
    expect(parsePhrases("")).toEqual([]);
  });

  it.each([
    ["5-10", true],
    [" 5-10 ", true],
    ["1-60", true],
    ["3-3", true],
    ["10-5", false],
    ["0-5", false],
    ["5-61", false],
    ["5", false],
    ["abc", false],
    ["5 - 10", false],
    ["", false],
  ])("validMinutes(%j) = %s", (value, expected) => {
    expect(validMinutes(value)).toBe(expected);
  });
});

describe("ScenariosPage", () => {
  beforeEach(() => {
    list.mockReset();
    create.mockReset();
    update.mockReset();
  });

  it("hiện kịch bản với tên, mã, mức, mục tiêu, thời lượng và trạng thái; kịch bản đã ẩn có nhãn riêng", async () => {
    list.mockResolvedValue({
      items: [scenario("order", "A2", { goals: ["DAILY", "TRAVEL"], estimatedMinutes: "3-5" }), scenario("old", "B1", { active: false })],
    });
    render(<ScenariosPage />);

    await screen.findByText("Tên order");
    const [first, second] = rows();
    expect(within(first).getByText("order")).toBeInTheDocument();
    expect(within(first).getByText("A2")).toBeInTheDocument();
    expect(within(first).getByText("Giao tiếp hằng ngày, Du lịch")).toBeInTheDocument();
    expect(within(first).getByText("3-5 phút")).toBeInTheDocument();
    expect(within(first).getByText("Đang hiện")).toBeInTheDocument();
    expect(within(second).getByText("Đã ẩn")).toBeInTheDocument();
    expect(within(second).getByRole("button", { name: "Hiện lại Tên old" })).toBeInTheDocument();
    expect(screen.getByText("2 / 2 kịch bản")).toBeInTheDocument();
  });

  it("lọc theo từ khóa (tên hoặc mã), mức và trạng thái; không khớp thì báo trống", async () => {
    list.mockResolvedValue({
      items: [scenario("a1_intro", "A1"), scenario("b1_doctor", "B1", { title: "Seeing a doctor" }), scenario("b1_old", "B1", { active: false })],
    });
    render(<ScenariosPage />);
    await screen.findByText("Seeing a doctor");

    await userEvent.type(screen.getByLabelText("Tìm kịch bản"), "DOCTOR");
    expect(rows()).toHaveLength(1);
    expect(screen.getByText("1 / 3 kịch bản")).toBeInTheDocument();

    await userEvent.clear(screen.getByLabelText("Tìm kịch bản"));
    await userEvent.type(screen.getByLabelText("Tìm kịch bản"), "a1_");
    expect(rows()).toHaveLength(1);
    expect(within(rows()[0]).getByText("A1")).toBeInTheDocument();

    await userEvent.clear(screen.getByLabelText("Tìm kịch bản"));
    await userEvent.selectOptions(screen.getByLabelText("Mức"), "B1");
    expect(rows()).toHaveLength(2);
    await userEvent.selectOptions(screen.getByLabelText("Trạng thái"), "hidden");
    expect(rows()).toHaveLength(1);
    expect(screen.getByText("Tên b1_old")).toBeInTheDocument();

    await userEvent.selectOptions(screen.getByLabelText("Mức"), "C2");
    expect(await screen.findByText("Không có kịch bản nào khớp bộ lọc.")).toBeInTheDocument();
  });

  it("ẩn rồi hiện lại: gửi active đảo ngược và cập nhật nhãn trạng thái ngay trong dòng", async () => {
    list.mockResolvedValue({ items: [scenario("a", "A1")] });
    update.mockResolvedValueOnce(scenario("a", "A1", { active: false })).mockResolvedValueOnce(scenario("a", "A1", { active: true }));
    render(<ScenariosPage />);
    await screen.findByText("Tên a");

    await userEvent.click(screen.getByRole("button", { name: "Ẩn Tên a" }));
    await waitFor(() => expect(within(rows()[0]).getByText("Đã ẩn")).toBeInTheDocument());
    expect(update).toHaveBeenLastCalledWith("a", { active: false });

    await userEvent.click(screen.getByRole("button", { name: "Hiện lại Tên a" }));
    await waitFor(() => expect(within(rows()[0]).getByText("Đang hiện")).toBeInTheDocument());
    expect(update).toHaveBeenLastCalledWith("a", { active: true });
  });

  it("ẩn lỗi thì báo lý do phía trên bảng và giữ nguyên trạng thái cũ", async () => {
    list.mockResolvedValue({ items: [scenario("a", "A1")] });
    update.mockRejectedValue(new ApiError(404, "SCENARIO_NOT_FOUND", "Không có kịch bản này"));
    render(<ScenariosPage />);
    await screen.findByText("Tên a");

    await userEvent.click(screen.getByRole("button", { name: "Ẩn Tên a" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Không có kịch bản này");
    expect(within(rows()[0]).getByText("Đang hiện")).toBeInTheDocument();
  });

  it("thêm kịch bản: mã tự viết thường và bỏ ký tự lạ, chỉ bấm Thêm được khi đủ hợp lệ, gửi đúng nội dung, dòng mới vào đúng thứ tự", async () => {
    list.mockResolvedValue({ items: [scenario("a1_intro", "A1"), scenario("b1_doctor", "B1")] });
    create.mockImplementation(async (body: AdminScenario) => ({ ...body, active: body.active ?? true }));
    render(<ScenariosPage />);
    await screen.findByText("Tên a1_intro");

    await userEvent.click(screen.getByRole("button", { name: "Thêm kịch bản" }));
    const dialog = await screen.findByRole("dialog");
    const submit = within(dialog).getByRole("button", { name: "Thêm" });
    expect(submit).toBeDisabled();

    await userEvent.type(within(dialog).getByLabelText(/^Mã kịch bản/), "Book ing!");
    expect(within(dialog).getByLabelText(/^Mã kịch bản/)).toHaveValue("book_ing");
    await userEvent.clear(within(dialog).getByLabelText(/^Mã kịch bản/));
    await fillValid(dialog);
    expect(submit).toBeEnabled();
    await userEvent.click(submit);

    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(create).toHaveBeenCalledWith({
      id: "booking_a_taxi",
      title: "Booking a taxi",
      level: "A2",
      goals: ["TRAVEL"],
      role: "a taxi driver",
      setting: "The learner needs a taxi.",
      learnerGoal: "Say where to go.",
      openingLine: "Where to?",
      suggestedPhrases: ["To the airport.", "How much?", "Stop here."],
      estimatedMinutes: "5-10",
      active: true,
    });
    // mức A2 nằm giữa A1 và B1
    expect(within(rows()[1]).getByText("Booking a taxi")).toBeInTheDocument();
    expect(rows()).toHaveLength(3);
  });

  it("bỏ chọn \"Hiện ngay ở app\" thì tạo ở trạng thái ẩn", async () => {
    list.mockResolvedValue({ items: [] });
    create.mockImplementation(async (body: AdminScenario) => body);
    render(<ScenariosPage />);
    await screen.findByText("Chưa có kịch bản nào.");

    await userEvent.click(screen.getByRole("button", { name: "Thêm kịch bản" }));
    const dialog = await screen.findByRole("dialog");
    await fillValid(dialog);
    await userEvent.click(within(dialog).getByLabelText(/Hiện ngay ở app/));
    await userEvent.click(within(dialog).getByRole("button", { name: "Thêm" }));

    await waitFor(() => expect(create).toHaveBeenCalled());
    expect(create.mock.calls[0][0]).toMatchObject({ id: "booking_a_taxi", active: false });
    await waitFor(() => expect(within(rows()[0]).getByText("Đã ẩn")).toBeInTheDocument());
  });

  it("chưa hợp lệ thì khóa nút Thêm: thiếu mục tiêu, ít hơn 3 hoặc nhiều hơn 5 mẫu câu, thời lượng sai, mã quá ngắn", async () => {
    list.mockResolvedValue({ items: [] });
    render(<ScenariosPage />);
    await screen.findByText("Chưa có kịch bản nào.");
    await userEvent.click(screen.getByRole("button", { name: "Thêm kịch bản" }));
    const dialog = await screen.findByRole("dialog");
    const submit = within(dialog).getByRole("button", { name: "Thêm" });
    await fillValid(dialog);
    expect(submit).toBeEnabled();

    // bỏ mục tiêu duy nhất
    await userEvent.click(within(dialog).getByLabelText("Du lịch"));
    expect(submit).toBeDisabled();
    await userEvent.click(within(dialog).getByLabelText("Du lịch"));
    expect(submit).toBeEnabled();

    // mẫu câu: xóa một câu còn 2, rồi thêm lên 6
    const phrases = within(dialog).getByLabelText(/Mẫu câu gợi ý/);
    await userEvent.type(phrases, "{Backspace>11/}");
    expect(within(dialog).getByText("Đang có 2 câu")).toBeInTheDocument();
    expect(submit).toBeDisabled();
    await userEvent.type(phrases, "{Enter}c{Enter}d{Enter}e{Enter}f");
    expect(within(dialog).getByText("Đang có 6 câu")).toBeInTheDocument();
    expect(submit).toBeDisabled();
    await userEvent.type(phrases, "{Backspace>2/}");
    expect(within(dialog).getByText("Đang có 5 câu")).toBeInTheDocument();
    expect(submit).toBeEnabled();

    // thời lượng thấp lớn hơn cao
    const minutes = within(dialog).getByLabelText(/Thời lượng dự kiến/);
    await userEvent.clear(minutes);
    await userEvent.type(minutes, "10-5");
    expect(submit).toBeDisabled();
    await userEvent.clear(minutes);
    await userEvent.type(minutes, "3-5");
    expect(submit).toBeEnabled();

    // mã quá ngắn
    await userEvent.clear(within(dialog).getByLabelText(/^Mã kịch bản/));
    await userEvent.type(within(dialog).getByLabelText(/^Mã kịch bản/), "ab");
    expect(submit).toBeDisabled();
    await userEvent.type(within(dialog).getByLabelText(/^Mã kịch bản/), "c");
    expect(submit).toBeEnabled();
  });

  it("trùng mã: lỗi của server hiện ngay trong hộp và hộp không đóng", async () => {
    list.mockResolvedValue({ items: [scenario("a", "A1")] });
    create.mockRejectedValue(new ApiError(409, "SCENARIO_ID_EXISTS", "Mã kịch bản này đã có"));
    render(<ScenariosPage />);
    await screen.findByText("Tên a");

    await userEvent.click(screen.getByRole("button", { name: "Thêm kịch bản" }));
    const dialog = await screen.findByRole("dialog");
    await fillValid(dialog, "ordering_food");
    await userEvent.click(within(dialog).getByRole("button", { name: "Thêm" }));

    expect(await within(dialog).findByRole("alert")).toHaveTextContent("Mã kịch bản này đã có");
    expect(screen.getByRole("dialog")).toBeInTheDocument();
    expect(rows()).toHaveLength(1);
  });

  it("sửa kịch bản: điền sẵn nội dung, không có ô mã, lưu thì gửi nội dung (không kèm mã hay active) và dòng được cập nhật", async () => {
    list.mockResolvedValue({
      items: [scenario("a", "A1", { title: "Cũ", goals: ["DAILY", "WORK"], suggestedPhrases: ["x1", "x2", "x3", "x4"], estimatedMinutes: "3-5" })],
    });
    update.mockImplementation(async (id: string, body: object) => ({ ...scenario(id, "A1"), ...body }));
    render(<ScenariosPage />);
    await screen.findByText("Cũ");

    await userEvent.click(screen.getByRole("button", { name: "Sửa Cũ" }));
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).queryByLabelText(/^Mã kịch bản/)).not.toBeInTheDocument();
    expect(within(dialog).queryByLabelText(/Hiện ngay ở app/)).not.toBeInTheDocument();
    expect(within(dialog).getByLabelText("Tên kịch bản")).toHaveValue("Cũ");
    expect(within(dialog).getByLabelText("Giao tiếp hằng ngày")).toBeChecked();
    expect(within(dialog).getByLabelText("Công việc")).toBeChecked();
    expect(within(dialog).getByLabelText("Du lịch")).not.toBeChecked();
    expect(within(dialog).getByLabelText(/Mẫu câu gợi ý/)).toHaveValue("x1\nx2\nx3\nx4");
    expect(within(dialog).getByLabelText(/Thời lượng dự kiến/)).toHaveValue("3-5");

    await userEvent.clear(within(dialog).getByLabelText("Tên kịch bản"));
    await userEvent.type(within(dialog).getByLabelText("Tên kịch bản"), "Mới");
    await userEvent.selectOptions(within(dialog).getByLabelText("Mức khó"), "B2");
    await userEvent.click(within(dialog).getByRole("button", { name: "Lưu" }));

    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    const [id, body] = update.mock.calls[0];
    expect(id).toBe("a");
    expect(body).toMatchObject({ title: "Mới", level: "B2", goals: ["DAILY", "WORK"], suggestedPhrases: ["x1", "x2", "x3", "x4"], estimatedMinutes: "3-5" });
    expect(body).not.toHaveProperty("id");
    expect(body).not.toHaveProperty("active");
    expect(screen.getByText("Mới")).toBeInTheDocument();
  });

  it("tải danh sách lỗi thì báo lỗi kèm nút Thử lại, bấm thử lại tải lại", async () => {
    list.mockRejectedValueOnce(new ApiError(500, "INTERNAL", "Lỗi máy chủ")).mockResolvedValueOnce({ items: [scenario("a", "A1")] });
    render(<ScenariosPage />);

    expect(await screen.findByRole("alert")).toHaveTextContent("Lỗi máy chủ");
    await userEvent.click(screen.getByRole("button", { name: "Thử lại" }));

    expect(await screen.findByText("Tên a")).toBeInTheDocument();
  });
});
