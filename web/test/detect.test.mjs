// Kullanım: node test/detect.test.mjs <klasör> [en-düşük-doğruluk-yüzdesi]
// Klasörde NAME.png + NAME.txt (satır: "satır sütun ETİKET"; etiket R/Y/B/K+sayı veya F) çiftleri aranır.
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { readPng } from "./png.mjs";
import { TileDetector } from "../core/detector.js";
import { TEMPLATES } from "../core/templates.js";
import { tileKey } from "../core/tile.js";

const dir = process.argv[2] || path.join(path.dirname(fileURLToPath(import.meta.url)), "fixtures");
const minPct = parseFloat(process.argv[3] || "0");
const det = new TileDetector(TEMPLATES);
let T = 0, C = 0, F = 0, X = 0;
for (const f of fs.readdirSync(dir).filter((n) => n.endsWith(".png")).sort()) {
  const txt = path.join(dir, f.replace(/\.png$/, ".txt"));
  if (!fs.existsSync(txt)) continue;
  const { px, w, h } = readPng(path.join(dir, f));
  const t0 = Date.now();
  const r = det.detect(px, w, h);
  const ms = Date.now() - t0;
  const got = {}, exp = {};
  for (const t of r.tiles) { const k = tileKey(t.fake ? { fake: true } : { fake: false, color: t.color, number: t.number }); got[k] = (got[k] || 0) + 1; }
  let n = 0;
  for (const l of fs.readFileSync(txt, "utf8").split("\n")) { if (!l.trim()) continue; const k = l.trim().split(/\s+/)[2]; exp[k] = (exp[k] || 0) + 1; n++; }
  let ok = 0; const miss = [], extra = [];
  for (const k of Object.keys(exp)) { const g = got[k] || 0; ok += Math.min(exp[k], g); for (let i = g; i < exp[k]; i++) miss.push(k); }
  for (const k of Object.keys(got)) { const e = exp[k] || 0; for (let i = e; i < got[k]; i++) extra.push(k); }
  T += n; C += ok; F += r.tiles.length; X += extra.length;
  console.log(`${f} truth=${n} det=${r.tiles.length} ok=${ok} ${ms}ms missing=[${miss}] extra=[${extra}]`);
}
const pct = T ? (100 * C) / T : 0;
console.log(`TOPLAM truth=${T} det=${F} ok=${C} (${pct.toFixed(0)}%) fazla=${X}`);
if (pct < minPct) { console.error(`doğruluk ${pct.toFixed(1)}% < ${minPct}%`); process.exit(1); }
