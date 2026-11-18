import { Navigate, Route, Routes } from "react-router-dom";
import { useAuth } from "./auth/AuthContext";
import Layout from "./components/Layout";
import { Loading } from "./components/ui";
import AiPage from "./pages/AiPage";
import DashboardPage from "./pages/DashboardPage";
import FeedbackPage from "./pages/FeedbackPage";
import LoginPage from "./pages/LoginPage";
import LogsPage from "./pages/LogsPage";
import ReportDetailPage from "./pages/ReportDetailPage";
import ReportsPage from "./pages/ReportsPage";
import ScenariosPage from "./pages/ScenariosPage";
import SessionsPage from "./pages/SessionsPage";
import SystemPage from "./pages/SystemPage";
import TopicsPage from "./pages/TopicsPage";
import UserDetailPage from "./pages/UserDetailPage";
import UsersPage from "./pages/UsersPage";

/** Chưa đăng nhập thì chỉ thấy trang đăng nhập (mọi đường dẫn); đăng nhập rồi mới có các trang quản trị. */
export default function App() {
  const { status } = useAuth();

  if (status === "loading") {
    return (
      <div className="login-wrap">
        <Loading text="Đang kiểm tra phiên đăng nhập..." />
      </div>
    );
  }
  if (status === "anonymous") {
    return <LoginPage />;
  }
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route index element={<DashboardPage />} />
        <Route path="users" element={<UsersPage />} />
        <Route path="users/:id" element={<UserDetailPage />} />
        <Route path="reports" element={<ReportsPage />} />
        <Route path="reports/:id" element={<ReportDetailPage />} />
        <Route path="sessions" element={<SessionsPage />} />
        <Route path="logs" element={<LogsPage />} />
        <Route path="feedback" element={<FeedbackPage />} />
        <Route path="topics" element={<TopicsPage />} />
        <Route path="scenarios" element={<ScenariosPage />} />
        <Route path="ai" element={<AiPage />} />
        <Route path="system" element={<SystemPage />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Route>
    </Routes>
  );
}
