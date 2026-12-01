// 101 Okey ıstaka çözücüsü (yapay zeka yok, kesin arama).
// Perler: aynı renkte ardışık seri (en az 3; 12-13-1 olur, 13-1-2 olmaz) ya da aynı sayıda farklı renkli grup (3-4 taş).
// Okey (joker) herhangi bir taşın yerine geçer; sahte okey, okey değerini taşıyan sıradan taştır.
import { tileOf, isValid, typeOf, tileToString } from "./tile.js";

const MAX_JOKER_IN_MELD = 2;
let byMin = null;

function cell(color, number, joker, unresolvedFake) {
  return { color, number, joker, unresolvedFake };
}

function bitCount(x) {
  let c = 0;
  while (x) { c += x & 1; x >>= 1; }
  return c;
}

function variants() {
  if (byMin) return byMin;
  const res = [];
  for (let i = 0; i < 52; i++) res.push([]);
  for (let c = 0; c < 4; c++) {
    for (let s = 1; s <= 13; s++) {
      for (let e = s + 2; e <= 14; e++) {
        const len = e - s + 1;
        addRun(res, c, s, e, -1, -1);
        for (let i = 0; i < len; i++) {
          addRun(res, c, s, e, i, -1);
          for (let j = i + 1; j < len; j++) addRun(res, c, s, e, i, j);
        }
      }
    }
  }
  for (let n = 1; n <= 13; n++) {
    for (let mask = 1; mask < 16; mask++) {
      const r = bitCount(mask);
      for (let t = 3; t <= 4; t++) {
        const k = t - r;
        if (k < 0 || k > MAX_JOKER_IN_MELD) continue;
        const v = { k, real: [], dc: [], dn: [], dj: [], points: 0, realValue: 0 };
        for (let c = 0; c < 4; c++) {
          if (mask & (1 << c)) {
            v.real.push(c * 13 + (n - 1));
            v.dc.push(c); v.dn.push(n); v.dj.push(false);
          }
        }
        let kk = 0;
        for (let c = 0; c < 4 && kk < k; c++) {
          if (!(mask & (1 << c))) {
            v.dc.push(c); v.dn.push(n); v.dj.push(true);
            kk++;
          }
        }
        v.real.sort((a, b) => a - b);
        v.points = n * t;
        v.realValue = n * r;
        res[v.real[0]].push(v);
      }
    }
  }
  byMin = res;
  return res;
}

function addRun(res, c, s, e, m1, m2) {
  const len = e - s + 1;
  const k = (m1 >= 0 ? 1 : 0) + (m2 >= 0 ? 1 : 0);
  if (k >= len) return;
  const v = { k, real: [], dc: [], dn: [], dj: [], points: 0, realValue: 0 };
  for (let i = 0; i < len; i++) {
    const p = s + i;
    const val = p === 14 ? 1 : p;
    v.dc.push(c); v.dn.push(val);
    v.points += val;
    if (i === m1 || i === m2) {
      v.dj.push(true);
    } else {
      v.dj.push(false);
      v.real.push(c * 13 + (val - 1));
      v.realValue += val;
    }
  }
  v.real.sort((a, b) => a - b);
  res[v.real[0]].push(v);
}

class Search {
  constructor(cnt, jokers, pointsMode, jokerPenalty) {
    this.cnt = cnt;
    this.jokers = jokers;
    this.pointsMode = pointsMode;
    this.jokerPenalty = jokerPenalty;
    this.memo = new Map();
    this.choice = new Map();
    this.vars = variants();
  }
  score(v) {
    if (this.pointsMode) return v.points * 100000 + v.realValue;
    const primary = v.realValue + this.jokerPenalty * v.k;
    return primary * 100000 + v.points;
  }
  key(idx) {
    let s = String.fromCharCode(65 + idx) + Math.min(this.jokers, 9);
    for (let i = idx; i < 52; i++) s += Math.min(this.cnt[i], 9);
    return s;
  }
  solve(idx) {
    while (idx < 52 && this.cnt[idx] === 0) idx++;
    if (idx === 52) return 0;
    const key = this.key(idx);
    const m = this.memo.get(key);
    if (m !== undefined) return m;
    this.cnt[idx]--;
    let best = this.solve(idx);
    this.cnt[idx]++;
    let bestChoice = -1;
    const list = this.vars[idx];
    for (let vi = 0; vi < list.length; vi++) {
      const v = list[vi];
      if (v.k > this.jokers) continue;
      let done = 0, ok = true;
      for (const t of v.real) {
        if (this.cnt[t] <= 0) { ok = false; break; }
        this.cnt[t]--; done++;
      }
      if (ok) {
        this.jokers -= v.k;
        const s = this.score(v) + this.solve(idx);
        this.jokers += v.k;
        if (s > best) { best = s; bestChoice = vi; }
      }
      for (let j = 0; j < done; j++) this.cnt[v.real[j]]++;
    }
    this.memo.set(key, best);
    this.choice.set(key, bestChoice);
    return best;
  }
}

function cellPenalty(c, rules) {
  return c.joker || c.unresolvedFake ? rules.jokerPenalty : c.number;
}

