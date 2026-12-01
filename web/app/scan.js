// Decoding and reading results. No DOM here, so the Node tests run all of it.
import { formatToLabel, prepareZXingModule, readBarcodes } from "./vendor/zxing-wasm/dist/es/reader/index.js";

// The formats the Android app reads.
const FORMATS = [
  "QRCode", "DataMatrix", "Aztec", "PDF417",
  "EAN13", "EAN8", "UPCA", "UPCE",
  "Code128", "Code39", "Code93", "Codabar", "ITF", "DataBar", "DataBarExp",
];
const PRODUCTS = new Set(["EAN13", "EAN8", "UPCA", "UPCE", "ISBN"]);

/** Where the decoder comes from: the app's own copy, never zxing-wasm's default CDN. */
export function useDecoder(overrides) {
  prepareZXingModule({ overrides });
}

/**
 * Reads the first code in an ImageData. Still images ([harder]) are also tried
 * inverted; zxing-cpp turns 1D barcodes itself, so codes read at any angle.
 */
export async function read(image, harder) {
  const [code] = await readBarcodes(image, {
    formats: FORMATS,
    tryHarder: harder,
    tryInvert: harder,
    maxNumberOfSymbols: 1,
  });
  return code ? describe(code.text, code.format) : null;
}

/** What a scan shows. [link] is set only for a web address the app may offer to open. */
export function describe(raw, format) {
  const label = formatToLabel(format) ?? format;
  const link = webLink(raw);
  if (link) return { label, kind: "Link", text: link.href, raw, link: link.href, host: link.host };
  const wifi = wifiText(raw);
  return { label, kind: wifi ? "Wi-Fi" : kindOf(raw, format), text: wifi ?? raw, raw, link: null, host: null };
}

/**
 * An http(s) address and its host in ASCII (punycode, so look-alike letters
 * show up), or null when it must not be offered as a link: another scheme
 * (javascript:, data:, file:, ...), spaces, or a user part
 * ("https://bank.com@evil.example" goes to evil.example). Like ZXing on
 * Android, a bare "example.com" counts as http://example.com.
 */
export function webLink(raw) {
  let address = raw.trim();
  if (address === "" || /\s/.test(address)) return null;
  if (!/^[a-z][a-z0-9+.-]*:/i.test(address)) {
    if (!/^([a-z0-9-]+\.){1,6}[a-z]{2,}([/?]|$)/i.test(address)) return null;
    address = `http://${address}`;
  }
  let url;
  try {
    url = new URL(address);
  } catch {
    return null;
  }
  if (url.protocol !== "http:" && url.protocol !== "https:") return null;
  // Checked on the text, since "https://:@evil.example" parses with an empty user.
  const authority = address.slice(address.indexOf(":") + 1).replace(/^[/\\]+/, "").split(/[/\\?#]/)[0];
  if (authority.includes("@")) return null;
  // The address shown is the one that opens: url.href, not the raw text.
  return { href: url.href, host: url.hostname };
}

/** A Wi-Fi code with labels, or null. "WIFI:T:WPA;S:name;P:pass;;" with \ escapes. */
function wifiText(raw) {
  if (!/^WIFI:/i.test(raw)) return null;
  const fields = {};
  for (const [, key, value] of raw.slice(5).matchAll(/([A-Za-z]+):((?:\\.|[^;\\])*)/g)) {
    fields[key.toUpperCase()] ??= value.replace(/\\(.)/g, "$1");
  }
  if (!fields.S) return null;
  return [
    `Network: ${fields.S}`,
    fields.P && `Password: ${fields.P}`,
    fields.T && fields.T.toLowerCase() !== "nopass" && `Security: ${fields.T}`,
  ].filter(Boolean).join("\n");
}

const KINDS = [
  [/^(BEGIN:VCARD|MECARD:|BIZCARD:)/i, "Contact"],
  [/^(mailto:|MATMSG:|SMTP:)/i, "Email"],
  [/^[^\s@:]+@[^\s@]+\.[^\s@]+$/, "Email"],
  [/^tel:/i, "Phone number"],
  [/^(sms|smsto|mms|mmsto):/i, "SMS"],
  [/^geo:/i, "Location"],
  [/BEGIN:VEVENT/i, "Event"],
];

function kindOf(raw, format) {
  if (PRODUCTS.has(format) && /^\d+$/.test(raw)) return "Product number";
  return KINDS.find(([pattern]) => pattern.test(raw))?.[1] ?? "Text";
}
