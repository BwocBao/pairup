// Kiểu dữ liệu khớp với các DTO của backend (package com.pairup.admin.*). Thời gian là chuỗi ISO-8601 (UTC).

export interface AdminProfile {
  id: number;
  email: string;
  displayName: string;
}

export interface AdminSession {
  accessToken: string;
  expiresIn: number;
  admin: AdminProfile;
}

export interface ApiErrorBody {
  code: string;
  message: string;
  details?: unknown;
}

// ---------------------------------------------------------------- người dùng
export type UserStatus = "ACTIVE" | "BANNED";
export type UserRole = "USER" | "ADMIN";

export interface UserSummary {
  id: number;
  email: string;
  displayName: string;
  avatarUrl: string | null;
  level: string;
  role: UserRole;
  status: UserStatus;
  emailVerified: boolean;
  createdAt: string;
  lastLoginAt: string | null;
}

export interface UserPage {
  items: UserSummary[];
  hasMore: boolean;
}

export interface UserStats {
  totalSeconds: number;
  matchSessions: number;
  friends: number;
  reportsReceived: number;
  distinctReporters: number;
  reportsSent: number;
}

export interface Device {
  familyId: string;
  deviceName: string | null;
  deviceInfo: string | null;
  ip: string | null;
  lastActiveAt: string | null;
  active: boolean;
}

export interface BanInfo {
  adminId: number;
  adminName: string;
  reason: string | null;
  bannedAt: string;
}

export interface UserDetail {
  user: UserSummary;
  goals: string[];
  dailyGoalMinutes: number;
  streakCurrent: number;
  streakBest: number;
  levelChangedAt: string | null;
  stats: UserStats;
  devices: Device[];
  ban: BanInfo | null;
}

// ---------------------------------------------------------------- báo cáo
export type ReportStatus = "PENDING" | "RESOLVED" | "IGNORED";
export type ReportReason = "INSULT" | "HARASSMENT" | "SPAM" | "OTHER";

export interface ReportParty {
  id: number;
  email: string;
  displayName: string;
  status: UserStatus;
}

export interface ReportSummary {
  id: number;
  status: ReportStatus;
  reason: ReportReason;
  description: string | null;
  createdAt: string;
  targetType: "SESSION" | "CONVERSATION";
  targetId: string;
  reporter: ReportParty;
  reported: ReportParty;
  distinctReporters: number;
  aiStatus: "NONE" | "PENDING" | "DONE" | "FAILED";
  aiLabel: string | null;
  aiScore: number | null;
  aiReason: string | null;
  handledById: number | null;
  handledByName: string | null;
  handledAt: string | null;
}

export interface ReportPage {
  items: ReportSummary[];
  page: number;
  hasMore: boolean;
  total: number;
}

export interface ReportSessionInfo {
  matchSessionId: string;
  topic: string | null;
  status: "ACTIVE" | "ENDED";
  endReason: string | null;
  startedAt: string;
  endedAt: string | null;
  durationSeconds: number | null;
}

export interface TranscriptMessage {
  id: number;
  senderId: number;
  role: "REPORTER" | "REPORTED" | "OTHER";
  /** Nội dung hiện tại (bản đã sửa nếu có). Rỗng với tin ảnh, và với tin đã thu hồi mà người gửi đã xóa thật trước khi bị báo cáo. */
  content: string;
  createdAt: string;
  type: "TEXT" | "IMAGE";
  /** Đường dẫn ảnh của tin IMAGE; null nếu là tin chữ hoặc ảnh đã bị xóa thật. */
  imageUrl: string | null;
  /** Lúc người gửi sửa gần nhất; null nếu chưa sửa. */
  editedAt: string | null;
  /** Nội dung gốc trước lần sửa đầu tiên (chỉ admin thấy); null nếu chưa sửa. */
  originalContent: string | null;
  /** Người gửi đã thu hồi tin. Nội dung vẫn hiện nếu người kia đã báo cáo trước khi thu hồi. */
  deleted: boolean;
}

export interface RelatedReport {
  id: number;
  reporterId: number;
  reporterName: string;
  reason: ReportReason;
  status: ReportStatus;
  createdAt: string;
}

export interface ReportDetail {
  report: ReportSummary;
  session: ReportSessionInfo | null;
  conversationId: number | null;
  transcript: TranscriptMessage[];
  transcriptTruncated: boolean;
  related: RelatedReport[];
}