function solvePer(original, jokers, unresolvedFakes, a, rules, pointsMode) {
  const cnt = original.slice();
  const search = new Search(cnt, jokers, pointsMode, rules.jokerPenalty);
  search.solve(0);
  const plan = { melds: [], leftover: [], points: 0, penalty: 0, canOpen: false, canFinish: false, meldedTiles: 0 };
  search.jokers = jokers;
  for (let i = 0; i < 52; i++) cnt[i] = original[i];
  let idx = 0;
  for (;;) {
    while (idx < 52 && cnt[idx] === 0) idx++;
    if (idx === 52) break;
    const ch = search.choice.get(search.key(idx));
    if (ch === undefined || ch < 0) {
      cnt[idx]--;
      plan.leftover.push(cell(Math.trunc(idx / 13), (idx % 13) + 1, false, false));
    } else {
      const v = search.vars[idx][ch];
      for (const t of v.real) cnt[t]--;
      search.jokers -= v.k;
      const meld = [];
      for (let i = 0; i < v.dc.length; i++) meld.push(cell(v.dc[i], v.dn[i], v.dj[i], false));
      plan.melds.push(meld);
      plan.points += v.points;
      plan.meldedTiles += v.dc.length;
    }
  }
  for (let i = 0; i < search.jokers; i++) plan.leftover.push(cell(a.okeyColor, a.okeyNumber, true, false));
  for (let i = 0; i < unresolvedFakes; i++) plan.leftover.push(cell(-1, 0, false, true));
  plan.penalty = plan.leftover.reduce((s, c) => s + cellPenalty(c, rules), 0);
  plan.canOpen = plan.points >= rules.openPoints;
  plan.canFinish = plan.leftover.length <= 1;
  return plan;
}

function solvePairs(cnt, jokers, unresolvedFakes, a, rules) {
  const plan = { pairs: [], leftover: [], pairCount: 0, penaltyRaw: 0, penaltyFinal: 0, canOpen: false, canFinish: false };
  const singles = [];
  for (let t = 0; t < 52; t++) {
    const pairs = Math.trunc(cnt[t] / 2);
    for (let i = 0; i < pairs; i++) {
      plan.pairs.push([cell(Math.trunc(t / 13), (t % 13) + 1, false, false), cell(Math.trunc(t / 13), (t % 13) + 1, false, false)]);
    }
    if (cnt[t] % 2 === 1) singles.push(t);
  }
  // Java Collections.sort kararlı: büyük sayı önce, eşitlerde tür sırası korunur.
  singles.sort((x, y) => (y % 13) - (x % 13));
  let j = jokers, si = 0;
  while (j > 0 && si < singles.length) {
    const t = singles[si++];
    plan.pairs.push([cell(Math.trunc(t / 13), (t % 13) + 1, false, false), cell(Math.trunc(t / 13), (t % 13) + 1, true, false)]);
    j--;
  }
  while (j >= 2) {
    plan.pairs.push([cell(a.okeyColor, a.okeyNumber, true, false), cell(a.okeyColor, a.okeyNumber, true, false)]);
    j -= 2;
  }
  for (; si < singles.length; si++) {
    const t = singles[si];
    plan.leftover.push(cell(Math.trunc(t / 13), (t % 13) + 1, false, false));
  }
  for (let i = 0; i < j; i++) plan.leftover.push(cell(a.okeyColor, a.okeyNumber, true, false));
  for (let i = 0; i < unresolvedFakes; i++) plan.leftover.push(cell(-1, 0, false, true));
  plan.pairCount = plan.pairs.length;
  plan.penaltyRaw = plan.leftover.reduce((s, c) => s + cellPenalty(c, rules), 0);
  plan.penaltyFinal = plan.penaltyRaw * rules.pairMultiplier;
  plan.canOpen = plan.pairCount >= rules.openPairs;
  plan.canFinish = plan.leftover.length <= 1;
  return plan;
}

export function analyze(hand, indicator, rules) {
  const a = {
    okeyKnown: false, okeyColor: -1, okeyNumber: 0, jokerCount: 0, fakeCount: 0,
    tileCount: hand.length, per: null, perMaxOpen: null, pairs: null, warnings: []
  };
  if (indicator && !indicator.fake && isValid(indicator)) {
    a.okeyKnown = true;
    a.okeyColor = indicator.color;
    a.okeyNumber = indicator.number === 13 ? 1 : indicator.number + 1;
  }
  const cnt = new Array(52).fill(0);
  let jokers = 0, unresolvedFakes = 0;
  for (const t of hand) {
    if (!t || !isValid(t)) continue;
    if (t.fake) {
      a.fakeCount++;
      if (a.okeyKnown) cnt[a.okeyColor * 13 + (a.okeyNumber - 1)]++;
      else unresolvedFakes++;
    } else if (a.okeyKnown && t.color === a.okeyColor && t.number === a.okeyNumber) {
      jokers++;
    } else {
      cnt[typeOf(t)]++;
    }
  }
  a.jokerCount = jokers;
  if (!a.okeyKnown) a.warnings.push("Gösterge seçilmedi: okey (joker) taşı hesaba katılmadı.");
  if (jokers > 2) a.warnings.push("Elde 2'den fazla okey görünüyor; taşları kontrol edin.");
  for (let i = 0; i < 52; i++) {
    if (cnt[i] > 2) {
      a.warnings.push("Aynı taştan 3 tane var (" + tileToString(tileOf(Math.trunc(i / 13), (i % 13) + 1)) + "); taşları kontrol edin.");
      break;
    }
  }
  a.per = solvePer(cnt, jokers, unresolvedFakes, a, rules, false);
  const maxOpen = solvePer(cnt, jokers, unresolvedFakes, a, rules, true);
  a.perMaxOpen = maxOpen.points > a.per.points ? maxOpen : null;
  a.pairs = solvePairs(cnt, jokers, unresolvedFakes, a, rules);
  return a;
}
