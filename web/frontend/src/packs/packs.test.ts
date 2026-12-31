import { expect, test } from "vitest";
import { partition } from "./wastickers";
import { crc32, readZip, writeZip } from "./zip";

test("packs split like the app: 3..30, a short last pack borrows", () => {
  const n = (k: number) => Array.from({ length: k }, (_, i) => i);
  expect(partition(n(2))).toEqual([]);
  expect(partition(n(30)).map((p) => p.length)).toEqual([30]);
  expect(partition(n(31)).map((p) => p.length)).toEqual([28, 3]);
  expect(partition(n(32)).map((p) => p.length)).toEqual([29, 3]);
  expect(partition(n(65)).map((p) => p.length)).toEqual([30, 30, 5]);
});

test("crc32 matches the standard check value", () => {
  expect(crc32(new TextEncoder().encode("123456789"))).toBe(0xcbf43926);
});

test("a written ZIP reads back the same", async () => {
  const enc = new TextEncoder();
  const entries = [
    { name: "title.txt", data: enc.encode("عید مبارک") },
    { name: "sticker_01.webp", data: new Uint8Array([82, 73, 70, 70, 1, 2, 3]) },
  ];
  const back = await readZip(writeZip(entries));
  expect(back.map((e) => e.name)).toEqual(["title.txt", "sticker_01.webp"]);
  expect(new TextDecoder().decode(back[0].data)).toBe("عید مبارک");
  expect([...back[1].data]).toEqual([82, 73, 70, 70, 1, 2, 3]);
});
