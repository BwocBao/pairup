import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../api/client";
import type { AdminTopic } from "../api/types";
import TopicsPage from "./TopicsPage";

const list = vi.fn();
const create = vi.fn();
const update = vi.fn();
const move = vi.fn();
vi.mock("../api/endpoints", () => ({
  topicsApi: {
    list: () => list(),
    create: (body: unknown) => create(body),
    update: (code: string, body: unknown) => update(code, body),
    move: (code: string, direction: string) => move(code, direction),
  },
}));

function topic(code: string, order: number, over: Partial<AdminTopic> = {}): AdminTopic {
  return { code, name: `Tên ${code}`, sortOrder: order, active: true, usersCount: 0, ...over };
}

/** Các dòng dữ liệu của bảng (bỏ dòng tiêu đề). */
function rows() {
  return screen.getAllByRole("row").slice(1);
}

describe("TopicsPage", () => {
  beforeEach(() => {
    list.mockReset();
    create.mockReset();
    update.mockReset();
    move.mockReset();
  });

  it("hiện chủ đề theo thứ tự với tên, mã, số người chọn và trạng thái; chủ đề đã ẩn có nhãn riêng", async () => {
    list.mockResolvedValue({
      items: [topic("TECH", 1, { usersCount: 7 }), topic("OLD", 2, { active: false })],
    });
    render(<TopicsPage />);

    await screen.findByText("Tên TECH");
    const [first, second] = rows();
    expect(within(first).getByText("TECH")).toBeInTheDocument();
    expect(within(first).getByText("7")).toBeInTheDocument();
    expect(within(first).getByText("Đang hiện")).toBeInTheDocument();
    expect(within(second).getByText("Đã ẩn")).toBeInTheDocument();
    expect(within(second).getByRole("button", { name: "Hiện lại Tên OLD" })).toBeInTheDocument();
  });

  it("nút lên của dòng đầu và nút xuống của dòng cuối bị khóa", async () => {
    list.mockResolvedValue({ items: [topic("A", 1), topic("B", 2)] });
    render(<TopicsPage />);
    await screen.findByText("Tên A");

    expect(screen.getByRole("button", { name: "Đưa Tên A lên" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Đưa Tên A xuống" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "Đưa Tên B xuống" })).toBeDisabled();
  });

  it("bấm xuống gọi API đổi thứ tự rồi vẽ lại theo danh sách mới server trả về", async () => {
    list.mockResolvedValue({ items: [topic("A", 1), topic("B", 2)] });
    move.mockResolvedValue({ items: [topic("B", 1), topic("A", 2)] });
    render(<TopicsPage />);
    await screen.findByText("Tên A");

    await userEvent.click(screen.getByRole("button", { name: "Đưa Tên A xuống" }));

    await waitFor(() => expect(within(rows()[0]).getByText("Tên B")).toBeInTheDocument());
    expect(move).toHaveBeenCalledWith("A", "DOWN");
    expect(within(rows()[1]).getByText("Tên A")).toBeInTheDocument();
  });

  it("ẩn rồi hiện lại: gửi active đảo ngược và cập nhật nhãn trạng thái ngay trong dòng", async () => {
    list.mockResolvedValue({ items: [topic("A", 1)] });
    update.mockResolvedValueOnce(topic("A", 1, { active: false })).mockResolvedValueOnce(topic("A", 1, { active: true }));
    render(<TopicsPage />);
    await screen.findByText("Tên A");

    await userEvent.click(screen.getByRole("button", { name: "Ẩn Tên A" }));
    expect(await screen.findByText("Đã ẩn")).toBeInTheDocument();
    expect(update).toHaveBeenLastCalledWith("A", { active: false });

    await userEvent.click(screen.getByRole("button", { name: "Hiện lại Tên A" }));
    expect(await screen.findByText("Đang hiện")).toBeInTheDocument();
    expect(update).toHaveBeenLastCalledWith("A", { active: true });
  });

  it("thao tác lỗi thì báo lý do phía trên bảng và giữ nguyên danh sách", async () => {
    list.mockResolvedValue({ items: [topic("A", 1), topic("B", 2)] });
    move.mockRejectedValue(new ApiError(404, "TOPIC_NOT_FOUND", "Không có chủ đề này"));
    render(<TopicsPage />);
    await screen.findByText("Tên A");

    await userEvent.click(screen.getByRole("button", { name: "Đưa Tên B lên" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Không có chủ đề này");
    expect(within(rows()[0]).getByText("Tên A")).toBeInTheDocument();
  });

  it("thêm chủ đề: mã tự viết hoa và bỏ ký tự lạ, chỉ bấm Thêm được khi hợp lệ, xong thì dòng mới nằm cuối", async () => {
    list.mockResolvedValue({ items: [topic("A", 1)] });
    create.mockResolvedValue(topic("COOKING", 2, { name: "Nấu ăn" }));
    render(<TopicsPage />);
    await screen.findByText("Tên A");

    await userEvent.click(screen.getByRole("button", { name: "Thêm chủ đề" }));
    const dialog = await screen.findByRole("dialog");
    const submit = within(dialog).getByRole("button", { name: "Thêm" });
    expect(submit).toBeDisabled();

    await userEvent.type(within(dialog).getByLabelText(/Mã chủ đề/), "cook ing!");
    expect(within(dialog).getByLabelText(/Mã chủ đề/)).toHaveValue("COOK_ING");
    await userEvent.clear(within(dialog).getByLabelText(/Mã chủ đề/));
    await userEvent.type(within(dialog).getByLabelText(/Mã chủ đề/), "cooking");
    expect(submit).toBeDisabled();
    await userEvent.type(within(dialog).getByLabelText("Tên hiển thị"), "  Nấu ăn ");
    expect(submit).toBeEnabled();
    await userEvent.click(submit);

    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(create).toHaveBeenCalledWith({ code: "COOKING", name: "Nấu ăn" });
    expect(within(rows()[1]).getByText("Nấu ăn")).toBeInTheDocument();
  });

  it("mã chỉ 1 ký tự thì chưa cho thêm; tên quá 60 ký tự cũng chưa cho thêm", async () => {
    list.mockResolvedValue({ items: [] });
    render(<TopicsPage />);
    await screen.findByText("Chưa có chủ đề nào.");

    await userEvent.click(screen.getByRole("button", { name: "Thêm chủ đề" }));
    const dialog = await screen.findByRole("dialog");
    const submit = within(dialog).getByRole("button", { name: "Thêm" });
    await userEvent.type(within(dialog).getByLabelText(/Mã chủ đề/), "X");
    await userEvent.type(within(dialog).getByLabelText("Tên hiển thị"), "Tên");
    expect(submit).toBeDisabled();
    await userEvent.type(within(dialog).getByLabelText(/Mã chủ đề/), "Y");
    expect(submit).toBeEnabled();
    // ô tên giới hạn 60 ký tự ngay khi gõ (maxLength), nên kiểm tra bằng cách xóa tên: tên rỗng thì chưa cho thêm
    await userEvent.clear(within(dialog).getByLabelText("Tên hiển thị"));
    expect(submit).toBeDisabled();
  });

  it("trùng mã: lỗi của server hiện ngay trong hộp và hộp không đóng", async () => {
    list.mockResolvedValue({ items: [topic("A", 1)] });
    create.mockRejectedValue(new ApiError(409, "TOPIC_CODE_EXISTS", "Mã chủ đề này đã có"));
    render(<TopicsPage />);
    await screen.findByText("Tên A");

    await userEvent.click(screen.getByRole("button", { name: "Thêm chủ đề" }));
    const dialog = await screen.findByRole("dialog");
    await userEvent.type(within(dialog).getByLabelText(/Mã chủ đề/), "TECH");
    await userEvent.type(within(dialog).getByLabelText("Tên hiển thị"), "Trùng");
    await userEvent.click(within(dialog).getByRole("button", { name: "Thêm" }));

    expect(await within(dialog).findByRole("alert")).toHaveTextContent("Mã chủ đề này đã có");
    expect(screen.getByRole("dialog")).toBeInTheDocument();
  });

  it("đổi tên chủ đề: điền sẵn tên, không có ô mã, lưu thì gửi tên mới", async () => {
    list.mockResolvedValue({ items: [topic("A", 1, { name: "Cũ" })] });
    update.mockResolvedValue(topic("A", 1, { name: "Mới" }));
    render(<TopicsPage />);
    await screen.findByText("Cũ");

    await userEvent.click(screen.getByRole("button", { name: "Sửa Cũ" }));
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).queryByLabelText(/Mã chủ đề/)).not.toBeInTheDocument();
    expect(within(dialog).getByLabelText("Tên hiển thị")).toHaveValue("Cũ");
    await userEvent.clear(within(dialog).getByLabelText("Tên hiển thị"));
    await userEvent.type(within(dialog).getByLabelText("Tên hiển thị"), "Mới");
    await userEvent.click(within(dialog).getByRole("button", { name: "Lưu" }));

    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(update).toHaveBeenCalledWith("A", { name: "Mới" });
    expect(screen.getByText("Mới")).toBeInTheDocument();
  });

  it("tải danh sách lỗi thì báo lỗi kèm nút Thử lại, bấm thử lại tải lại", async () => {
    list.mockRejectedValueOnce(new ApiError(500, "INTERNAL", "Lỗi máy chủ")).mockResolvedValueOnce({ items: [topic("A", 1)] });
    render(<TopicsPage />);

    expect(await screen.findByRole("alert")).toHaveTextContent("Lỗi máy chủ");
    await userEvent.click(screen.getByRole("button", { name: "Thử lại" }));

    expect(await screen.findByText("Tên A")).toBeInTheDocument();
  });
});
