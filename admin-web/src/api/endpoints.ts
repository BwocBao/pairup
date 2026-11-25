import { api } from "./client";
import type {
  AiMetrics,
  DailyPoint,
  FeedbackPage,
  LogPage,
  MatchingMetrics,
  Overview,
  ReportDetail,
  ReportPage,
  ReportSummary,
  RetriageResult,
  SafetyMetrics,
  ScenarioInput,
  ScenarioList,
  AdminScenario,
  SessionPage,
  SystemMetrics,
  TopicList,
  AdminTopic,
  UserDetail,
  UserPage,
} from "./types";

// Mỗi hàm tương ứng đúng một API của backend (xem Swagger, nhóm "9. Quản trị (admin)").

export const usersApi = {
  list: (p: { q?: string; status?: string; role?: string; before?: number; limit?: number }) => api.get<UserPage>("/api/admin/users", p),
  detail: (id: number) => api.get<UserDetail>(`/api/admin/users/${id}`),
  ban: (id: number, reason?: string) => api.post<UserDetail>(`/api/admin/users/${id}/ban`, reason ? { reason } : undefined),
  unban: (id: number, reason?: string) => api.post<UserDetail>(`/api/admin/users/${id}/unban`, reason ? { reason } : undefined),
};

export const reportsApi = {
  list: (p: { status?: string; reason?: string; page?: number; limit?: number }) => api.get<ReportPage>("/api/admin/reports", p),
  detail: (id: number) => api.get<ReportDetail>(`/api/admin/reports/${id}`),
  resolve: (id: number, body: { reason?: string; banUser?: boolean }) =>
    api.post<ReportSummary>(`/api/admin/reports/${id}/resolve`, { reason: body.reason || undefined, banUser: body.banUser || undefined }),
  ignore: (id: number, reason?: string) => api.post<ReportSummary>(`/api/admin/reports/${id}/ignore`, reason ? { reason } : undefined),
  /** Chấm lại điểm AI của một báo cáo đang lỗi (FAILED) hoặc chưa chấm (NONE). */
  retriage: (id: number) => api.post<ReportSummary>(`/api/admin/reports/${id}/retriage`),
  /** Chấm lại mọi báo cáo lỗi và dọn hàng thư chết. */
  retriageFailed: () => api.post<RetriageResult>("/api/admin/reports/retriage-failed"),
};

export const sessionsApi = {
  list: (p: { kind?: string; status?: string; userId?: number; page?: number; limit?: number }) => api.get<SessionPage>("/api/admin/sessions", p),
};

export const logsApi = {
  list: (p: { action?: string; before?: number; limit?: number }) => api.get<LogPage>("/api/admin/logs", p),
};

export const feedbackApi = {
  list: (p: { type?: string; area?: string; before?: number; limit?: number }) => api.get<FeedbackPage>("/api/admin/feedback", p),
};

export const topicsApi = {
  list: () => api.get<TopicList>("/api/admin/topics"),
  create: (body: { code: string; name: string }) => api.post<AdminTopic>("/api/admin/topics", body),
  update: (code: string, body: { name?: string; active?: boolean }) => api.put<AdminTopic>(`/api/admin/topics/${encodeURIComponent(code)}`, body),
  move: (code: string, direction: "UP" | "DOWN") => api.post<TopicList>(`/api/admin/topics/${encodeURIComponent(code)}/move`, { direction }),
};

export const scenariosApi = {
  list: () => api.get<ScenarioList>("/api/admin/scenarios"),
  create: (body: ScenarioInput & { id: string; active?: boolean }) => api.post<AdminScenario>("/api/admin/scenarios", body),
  update: (id: string, body: Partial<ScenarioInput> & { active?: boolean }) =>
    api.put<AdminScenario>(`/api/admin/scenarios/${encodeURIComponent(id)}`, body),
};

export const metricsApi = {
  overview: () => api.get<Overview>("/api/admin/metrics/overview"),
  daily: (days: number) => api.get<{ days: DailyPoint[] }>("/api/admin/metrics/daily", { days }),
  matching: (days: number) => api.get<MatchingMetrics>("/api/admin/metrics/matching", { days }),
  safety: (days: number) => api.get<SafetyMetrics>("/api/admin/metrics/safety", { days }),
  system: () => api.get<SystemMetrics>("/api/admin/metrics/system"),
  ai: (days: number) => api.get<AiMetrics>("/api/admin/metrics/ai", { days }),
};