// ---------------------------------------------------------------- phiên, nhật ký, góp ý
export interface Participant {
  id: number;
  email: string;
  displayName: string;
}

export interface SessionItem {
  id: string;
  kind: "MATCH" | "DIRECT";
  status: string;
  endReason: string | null;
  topic: string | null;
  first: Participant;
  second: Participant;
  startedAt: string;
  endedAt: string | null;
  durationSeconds: number | null;
}

export interface SessionPage {
  items: SessionItem[];
  page: number;
  hasMore: boolean;
  total: number;
}

export type LogAction =
  | "BAN_USER"
  | "UNBAN_USER"
  | "RESOLVE_REPORT"
  | "IGNORE_REPORT"
  | "CREATE_TOPIC"
  | "UPDATE_TOPIC"
  | "HIDE_TOPIC"
  | "SHOW_TOPIC"
  | "MOVE_TOPIC"
  | "CREATE_SCENARIO"
  | "UPDATE_SCENARIO"
  | "HIDE_SCENARIO"
  | "SHOW_SCENARIO"
  | "RETRIAGE_REPORT";

/** Chủ đề muốn nói ở màn "Luyện với người" (kể cả chủ đề đã ẩn). */
export interface AdminTopic {
  code: string;
  name: string;
  sortOrder: number;
  active: boolean;
  /** Số người đang lưu chủ đề này trong bộ lọc ghép cặp. */
  usersCount: number;
}

export interface TopicList {
  items: AdminTopic[];
}

/** Các trường nội dung của một kịch bản luyện với gia sư AI (chữ tiếng Anh vì được thay vào lời dặn cho AI). */
export interface ScenarioInput {
  title: string;
  level: string;
  goals: string[];
  role: string;
  setting: string;
  learnerGoal: string;
  openingLine: string;
  suggestedPhrases: string[];
  estimatedMinutes: string;
}

/** Kịch bản luyện với gia sư AI, đủ trường, kể cả kịch bản đã ẩn. */
export interface AdminScenario extends ScenarioInput {
  id: string;
  active: boolean;
}

export interface ScenarioList {
  items: AdminScenario[];
}

export interface LogEntry {
  id: number;
  adminId: number;
  adminName: string;
  adminEmail: string;
  action: LogAction;
  targetType: "USER" | "REPORT" | "TOPIC" | "SCENARIO";
  targetId: string;
  reason: string | null;
  ip: string | null;
  createdAt: string;
}

export interface LogPage {
  items: LogEntry[];
  hasMore: boolean;
}

export interface FeedbackItem {
  id: number;
  userId: number;
  userEmail: string;
  userName: string;
  type: "SUGGESTION" | "BUG";
  areas: string[];
  rating: number | null;
  content: string;
  screenshotUrl: string | null;
  createdAt: string;
}

export interface FeedbackPage {
  items: FeedbackItem[];
  hasMore: boolean;
}

// ---------------------------------------------------------------- số liệu
export interface Overview {
  onlineUsers: number;
  activeSessions: number;
  waitingUsers: number;
  pendingReports: number;
  totalUsers: number;
  bannedUsers: number;
}

export interface DailyPoint {
  date: string;
  newUsers: number;
  activeUsers: number;
  sessionsHuman: number;
  sessionsAi: number;
  minutesHuman: number;
  minutesAi: number;
}

export interface MatchingMetrics {
  days: number;
  sessions: number;
  endedSessions: number;
  successRate: number | null;
  nextRate: number | null;
  disconnectRate: number | null;
  avgDurationSeconds: number | null;
  positiveRatingRate: number | null;
  /** Số lượt tìm bạn đã kết thúc (ghép được, tự hủy hoặc rớt mạng khi chờ). */
  searches: number;
  /** Thời gian chờ ghép (giây) của các lượt được ghép; null khi chưa có lượt nào. */
  avgWaitSeconds: number | null;
  p95WaitSeconds: number | null;
  /** Số lượt tự hủy chia cho `searches` (0 đến 1); null khi chưa có lượt nào. */
  cancelRate: number | null;
  /** Các lượt tìm bạn chia theo giờ trong ngày (giờ Việt Nam), luôn đủ 24 phần tử từ 0 đến 23, gộp mọi ngày của khoảng. */
  byHour: HourBucket[];
}

