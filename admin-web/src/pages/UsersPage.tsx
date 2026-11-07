import { useState } from "react";
import { Link } from "react-router-dom";
import { usersApi } from "../api/endpoints";
import { Badge, Empty, ErrorBox, LoadMore, Loading, PageHeader, Select } from "../components/ui";
import { useDebounced, useKeysetList } from "../hooks";
import { formatDateTime } from "../utils/format";

/** Danh sách người dùng: tìm theo email, tên hoặc mã; lọc theo trạng thái và vai trò; tải thêm theo mã người dùng. */
export default function UsersPage() {
  const [q, setQ] = useState("");
  const [status, setStatus] = useState("");
  const [role, setRole] = useState("");
  const search = useDebounced(q.trim());
  const list = useKeysetList((before) => usersApi.list({ q: search, status, role, before, limit: 20 }), [search, status, role]);

  return (
    <>
      <PageHeader title="Người dùng">
        <input
          className="search"
          type="search"
          placeholder="Tìm theo email, tên hoặc mã..."
          aria-label="Tìm người dùng"
          value={q}
          onChange={(e) => setQ(e.target.value)}
        />
        <Select
          label="Trạng thái"
          value={status}
          onChange={setStatus}
          options={[
            ["", "Tất cả"],
            ["ACTIVE", "Đang hoạt động"],
            ["BANNED", "Bị khóa"],
          ]}
        />
        <Select
          label="Vai trò"
          value={role}
          onChange={setRole}
          options={[
            ["", "Tất cả"],
            ["USER", "Người dùng"],
            ["ADMIN", "Admin"],
          ]}
        />
      </PageHeader>

      {list.error && <ErrorBox message={list.error} onRetry={list.reload} />}
      {list.items.length > 0 && (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Mã</th>
                <th>Người dùng</th>
                <th>Trình độ</th>
                <th>Vai trò</th>
                <th>Trạng thái</th>
                <th>Đăng nhập gần nhất</th>
                <th>Ngày tạo</th>
              </tr>
            </thead>
            <tbody>
              {list.items.map((u) => (
                <tr key={u.id}>
                  <td>{u.id}</td>
                  <td>
                    <Link to={`/users/${u.id}`}>{u.displayName}</Link>
                    <div className="muted small">{u.email}</div>
                  </td>
                  <td>{u.level}</td>
                  <td>{u.role === "ADMIN" ? <Badge tone="info">Admin</Badge> : "Người dùng"}</td>
                  <td>{u.status === "BANNED" ? <Badge tone="bad">Bị khóa</Badge> : <Badge tone="good">Hoạt động</Badge>}</td>
                  <td>{formatDateTime(u.lastLoginAt)}</td>
                  <td>{formatDateTime(u.createdAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {list.loading && list.items.length === 0 && <Loading />}
      {!list.loading && !list.error && list.items.length === 0 && <Empty>Không có người dùng nào khớp.</Empty>}
      <LoadMore hasMore={list.hasMore} loading={list.loading} onClick={list.loadMore} />
    </>
  );
}
