import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError } from "./api/client";

/** Thông điệp lỗi hiển thị cho người dùng. */
export function errorMessage(e: unknown): string {
  if (e instanceof ApiError) {
    return e.message;
  }
  return e instanceof Error ? e.message : "Đã xảy ra lỗi";
}

interface AsyncState<T> {
  data: T | null;
  error: string | null;
  loading: boolean;
  reload: () => void;
}

/**
 * Tải dữ liệu mỗi khi {@code deps} đổi. Chống kết quả CŨ về muộn ghi đè kết quả mới (ví dụ gõ tìm kiếm nhanh): chỉ lần gọi mới nhất được ghi nhận.
 */
export function useAsync<T>(fn: () => Promise<T>, deps: unknown[]): AsyncState<T> {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [tick, setTick] = useState(0);
  const latest = useRef(0);

  useEffect(() => {
    const id = ++latest.current;
    setLoading(true);
    fn().then(
      (result) => {
        if (id === latest.current) {
          setData(result);
          setError(null);
          setLoading(false);
        }
      },
      (e: unknown) => {
        if (id === latest.current) {
          setError(errorMessage(e));
          setLoading(false);
        }
      },
    );
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, tick]);

  const reload = useCallback(() => setTick((t) => t + 1), []);
  return { data, error, loading, reload };
}

interface KeysetPage<T> {
  items: T[];
  hasMore: boolean;
}

interface KeysetState<T> {
  items: T[];
  hasMore: boolean;
  loading: boolean;
  error: string | null;
  loadMore: () => void;
  reload: () => void;
}

/**
 * Danh sách phân trang theo mã (các API người dùng, nhật ký, góp ý): trang đầu tải khi {@code deps} đổi, "Tải thêm" nối tiếp bằng mã của phần tử cuối.
 * Đổi bộ lọc thì bắt đầu lại từ trang đầu. Kết quả cũ về muộn bị bỏ.
 */
export function useKeysetList<T extends { id: number }>(
  fetchPage: (before: number | undefined) => Promise<KeysetPage<T>>,
  deps: unknown[],
): KeysetState<T> {
  const [items, setItems] = useState<T[]>([]);
  const [hasMore, setHasMore] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [tick, setTick] = useState(0);
  const latest = useRef(0);
  const itemsRef = useRef<T[]>([]);

  const run = useCallback(
    (before: number | undefined) => {
      const id = ++latest.current;
      setLoading(true);
      fetchPage(before).then(
        (page) => {
          if (id !== latest.current) {
            return;
          }
          const next = before === undefined ? page.items : [...itemsRef.current, ...page.items];
          itemsRef.current = next;
          setItems(next);
          setHasMore(page.hasMore);
          setError(null);
          setLoading(false);
        },
        (e: unknown) => {
          if (id === latest.current) {
            setError(errorMessage(e));
            setLoading(false);
          }
        },
      );
    },
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [...deps],
  );

  useEffect(() => {
    itemsRef.current = [];
    setItems([]);
    run(undefined);
  }, [run, tick]);

  const loadMore = useCallback(() => {
    const last = itemsRef.current[itemsRef.current.length - 1];
    if (last) {
      run(last.id);
    }
  }, [run]);

  const reload = useCallback(() => setTick((t) => t + 1), []);
  return { items, hasMore, loading, error, loadMore, reload };
}

/** Giá trị chỉ cập nhật sau {@code delayMs} kể từ lần đổi cuối (ô tìm kiếm không gọi API ở mỗi phím gõ). */
export function useDebounced<T>(value: T, delayMs = 350): T {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const t = setTimeout(() => setDebounced(value), delayMs);
    return () => clearTimeout(t);
  }, [value, delayMs]);
  return debounced;
}
