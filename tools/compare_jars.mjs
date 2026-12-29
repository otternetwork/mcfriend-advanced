#!/usr/bin/env node
// Compares the contents of two jars: which entries were added, removed or changed, classes and other files apart.
// Entry order, dates and compression don't count; folder entries are skipped.
//   --ignore <glob>      leave out matching entries (repeatable; * stays inside a folder, ** crosses folders)
//   --ignore-eol         text files that differ only in line endings are the same
//   --ignore-build-info  beta.txt is left out; in the manifest and the mod description files the version of each jar
//                        is replaced by a placeholder and the rest is compared
// Whatever these switches let through is listed too, under "expected".
// Exit code: 0 same, 1 different, 2 error.
// Usage: node tools/compare_jars.mjs <old.jar> <new.jar> [--ignore <glob>]... [--ignore-eol] [--ignore-build-info]
import fs from "node:fs";
import zlib from "node:zlib";

const USAGE = "Usage: node tools/compare_jars.mjs <old.jar> <new.jar> [--ignore <glob>]... [--ignore-eol] [--ignore-build-info]";
const MANIFEST = "META-INF/MANIFEST.MF";
const FABRIC = "fabric.mod.json";
const TOMLS = ["META-INF/neoforge.mods.toml", "META-INF/mods.toml"];
const BUILD_LINE = "assets/mcfriend/beta.txt";
const NAMES_VERSION = new Set([MANIFEST, FABRIC, ...TOMLS]);

const END_OF_DIRECTORY = 0x06054b50;
const DIRECTORY_ENTRY = 0x02014b50;
const LOCAL_ENTRY = 0x04034b50;

function parseArguments(args) {
  const options = { jars: [], ignore: [], ignoreEol: false, ignoreBuildInfo: false };
  for (let i = 0; i < args.length; i++) {
    const argument = args[i];
    if (argument === "--ignore") {
      if (i + 1 >= args.length) throw new Error(`--ignore needs a glob\n${USAGE}`);
      options.ignore.push(globToRegExp(args[++i]));
    } else if (argument === "--ignore-eol") {
      options.ignoreEol = true;
    } else if (argument === "--ignore-build-info") {
      options.ignoreBuildInfo = true;
    } else if (argument.startsWith("--")) {
      throw new Error(`unknown option ${argument}\n${USAGE}`);
    } else {
      options.jars.push(argument);
    }
  }
  if (options.jars.length !== 2) throw new Error(USAGE);
  return options;
}

function globToRegExp(glob) {
  const source = glob.replace(/\*\*\/|\*\*|\*|\?|[.+^${}()|[\]\\]/g, part => {
    switch (part) {
      case "**/": return "(?:.*/)?";
      case "**": return ".*";
      case "*": return "[^/]*";
      case "?": return "[^/]";
      default: return "\\" + part;
    }
  });
  return new RegExp(`^${source}$`);
}

function findEndOfDirectory(bytes, file) {
  // The end record is 22 bytes plus a comment of at most 65535.
  const earliest = Math.max(0, bytes.length - 22 - 0xffff);
  for (let at = bytes.length - 22; at >= earliest; at--) {
    if (bytes.readUInt32LE(at) === END_OF_DIRECTORY && at + 22 + bytes.readUInt16LE(at + 20) === bytes.length) {
      return at;
    }
  }
  throw new Error(`${file}: not a zip file`);
}

function readJar(file) {
  const bytes = fs.readFileSync(file);
  const end = findEndOfDirectory(bytes, file);
  const count = bytes.readUInt16LE(end + 10);
  let at = bytes.readUInt32LE(end + 16);
  if (count === 0xffff || at === 0xffffffff) throw new Error(`${file}: zip64 is not supported`);

  const entries = new Map();
  for (let i = 0; i < count; i++) {
    if (bytes.readUInt32LE(at) !== DIRECTORY_ENTRY) throw new Error(`${file}: broken zip directory`);
    const nameLength = bytes.readUInt16LE(at + 28);
    const name = bytes.toString("utf8", at + 46, at + 46 + nameLength);
    if (!name.endsWith("/")) {
      if (entries.has(name)) throw new Error(`${file}: two entries named ${name}`);
      entries.set(name, {
        name,
        method: bytes.readUInt16LE(at + 10),
        crc: bytes.readUInt32LE(at + 16),
        packedSize: bytes.readUInt32LE(at + 20),
        size: bytes.readUInt32LE(at + 24),
        offset: bytes.readUInt32LE(at + 42),
      });
    }
    at += 46 + nameLength + bytes.readUInt16LE(at + 30) + bytes.readUInt16LE(at + 32);
  }
  return { file, bytes, entries };
}

