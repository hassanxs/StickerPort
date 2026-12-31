import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, expect, test, vi } from "vitest";
import * as api from "./api";
import OwnPack from "./OwnPack";

beforeEach(() => {
  vi.stubGlobal("URL", Object.assign(URL, { createObjectURL: () => "blob:x", revokeObjectURL: () => {} }));
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

const file = (name: string, type: string) => new File(["x"], name, { type });

test("uploads files, keeps their order and clips, and makes the pack", async () => {
  let n = 0;
  vi.spyOn(api, "uploadFile").mockImplementation(async (f, progress) => {
    progress(1);
    n += 1;
    return f.type.startsWith("video/")
      ? { id: `upload${n}aaaa`, kind: "video", duration_ms: 8000 }
      : { id: `upload${n}aaaa`, kind: f.type === "image/gif" ? "animated" : "still", duration_ms: null };
  });
  const start = vi.spyOn(api, "startOwnJob").mockResolvedValue({ id: "job12345" });
  vi.spyOn(api, "jobStatus").mockResolvedValue({
    status: "done", total: 3, done: 3, failed: 0, error: null, animated: true,
    files: [{ name: "Mine.wastickers", kind: "wastickers", count: 3 }],
  });

  render(<OwnPack />);
  const input = screen.getByLabelText("Choose photos, GIFs or videos");
  fireEvent.change(input, {
    target: { files: [file("a.jpg", "image/jpeg"), file("b.gif", "image/gif"), file("c.mp4", "video/mp4")] },
  });

  await screen.findByText("3 of 3 ready · up to 30");
  expect(screen.getByText("GIF")).toBeTruthy();
  expect(screen.getByText("3.0 s")).toBeTruthy(); // a video starts as its first 3 seconds

  fireEvent.change(screen.getByPlaceholderText("My stickers"), { target: { value: "Mine" } });
  fireEvent.click(screen.getByRole("button", { name: "Make 3 stickers" }));

  await waitFor(() => expect(start).toHaveBeenCalled());
  const body = start.mock.calls[0][0];
  expect(body.title).toBe("Mine");
  expect(body.items).toEqual([
    { upload: "upload1aaaa" },
    { upload: "upload2aaaa" },
    { upload: "upload3aaaa", start_ms: 0, length_ms: 3000 },
  ]);
  expect(await screen.findByText("Download Mine.wastickers")).toBeTruthy();
});

test("needs three stickers and shows why a file was refused", async () => {
  vi.spyOn(api, "uploadFile").mockImplementation(async (f) => {
    if (f.name === "bad.txt") throw new api.ApiError("This file isn't a picture, GIF or video we can read.");
    return { id: "upload1aaaa", kind: "still", duration_ms: null };
  });
  render(<OwnPack />);
  fireEvent.change(screen.getByLabelText("Choose photos, GIFs or videos"), {
    target: { files: [file("a.png", "image/png"), file("bad.txt", "text/plain")] },
  });
  expect(await screen.findByText(/bad\.txt: This file isn't a picture/)).toBeTruthy();
  expect((screen.getByRole("button", { name: "Make 1 sticker" }) as HTMLButtonElement).disabled).toBe(true);
  expect(screen.getByText(/Add at least 3/)).toBeTruthy();
});
