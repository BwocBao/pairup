import type { MouseEvent } from "react";

/**
 * Bấm vào chỗ nào của hàng cũng mở được. Bỏ qua khi bấm đúng vào liên kết hoặc nút (chúng tự xử lý, kể cả Ctrl+bấm mở thẻ mới)
 * và khi người dùng đang bôi đen chữ để chép. Bàn phím vẫn dùng liên kết mã số trong hàng.
 */
export function rowClick(open: () => void) {
  return (e: MouseEvent<HTMLTableRowElement>) => {
    if ((e.target as HTMLElement).closest("a, button, input, select")) {
      return;
    }
    if (window.getSelection()?.toString()) {
      return;
    }
    open();
  };
}
