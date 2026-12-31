import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, expect, test, vi } from "vitest";
import App from "./App";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

const pack = {
  id: "src12345",
  kind: "telegram",
  title: "Cats",
  author: "",
  stickers: Array.from({ length: 33 }, (_, i) => ({
    emoji: "😺",
    animated: true,
    preview: i % 2 === 0,
  })),
};

function json(body: unknown, status = 200) {
  return { ok: status < 400, status, json: async () => body };
}

test("opens a pack, converts it and offers the downloads", async () => {
  let polls = 0;
  const fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    if (url === "/api/sources") return json(pack);
    if (url === "/api/jobs" && init?.method === "POST") {
      const body = JSON.parse(String(init.body));
      expect(body.indices).toHaveLength(33);
      expect(body.quality).toBe("small");
      return json({ id: "job12345" });
    }
    if (url === "/api/jobs/job12345") {
      polls += 1;
      return json(
        polls < 2
          ? { status: "running", total: 33, done: 10, failed: 0, files: null }
          : {
              status: "done", total: 33, done: 32, failed: 1, animated: true,
              files: [
                { name: "Cats 1.wastickers", kind: "wastickers", count: 29 },
                { name: "Cats 2.wastickers", kind: "wastickers", count: 3 },
                { name: "Cats.zip", kind: "zip", count: 32 },
              ],
            },
      );
    }
    return json({ detail: "unexpected" }, 404);
  });
  vi.stubGlobal("fetch", fetchMock);

  render(<App />);
  fireEvent.change(screen.getByLabelText("Pack link"), {
    target: { value: "https://t.me/addstickers/Cats" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Open" }));

  await screen.findByRole("heading", { name: "Cats" });
  expect(screen.getByText(/33 picked · makes 2 packs/)).toBeTruthy();

  fireEvent.click(screen.getByLabelText("Small"));
  fireEvent.click(screen.getByRole("button", { name: "Convert 33 stickers" }));

  await screen.findByText("Ready", {}, { timeout: 4000 });
  const link = screen.getByRole("link", { name: "Download Cats 1.wastickers" });
  expect(link.getAttribute("href")).toBe("/api/jobs/job12345/files/Cats%201.wastickers");
  expect(screen.getByRole("link", { name: "Download ZIP" })).toBeTruthy();
  expect(screen.getByText(/1 sticker couldn't be converted/)).toBeTruthy();
});

test("shows the server's reason when a link can't be opened", async () => {
  vi.stubGlobal(
    "fetch",
    vi.fn(async () => json({ detail: "There's no Telegram sticker pack with that name." }, 400)),
  );
  render(<App />);
  fireEvent.change(screen.getByLabelText("Pack link"), { target: { value: "nope_pack" } });
  fireEvent.click(screen.getByRole("button", { name: "Open" }));
  await waitFor(() =>
    expect(screen.getByRole("alert").textContent).toContain("no Telegram sticker pack"),
  );
});

test("needs at least three stickers", async () => {
  vi.stubGlobal("fetch", vi.fn(async () => json(pack)));
  render(<App />);
  fireEvent.change(screen.getByLabelText("Pack link"), { target: { value: "Cats" } });
  fireEvent.click(screen.getByRole("button", { name: "Open" }));
  await screen.findByRole("heading", { name: "Cats" });
  fireEvent.click(screen.getByRole("button", { name: "Select none" }));
  fireEvent.click(screen.getByRole("button", { name: "Sticker 1 😺" }));
  expect(
    (screen.getByRole("button", { name: "Convert 1 stickers" }) as HTMLButtonElement).disabled,
  ).toBe(true);
});
