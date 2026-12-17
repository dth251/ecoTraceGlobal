/// <reference types="vitest/config" />
import { fileURLToPath, URL } from "node:url";
import { copyFileSync, mkdirSync } from "node:fs";
import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

// Keep OCR workers and trained data on this origin, including in the portable build.
const root = fileURLToPath(new URL(".", import.meta.url));
const ocr = root + "public/local-ocr";
mkdirSync(ocr, { recursive: true });
for (const [source, name] of [
  ["tesseract.js/dist/worker.min.js", "worker.min.js"],
  ["tesseract.js-core/tesseract-core-lstm.wasm.js", "core.js"],
  ...["vie", "eng"].map(lang => [`@tesseract.js-data/${lang}/4.0.0_best_int/${lang}.traineddata.gz`, `${lang}.traineddata.gz`]),
]) copyFileSync(root + "node_modules/" + source, ocr + "/" + name);

export default defineConfig({
  plugins: [react()],
  resolve: {
    alias: { "@": fileURLToPath(new URL("./src", import.meta.url)) },
  },
  server: {
    port: 5173,
    // Mọi API (kể cả /api/v1/ai) đi qua backend để có xác thực JWT; backend tự gọi AI service
    proxy: {
      "/api": {
        target: "http://127.0.0.1:8080",
        // Giữ Host của trang web để backend nhận đúng yêu cầu cùng origin.
        changeOrigin: false,
      },
    },
  },
  build: {
    rollupOptions: {
      input: { main: root + "index.html", offline: root + "offline.html" },
      output: {
        manualChunks: {
          charts: ["recharts"],
          pdf: ["react-pdf"],
        },
      },
    },
  },
  test: {
    globals: true,
    environment: "jsdom",
    setupFiles: ["./src/test/setup.ts"],
    include: ["src/**/*.test.{ts,tsx}"],
    css: false,
  },
});