/** Một giờ trong ngày của hàng đợi ghép cặp. */
export interface HourBucket {
  hour: number;
  /** Số lượt tìm bạn đã kết thúc trong giờ này (ghép được, tự hủy hoặc rớt mạng). */
  searches: number;
  matched: number;
  /** Tỉ lệ tìm được bạn = matched / searches (0 đến 1); null khi giờ này chưa có lượt nào. */
  matchRate: number | null;
  /** Thời gian chờ ghép trung bình (giây) của các lượt được ghép; null khi chưa có lượt nào được ghép. */
  avgWaitSeconds: number | null;
}

/** Sức khỏe của máy chủ backend đang trả lời (một máy chủ, từ lúc khởi động). Số không đọc được là null. */
export interface SystemMetrics {
  uptimeSeconds: number;
  memory: { heapUsedMb: number; heapMaxMb: number | null };
  processCpu: number | null;
  systemCpu: number | null;
  liveThreads: number;
  database: { ok: boolean; pingMillis: number | null; poolActive: number | null; poolIdle: number | null; poolMax: number | null };
  redis: { ok: boolean; pingMillis: number | null };
  realtime: { connections: number; onlineUsers: number };
  http: { requests: number; serverErrors: number; avgMillis: number | null; maxMillis: number | null };
  /** Hàng đợi việc nền (RabbitMQ); null nếu không hỏi được RabbitMQ. */
  queues: QueueInfo[] | null;
}

/** Một hàng đợi việc nền: số việc đang chờ và số việc ở hàng thư chết (đã lỗi hết số lần thử). null nếu hàng đợi chưa được tạo. */
export interface QueueInfo {
  name: string;
  waiting: number | null;
  deadLetters: number | null;
}

export interface SafetyMetrics {
  days: number;
  reportsByReason: Record<ReportReason, number>;
  reportsByStatus: Record<ReportStatus, number>;
  bannedByDay: { date: string; count: number }[];
  /** Số báo cáo gửi mỗi ngày, đủ mọi ngày của khoảng, cũ đến mới. */
  reportsByDay: { date: string; count: number }[];
  /** Kết quả chấm điểm độc hại tự động (ml-service) của các báo cáo trong khoảng. */
  ai: AiTriage;
}

/** Chấm điểm độc hại tự động cho báo cáo. Chỉ báo cáo theo cuộc trò chuyện được chấm. Các tỉ lệ 0 đến 1, null khi chưa có mẫu. */
export interface AiTriage {
  done: number;
  pending: number;
  failed: number;
  none: number;
  toxicReports: number;
  toxicReportRate: number | null;
  scoredMessages: number;
  toxicMessages: number;
  toxicMessageRate: number | null;
}

/** Kết quả "chấm lại tất cả báo cáo lỗi". `deadLettersPurged` null nếu không hỏi được RabbitMQ. */
export interface RetriageResult {
  requeued: number;
  deadLettersPurged: number | null;
}

/** Thời gian (mili giây): trung bình, p50, p95; null khi chưa có mẫu. */
export interface LatencyStats {
  avg: number | null;
  p50: number | null;
  p95: number | null;
}

/** Số đo một việc gọi mô hình (gợi ý, bộ nhớ) từ nhật ký gọi mô hình; `limited` chỉ có ở gợi ý (xin gợi ý khi buổi đã hết lượt dùng AI). */
export interface CallStats {
  calls: number;
  ok: number;
  invalid: number;
  error: number;
  limited: number;
  failRate: number | null;
  latencyMs: LatencyStats;
}

/** Theo dõi gia sư AI (`GET /api/admin/metrics/ai`). Tỉ lệ từ 0 đến 1, null khi chưa có mẫu. */
export interface AiMetrics {
  days: number;
  sessions: { total: number; active: number; ended: number; abandoned: number; resumed: number; learners: number; avgTurns: number | null };
  replies: {
    done: number;
    failed: number;
    cancelled: number;
    errorRate: number | null;
    latencyMs: LatencyStats;
    ttftMs: LatencyStats;
    tokensIn: number;
    tokensOut: number;
    avgTokensPerSecond: number | null;
  };
  corrections: { done: number; failed: number; pending: number; failRate: number | null };
  feedbacks: { ok: number; insufficient: number; failed: number; failRate: number | null };
  hints: CallStats;
  memory: CallStats;
  models: { provider: string; model: string; replies: number; avgLatencyMs: number | null; avgTtftMs: number | null }[];
  promptVersions: { version: string; replies: number }[];
  quota: {
    sessionsToday: number;
    perUserDailyLimit: number;
    usersAtLimitToday: number;
    llmCallsToday: { model: string; calls: number; dailyBudget: number }[];
  };
}
