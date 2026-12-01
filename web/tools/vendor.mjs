// Copies the pinned zxing-wasm reader from node_modules into app/vendor, so the
// app serves its own decoder and never loads one from a CDN.
// Run after changing the version in package.json: npm install && npm run vendor
import { cpSync, rmSync } from "node:fs";

const from = new URL("../node_modules/zxing-wasm/", import.meta.url);
const to = new URL("../app/vendor/zxing-wasm/", import.meta.url);

export const FILES = ["dist/es/reader/index.js", "dist/es/share.js", "dist/reader/zxing_reader.wasm", "LICENSE"];

if (import.meta.url === `file://${process.argv[1]}`) {
  rmSync(to, { recursive: true, force: true });
  for (const file of FILES) cpSync(new URL(file, from), new URL(file, to));
  console.log(`Copied ${FILES.length} files to app/vendor/zxing-wasm`);
}
