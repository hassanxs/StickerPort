import react from "@vitejs/plugin-react";
import { defineConfig } from "vitest/config";
import { ENTRIES } from "./scripts/pages.mjs";

// Every static page is its own entry (scripts/pages.mjs writes them before the build).
const input = Object.fromEntries(ENTRIES.map((file) => [file.replace(/\/?index\.html$|\.html$/, "") || "main", file]));

export default defineConfig({
  plugins: [react()],
  build: { rollupOptions: { input } },
  server: {
    // In dev, the api runs on :8000 (uv run uvicorn stickerport_web.api:app).
    proxy: { "/api": "http://localhost:8000" },
  },
  test: {
    environment: "jsdom",
  },
});
