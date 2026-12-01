// Okey taşı: renk 0..3 (kırmızı, sarı, mavi, siyah), sayı 1..13; sahte okey için fake=true.
export const RED = 0, YELLOW = 1, BLUE = 2, BLACK = 3;
export const COLOR_NAMES = ["Kırmızı", "Sarı", "Mavi", "Siyah"];
export const COLOR_LETTERS = "RYBK";

export function tileOf(color, number) {
  return { color, number, fake: false };
}
export function fakeOkey() {
  return { color: -1, number: 0, fake: true };
}
export function isValid(t) {
  return t.fake || (t.color >= 0 && t.color <= 3 && t.number >= 1 && t.number <= 13);
}
export function typeOf(t) {
  return t.fake ? -1 : t.color * 13 + (t.number - 1);
}
export function tileToString(t) {
  return t.fake ? "Sahte Okey" : COLOR_NAMES[t.color] + " " + t.number;
}
export function tileKey(t) {
  return t.fake ? "F" : COLOR_LETTERS[t.color] + t.number;
}

export function defaultRules() {
  return { jokerPenalty: 101, openPoints: 101, openPairs: 5, pairMultiplier: 2 };
}
