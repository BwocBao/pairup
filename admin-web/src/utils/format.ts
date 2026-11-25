// Hàm định dạng hiển thị (tiếng Việt, giờ Việt Nam).

const ZONE = "Asia/Ho_Chi_Minh";

/** "07/11/2026 14:05" (giờ Việt Nam); "-" nếu rỗng. */
export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) {
    return "-";
  }
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) {
    return "-";
  }
  return new Intl.DateTimeFormat("vi-VN", {
    timeZone: ZONE,
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
    hour12: false,
  }).format(d);
}

/** "07/11" từ "2026-11-07" (nhãn trục biểu đồ). */
export function shortDate(isoDate: string): string {
  const [, month, day] = isoDate.split("-");
  return `${day}/${month}`;
}

/** 3725 giây thành "1 giờ 2 phút"; 125 thành "2 phút 5 giây"; 40 thành "40 giây"; rỗng thành "-". */
export function formatDuration(seconds: number | null | undefined): string {
  if (seconds === null || seconds === undefined) {
    return "-";
  }
  const total = Math.max(0, Math.round(seconds));
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = total % 60;
  if (h > 0) {
    return m > 0 ? `${h} giờ ${m} phút` : `${h} giờ`;
  }
  if (m > 0) {
    return s > 0 ? `${m} phút ${s} giây` : `${m} phút`;
  }
  return `${s} giây`;
}

/** 850 thành "850 ms"; 1450 thành "1,45 giây"; 12000 thành "12 giây"; null thành "-". */
export function formatMillis(ms: number | null | undefined): string {
  if (ms === null || ms === undefined) {
    return "-";
  }
  if (ms < 1000) {
    return `${Math.round(ms)} ms`;
  }
  return `${(ms / 1000).toLocaleString("vi-VN", { maximumFractionDigits: 2 })} giây`;
}

/** 0.625 thành "62,5%"; null thành "-". */
export function formatPercent(rate: number | null | undefined): string {
  if (rate === null || rate === undefined) {
    return "-";
  }
  return `${(rate * 100).toLocaleString("vi-VN", { maximumFractionDigits: 1 })}%`;
}

export const REASON_LABEL: Record<string, string> = {
  INSULT: "Xúc phạm",
  HARASSMENT: "Quấy rối",
  SPAM: "Spam",
  OTHER: "Khác",
};

export const REPORT_STATUS_LABEL: Record<string, string> = {
  PENDING: "Chờ xử lý",
  RESOLVED: "Đã xác nhận vi phạm",
  IGNORED: "Đã bỏ qua",
};

export const ACTION_LABEL: Record<string, string> = {
  BAN_USER: "Khóa tài khoản",
  UNBAN_USER: "Mở khóa tài khoản",
  RESOLVE_REPORT: "Xác nhận vi phạm",
  IGNORE_REPORT: "Bỏ qua báo cáo",
  CREATE_TOPIC: "Thêm chủ đề",
  UPDATE_TOPIC: "Đổi tên chủ đề",
  HIDE_TOPIC: "Ẩn chủ đề",
  SHOW_TOPIC: "Hiện lại chủ đề",
  MOVE_TOPIC: "Đổi thứ tự chủ đề",
  CREATE_SCENARIO: "Thêm kịch bản AI",
  UPDATE_SCENARIO: "Sửa kịch bản AI",
  HIDE_SCENARIO: "Ẩn kịch bản AI",
  SHOW_SCENARIO: "Hiện lại kịch bản AI",
  RETRIAGE_REPORT: "Chấm lại điểm AI của báo cáo",
};

export const SESSION_STATUS_LABEL: Record<string, string> = {
  ACTIVE: "Đang diễn ra",
  ENDED: "Đã kết thúc",
  RINGING: "Đang đổ chuông",
  ACCEPTED: "Đang gọi",
  REJECTED: "Bị từ chối",
  EXPIRED: "Không nghe máy",
  CANCELLED: "Người gọi hủy",
  BUSY: "Máy bận",
};

export const END_REASON_LABEL: Record<string, string> = {
  END: "Một bên kết thúc",
  NEXT: "Bấm Next",
  DISCONNECT: "Rớt mạng",
  BANNED: "Bị khóa",
};

export const AREA_LABEL: Record<string, string> = {
  LOGIN: "Đăng nhập",
  MATCHING: "Ghép cặp",
  AI_TUTOR: "Gia sư AI",
  CALL: "Cuộc gọi",
  NOTIFICATION: "Thông báo",
};

/** Nhãn của một giá trị, không có trong bảng thì trả chính giá trị đó. */
export function label(table: Record<string, string>, key: string | null | undefined): string {
  return key ? (table[key] ?? key) : "-";
}
