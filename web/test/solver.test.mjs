import { analyze } from "../core/solver.js";
import { tileOf, fakeOkey, defaultRules } from "../core/tile.js";

let fails = 0;
function check(name, ok, info) {
  console.log((ok ? "OK   " : "FAIL ") + name + (ok ? "" : "  -> " + info));
  if (!ok) fails++;
}
function hand(s) {
  return s.trim().split(/\s+/).map((p) => (p === "F" ? fakeOkey() : tileOf("RYBK".indexOf(p[0]), parseInt(p.slice(1), 10))));
}
const r = defaultRules();

let a = analyze(hand("R1 R2 R3 Y5 B5 K5 B9 Y12"), tileOf(3, 13), r);
check("seri+grup puan", a.per.points === 21, a.per.points);
check("kalan ceza", a.per.penalty === 21, a.per.penalty);

a = analyze(hand("B12 B13 B1 R7"), tileOf(0, 1), r);
check("12-13-1", a.per.points === 26 && a.per.melds.length === 1, a.per.points);

a = analyze(hand("B13 B1 B2"), tileOf(0, 1), r);
check("13-1-2 geçersiz", a.per.points === 0, a.per.points);

a = analyze(hand("R1 R2 R5 B9"), tileOf(0, 4), r);
check("joker seri", a.per.points === 6 && a.per.leftover.length === 1 && a.per.penalty === 9, a.per.points + "/" + a.per.penalty);
check("joker sayısı", a.jokerCount === 1, a.jokerCount);

a = analyze(hand("R5 B9 Y2"), tileOf(0, 4), r);
check("joker ceza 101", a.per.penalty === 112, a.per.penalty);

a = analyze(hand("B9 B10 F"), tileOf(2, 7), r);
check("sahte okey", a.per.points === 27 && a.per.penalty === 0, a.per.points);

a = analyze(hand("R3 R3 B4 B4 Y7 Y7 K9 K9 R11 R11 B2 K13"), tileOf(2, 5), r);
check("5 çift", a.pairs.pairCount === 5 && a.pairs.canOpen, a.pairs.pairCount);
check("çift ceza x2", a.pairs.penaltyRaw === 15 && a.pairs.penaltyFinal === 30, a.pairs.penaltyRaw);

a = analyze(hand("R3 R3 B6 R12 K1"), tileOf(2, 5), r);
check("joker çift", a.pairs.pairCount === 2 && a.pairs.penaltyRaw === 1, a.pairs.pairCount + "/" + a.pairs.penaltyRaw);

a = analyze(hand("R1 R2 R3 F"), null, r);
check("gösterge yok uyarı", a.warnings.length > 0 && a.per.penalty === 101, a.per.penalty);

const t0 = Date.now();
a = analyze(hand("R1 R2 R3 R4 R5 Y1 B1 K1 Y2 B2 Y3 B3 K7 K8 K9 R10 R11 R12 B13 Y13 K6 B5"), tileOf(1, 9), r);
const ms = Date.now() - t0;
console.log("  süre ms=" + ms + " pts=" + a.per.points + " pen=" + a.per.penalty);
check("performans < 3000ms", ms < 3000, ms);

// rasgele eller: taş sayısı korunumu
let seed = 7;
const rnd = () => ((seed = (seed * 1664525 + 1013904223) >>> 0) / 4294967296);
let worst = 0;
for (let it = 0; it < 300; it++) {
  const deck = [];
  for (let c = 0; c < 4; c++) for (let n = 1; n <= 13; n++) { deck.push(tileOf(c, n), tileOf(c, n)); }
  deck.push(fakeOkey(), fakeOkey());
  for (let i = deck.length - 1; i > 0; i--) { const j = Math.floor(rnd() * (i + 1)); [deck[i], deck[j]] = [deck[j], deck[i]]; }
  const h = deck.slice(0, 22);
  const ind = deck[30].fake ? tileOf(0, 3) : deck[30];
  const s0 = Date.now();
  const r2 = analyze(h, ind, r);
  worst = Math.max(worst, Date.now() - s0);
  if (r2.per.meldedTiles + r2.per.leftover.length !== 22 || r2.pairs.pairCount * 2 + r2.pairs.leftover.length !== 22) { check("korunum " + it, false, "toplam"); break; }
}
check("rasgele 300 el (en kötü " + worst + " ms)", worst < 3000, worst);

if (fails) { console.log(fails + " test başarısız"); process.exit(1); }
console.log("tüm solver testleri geçti");
