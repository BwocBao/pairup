/// <reference types="vitest" />
import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

// Web admin của PairUp: ứng dụng React tĩnh, gọi backend qua REST /api/admin/**.
// Chạy thử: npm run dev (cổng 5173). Địa chỉ backend lấy từ VITE_API_BASE (xem .env.example).
export default defineConfig({
  plugins: [react()],
  server: { port: 5173, strictPort: true },
  test: {
    environment: "jsdom",
    globals: true,
    setupFiles: ["./src/test/setup.ts"],
    css: false,
  },
});
