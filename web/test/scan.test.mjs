import assert from "node:assert/strict";
import { test } from "node:test";
import { describe, webLink } from "../app/scan.js";

test("only http and https are links", () => {
  for (const raw of ["javascript:alert(1)", "data:text/html,hi", "file:///etc/passwd", "intent://x#Intent;end", "ftp://example.com"]) {
    assert.equal(webLink(raw), null, raw);
  }
  assert.deepEqual(webLink("HTTPS://Example.COM"), { href: "https://example.com/", host: "example.com" });
});

test("a user part is never a link", () => {
  for (const raw of ["https://bank.com@evil.example", "https://:@evil.example/", "http://a:b@evil.example", "https:\\\\bank.com@evil.example"]) {
    assert.equal(webLink(raw), null, raw);
  }
  assert.equal(webLink("https://example.com/?to=a@b.example").host, "example.com");
});

test("the shown address is the one that opens", () => {
  assert.deepEqual(webLink("https:\\\\evil.example\\path"), { href: "https://evil.example/path", host: "evil.example" });
  assert.deepEqual(webLink("http://0x7f.1/"), { href: "http://127.0.0.1/", host: "127.0.0.1" });
  assert.equal(webLink("https://exa mple.com"), null);
  assert.equal(webLink("https://example.com\n.evil.example"), null);
});

test("bare domains get http://, as ZXing does on Android", () => {
  assert.deepEqual(webLink("www.example.com/menu"), { href: "http://www.example.com/menu", host: "www.example.com" });
  assert.equal(webLink("example.com:8080"), null);
  assert.equal(webLink("1.5"), null);
  assert.equal(webLink("hello"), null);
});

test("kinds", () => {
  const kind = (raw, format = "QRCode") => describe(raw, format).kind;
  assert.equal(kind("BEGIN:VCARD\nFN:Ada\nEND:VCARD"), "Contact");
  assert.equal(kind("MECARD:N:Ada;;"), "Contact");
  assert.equal(kind("mailto:ada@example.com"), "Email");
  assert.equal(kind("ada@example.com"), "Email");
  assert.equal(kind("tel:+15551234"), "Phone number");
  assert.equal(kind("SMSTO:+15551234:hi"), "SMS");
  assert.equal(kind("geo:19.07,72.87"), "Location");
  assert.equal(kind("BEGIN:VCALENDAR\nBEGIN:VEVENT\nEND:VEVENT"), "Event");
  assert.equal(kind("4006381333931", "EAN13"), "Product number");
  assert.equal(kind("4006381333931", "Code128"), "Text");
  assert.equal(kind("just words"), "Text");
});

test("Wi-Fi without a password or with nopass", () => {
  assert.equal(describe("WIFI:S:Cafe;T:nopass;;", "QRCode").text, "Network: Cafe");
  assert.equal(describe("WIFI:T:WPA;;", "QRCode").kind, "Text");
});