function content(jar, entry) {
  if (jar.bytes.readUInt32LE(entry.offset) !== LOCAL_ENTRY) throw new Error(`${jar.file}: broken entry ${entry.name}`);
  const start = entry.offset + 30 + jar.bytes.readUInt16LE(entry.offset + 26) + jar.bytes.readUInt16LE(entry.offset + 28);
  const packed = jar.bytes.subarray(start, start + entry.packedSize);
  if (entry.method === 0) return packed;
  if (entry.method === 8) return zlib.inflateRawSync(packed);
  throw new Error(`${jar.file}: ${entry.name} has unknown compression ${entry.method}`);
}

const text = (jar, name) => jar.entries.has(name) ? content(jar, jar.entries.get(name)).toString("utf8") : null;
const sameLineEnds = value => value.replace(/\r\n/g, "\n");
// Manifest lines are cut at 72 bytes and go on after a space, so a longer version moves the cuts.
const unfoldManifest = value => value.replace(/\r?\n /g, "");

function modVersion(jar) {
  const fabric = text(jar, FABRIC);
  if (fabric !== null) return JSON.parse(fabric).version;
  for (const name of TOMLS) {
    const found = /^\s*version\s*=\s*"([^"]+)"/m.exec(text(jar, name) ?? "");
    if (found) return found[1];
  }
  throw new Error(`${jar.file}: no mod version found for --ignore-build-info`);
}

function withoutVersion(jar, entry, version) {
  const value = content(jar, entry).toString("utf8");
  return (entry.name === MANIFEST ? unfoldManifest(value) : value).replaceAll(version, "<version>");
}

/** Why a changed entry is expected, or null when it is a real change. */
function expectedReason(oldJar, newJar, name, options, versions) {
  if (name.endsWith(".class")) return null;
  const oldEntry = oldJar.entries.get(name);
  const newEntry = newJar.entries.get(name);
  if (options.ignoreBuildInfo && NAMES_VERSION.has(name)) {
    const oldText = withoutVersion(oldJar, oldEntry, versions[0]);
    const newText = withoutVersion(newJar, newEntry, versions[1]);
    if (oldText === newText) return "version text";
    if (options.ignoreEol && sameLineEnds(oldText) === sameLineEnds(newText)) return "version text and line endings";
  }
  if (options.ignoreEol) {
    const oldBytes = content(oldJar, oldEntry);
    const newBytes = content(newJar, newEntry);
    // latin1 keeps every byte apart, so only the line endings are treated as equal.
    if (!oldBytes.includes(0) && !newBytes.includes(0)
        && sameLineEnds(oldBytes.toString("latin1")) === sameLineEnds(newBytes.toString("latin1"))) {
      return "line endings";
    }
  }
  return null;
}

function compare(oldJar, newJar, options) {
  const versions = options.ignoreBuildInfo ? [modVersion(oldJar), modVersion(newJar)] : [];
  const result = { same: 0, added: [], removed: [], changed: [], expected: [] };
  const names = [...new Set([...oldJar.entries.keys(), ...newJar.entries.keys()])].sort();
  for (const name of names) {
    const oldEntry = oldJar.entries.get(name);
    const newEntry = newJar.entries.get(name);
    if (oldEntry && newEntry && oldEntry.crc === newEntry.crc && oldEntry.size === newEntry.size) {
      result.same++;
      continue;
    }
    const kind = !oldEntry ? "added" : !newEntry ? "removed" : "changed";
    if (options.ignore.some(pattern => pattern.test(name))) {
      result.expected.push(`${name} (${kind}, --ignore)`);
    } else if (options.ignoreBuildInfo && name === BUILD_LINE) {
      result.expected.push(`${name} (${kind}, build line)`);
    } else {
      const reason = kind === "changed" ? expectedReason(oldJar, newJar, name, options, versions) : null;
      if (reason) result.expected.push(`${name} (${reason})`);
      else result[kind].push(name);
    }
  }
  return result;
}

function print(title, names) {
  if (names.length === 0) return;
  console.log(`${title}: ${names.length}`);
  for (const name of names) console.log(`  ${name}`);
}

function main() {
  const options = parseArguments(process.argv.slice(2));
  const [oldJar, newJar] = options.jars.map(readJar);
  const result = compare(oldJar, newJar, options);
  const isClass = name => name.endsWith(".class");
  let differences = 0;
  for (const kind of ["added", "removed", "changed"]) {
    print(`classes ${kind}`, result[kind].filter(isClass));
    print(`other files ${kind}`, result[kind].filter(name => !isClass(name)));
    differences += result[kind].length;
  }
  print("expected", result.expected);
  const verdict = differences === 0 ? "SAME" : "DIFFERENT";
  console.log(`${verdict}: ${result.same} equal, ${differences} different, ${result.expected.length} expected`);
  return differences === 0 ? 0 : 1;
}

try {
  process.exitCode = main();
} catch (error) {
  console.error(`compare_jars: ${error.message}`);
  process.exitCode = 2;
}
