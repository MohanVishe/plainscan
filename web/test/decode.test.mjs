// Draws codes with zxing-wasm's writer and reads them back through the app's
// own read(), with the vendored decoder the app serves.
import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { prepareZXingModule as prepareWriter, writeBarcode } from "zxing-wasm/writer";
import { ZXING_WASM_SHA256 } from "../app/vendor/zxing-wasm/dist/es/reader/index.js";
import { read, useDecoder } from "../app/scan.js";
import { FILES } from "../tools/vendor.mjs";

const vendored = (file) => readFileSync(new URL(`../app/vendor/zxing-wasm/${file}`, import.meta.url));
const installed = (file) => readFileSync(new URL(`../node_modules/zxing-wasm/${file}`, import.meta.url));

useDecoder({ wasmBinary: vendored("dist/reader/zxing_reader.wasm") });
prepareWriter({ overrides: { wasmBinary: installed("dist/writer/zxing_writer.wasm") } });

/** An RGBA image of a code: [scale] pixels a module, a white margin, optionally turned and inverted. */
async function draw(text, format, { scale = 4, turn = false, invert = false } = {}) {
  const { symbol, error } = await writeBarcode(text, { format });
  assert.equal(error, "", error);
  const margin = 10 * scale;
  let width = symbol.width * scale + 2 * margin;
  let height = symbol.height * (format.startsWith("EAN") || format.startsWith("UPC") ? 40 : scale) + 2 * margin;
  const rowHeight = (height - 2 * margin) / symbol.height;
  const dark = (x, y) => {
    const mx = Math.floor((x - margin) / scale);
    const my = Math.floor((y - margin) / rowHeight);
    if (mx < 0 || my < 0 || mx >= symbol.width || my >= symbol.height) return false;
    return symbol.data[my * symbol.width + mx] === 0;
  };
  if (turn) [width, height] = [height, width];
  const data = new Uint8ClampedArray(width * height * 4);
  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) {
      const isDark = turn ? dark(y, width - 1 - x) : dark(x, y);
      const value = isDark !== invert ? 0 : 255;
      data.set([value, value, value, 255], (y * width + x) * 4);
    }
  }
  return { data, width, height, colorSpace: "srgb" };
}

test("vendored decoder is the pinned zxing-wasm release", () => {
  for (const file of FILES) assert.ok(vendored(file).equals(installed(file)), `${file} differs from node_modules`);
  const sha = createHash("sha256").update(vendored("dist/reader/zxing_reader.wasm")).digest("hex");
  assert.equal(sha, ZXING_WASM_SHA256);
});

test("QR link shows the address and its host", async () => {
  const scan = await read(await draw("https://example.com/a?b=1", "QRCode"), false);
  assert.equal(scan.label, "QR Code");
  assert.equal(scan.kind, "Link");
  assert.equal(scan.link, "https://example.com/a?b=1");
  assert.equal(scan.host, "example.com");
});

test("international host is shown in punycode", async () => {
  const scan = await read(await draw("https://bücher.example/", "QRCode"), false);
  assert.equal(scan.host, "xn--bcher-kva.example");
  assert.equal(scan.link, "https://xn--bcher-kva.example/");
});

test("javascript: is text with no link", async () => {
  const scan = await read(await draw("javascript:alert(1)", "QRCode"), false);
  assert.equal(scan.kind, "Text");
  assert.equal(scan.link, null);
});

test("Wi-Fi shows labels", async () => {
  const scan = await read(await draw("WIFI:T:WPA;S:Home;P:pa\\;ss;;", "QRCode"), false);
  assert.equal(scan.kind, "Wi-Fi");
  assert.equal(scan.text, "Network: Home\nPassword: pa;ss\nSecurity: WPA");
  assert.equal(scan.raw, "WIFI:T:WPA;S:Home;P:pa\\;ss;;");
});

test("EAN-13 is a product number, also turned 90 degrees", async () => {
  for (const turn of [false, true]) {
    const scan = await read(await draw("4006381333931", "EAN13", { turn }), false);
    assert.equal(scan?.text, "4006381333931", `turn=${turn}`);
    assert.equal(scan.kind, "Product number");
    assert.equal(scan.label, "EAN-13");
  }
});

test("Data Matrix and Code 128 read", async () => {
  assert.equal((await read(await draw("PlainScan 1", "DataMatrix"), false)).text, "PlainScan 1");
  assert.equal((await read(await draw("PS-0042", "Code128", { scale: 3 }), false)).label, "Code 128");
});

test("inverted code reads only when trying harder", async () => {
  const image = await draw("light on dark", "QRCode", { invert: true });
  assert.equal(await read(image, false), null);
  assert.equal((await read(image, true)).text, "light on dark");
});

test("blank image has no code", async () => {
  const data = new Uint8ClampedArray(200 * 200 * 4).fill(255);
  assert.equal(await read({ data, width: 200, height: 200, colorSpace: "srgb" }, true), null);
});
