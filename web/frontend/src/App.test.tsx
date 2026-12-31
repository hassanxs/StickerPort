import { render, screen, waitFor } from "@testing-library/react";
import { afterEach, expect, test, vi } from "vitest";
import App from "./App";

afterEach(() => vi.unstubAllGlobals());

test("shows server and converter status from the api", async () => {
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string) => ({
      ok: true,
      json: async () => (url.endsWith("/worker") ? { worker: "ok" } : { api: "ok", redis: "down" }),
    })),
  );
  render(<App />);
  expect(screen.getByRole("heading", { name: "StickerPort Web" })).toBeTruthy();
  await waitFor(() => expect(screen.getByText("Server: down")).toBeTruthy());
  expect(screen.getByText("Converter: ok")).toBeTruthy();
});
