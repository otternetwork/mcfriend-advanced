#!/usr/bin/env node
// Node port of the lines/UI checks of tools/check_lang.py, for machines without Python.
// Checks, per language found in lines_<code>/ and lang/ui_<code>.json:
//   lines_<code>/<file>.md: a Russian twin exists; same number of numbered lines; same [tags] per line;
//     same {placeholders} (Russian names mapped to the English ones); same service lines; no markdown *emphasis*;
//     no Latin "Borya" in ja/zh/de (the mod's name there is ボリャ / 鲍里亚 / Borja); CJK files use full-width "…".
//   lang/ui_<code>.json: valid JSON; no empty values; same %-placeholders as the key; same sentence count as the
//     key (Bubble.slice: a value with another count is dropped at runtime and the Russian shows).
// Warnings (exit 0): Russian files or keys with no translation. Errors (exit 1): everything else.
// Usage: node tools/check_lines.mjs [--lang xx] [--root <repo>]
import fs from "node:fs";
import path from "node:path";

const args = process.argv.slice(2);
const opt = (name, fallback) => { const i = args.indexOf(name); return i >= 0 ? args[i + 1] : fallback; };
const root = opt("--root", path.resolve(path.dirname(new URL(import.meta.url).pathname.replace(/^\/([A-Za-z]:)/, "$1")), ".."));
const only = opt("--lang", null);
const res = path.join(root, "common", "shared", "src", "main", "resources", "assets", "mcfriend");
const linesRu = path.join(res, "lines");
const lang = path.join(res, "lang");

const PLACEHOLDERS = { где: "where", вещь: "item", руда: "ore", кирка: "pickaxe", кто: "who", сколько: "count", чего: "what" };
const NUM = /^\d+\.\s/;
const TAG = /\[[^\]]+\]/g;
const PH = /\{([^}]*)\}/g;
const PCT = /%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[sdfxXn%]/g;
const SENTENCE_END = /[.!?…。！？]+/g;
const errors = [], warnings = [];

function sentences(s) {
  // Mirror of Bubble.slice: runs of sentence-end characters split the text; empty pieces are not counted.
  const parts = s.replace(TAG, "").split(SENTENCE_END).map(x => x.trim()).filter(x => /[\p{L}\p{N}]/u.test(x));
  const ends = (s.replace(TAG, "").match(SENTENCE_END) || []).length;
  return Math.max(parts.length, Math.min(ends, parts.length + 1));
}
const numbered = text => text.split(/\r?\n/).filter(l => NUM.test(l));
const service = text => text.split(/\r?\n/).slice(1).filter(l => l.trim() && !NUM.test(l));
const phNames = (line, ru) => [...line.matchAll(PH)].map(m => (ru ? (PLACEHOLDERS[m[1]] || m[1]) : m[1]));

const ruFiles = fs.readdirSync(linesRu).filter(f => f.endsWith(".md"));
const langs = fs.readdirSync(res).filter(d => /^lines_[a-z]{2,3}$/.test(d)).map(d => d.slice(6)).filter(l => !only || l === only);
const latinName = { de: /\bBorya\b/, ja: /\bBorya\b|ボーリャ/, zh: /\bBorya\b|博里亚/ };

for (const code of langs) {
  const dir = path.join(res, `lines_${code}`);
  const trFiles = fs.readdirSync(dir).filter(f => f.endsWith(".md"));
  const missing = ruFiles.filter(f => !trFiles.includes(f));
  if (missing.length) warnings.push(`lines_${code}: ${missing.length} of ${ruFiles.length} files not translated (English shows), e.g. ${missing[0]}`);
  for (const f of trFiles) {
    const rel = `lines_${code}/${f}`;
    if (!ruFiles.includes(f)) { errors.push(`${rel}: no Russian twin in lines/`); continue; }
    const ru = fs.readFileSync(path.join(linesRu, f), "utf8");
    const tr = fs.readFileSync(path.join(dir, f), "utf8");
    const a = numbered(ru), b = numbered(tr);
    if (a.length !== b.length) { errors.push(`${rel}: ${b.length} lines, Russian has ${a.length}`); continue; }
    a.forEach((x, i) => {
      const y = b[i];
      const tx = (x.match(TAG) || []).join(), ty = (y.match(TAG) || []).join();
      if (tx !== ty) errors.push(`${rel}: line ${i + 1} tags differ: ${tx} / ${ty}`);
      const px = phNames(x, true).join(), py = phNames(y, false).join();
      if (px !== py) errors.push(`${rel}: line ${i + 1} placeholders differ: ${px} / ${py}`);
      if (/\*[^*\n]+\*/.test(y)) errors.push(`${rel}: line ${i + 1} has markdown *emphasis*, it renders literally`);
      if (latinName[code] && latinName[code].test(y)) errors.push(`${rel}: line ${i + 1} uses a foreign spelling of Borya's name`);
      // Lines with a "(…)" author note are left in Russian on purpose (Lines skips them), so they are not checked.
      if ((code === "ja" || code === "zh") && /\.\.\./.test(y) && !/[А-Яа-яЁё]/.test(y)) errors.push(`${rel}: line ${i + 1} uses "..." instead of "…"`);
    });
    const sa = service(ru).join("|"), sb = service(tr).join("|");
    if (sa !== sb) errors.push(`${rel}: service lines differ: ${sa} / ${sb}`);
  }

  const uiPath = path.join(lang, `ui_${code}.json`);
  if (!fs.existsSync(uiPath)) { warnings.push(`lang/ui_${code}.json: missing`); continue; }
  let ui;
  try { ui = JSON.parse(fs.readFileSync(uiPath, "utf8")); } catch (e) { errors.push(`lang/ui_${code}.json: invalid JSON: ${e.message}`); continue; }
  const en = code === "en" ? null : JSON.parse(fs.readFileSync(path.join(lang, "ui_en.json"), "utf8"));
  if (en) {
    const miss = Object.keys(en).filter(k => !(k in ui));
    if (miss.length) warnings.push(`lang/ui_${code}.json: ${miss.length} keys of ui_en.json missing (English shows), e.g. «${miss[0]}»`);
  }
  for (const [k, v] of Object.entries(ui)) {
    if (typeof v !== "string" || !v.trim()) { errors.push(`lang/ui_${code}.json: empty value for «${k}»`); continue; }
    const pk = (k.match(PCT) || []).sort().join(), pv = (v.match(PCT) || []).sort().join();
    if (pk !== pv) errors.push(`lang/ui_${code}.json: placeholders differ for «${k}»: ${pk} / ${pv}`);
    if (sentences(k) !== sentences(v)) errors.push(`lang/ui_${code}.json: sentence count ${sentences(v)} vs ${sentences(k)} for «${k}» (value is dropped at runtime)`);
    if (latinName[code] && latinName[code].test(v)) errors.push(`lang/ui_${code}.json: foreign spelling of Borya's name in «${k}»`);
  }
}

for (const w of warnings) console.log(`warning: ${w}`);
for (const e of errors) console.log(`ERROR: ${e}`);
console.log(`${langs.join(", ")}: ${ruFiles.length} Russian files; ${errors.length} errors, ${warnings.length} warnings`);
process.exitCode = errors.length ? 1 : 0;
