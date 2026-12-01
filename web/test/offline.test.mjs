// The service worker must list every file the app serves, and its VERSION must
// change with them, or installed copies keep old files forever.
import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { readdirSync, readFileSync } from "node:fs";
import { join, relative } from "node:path";
import { test } from "node:test";

const app = new URL("../app/", import.meta.url);
const sw = readFileSync(new URL("sw.js", app), "utf8");
const listed = JSON.parse(`[${sw.match(/const FILES = \[([^\]]*)\]/)[1].trim().replace(/,$/, "")}]`);
const version = sw.match(/const VERSION = "([^"]+)"/)[1];

test("service worker lists every file in app/", () => {
  const files = readdirSync(app, { recursive: true, withFileTypes: true })
    .filter((entry) => entry.isFile() && entry.name !== "sw.js" && entry.name !== "LICENSE")
    .map((entry) => relative(app.pathname, join(entry.parentPath, entry.name)))
    .sort();
  assert.deepEqual([...listed].filter((file) => file !== "./").sort(), files);
});

test("service worker VERSION matches the files", () => {
  const hash = createHash("sha256");
  for (const file of listed.filter((f) => f !== "./")) hash.update(readFileSync(new URL(file, app)));
  const expected = `plainscan-1.0.0-${hash.digest("hex").slice(0, 10)}`;
  assert.equal(version, expected, `set VERSION in app/sw.js to "${expected}"`);
});
