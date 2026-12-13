// Writes the licence texts of every package bundled into muse-bridge.mjs next to it (the APK ships both).
import fs from 'node:fs';
import path from 'node:path';
const [meta, out] = process.argv.slice(2);
const pkgs = [...new Set(Object.keys(JSON.parse(fs.readFileSync(meta, 'utf8')).inputs)
  .map((k) => k.match(/node_modules\/((?:@[^/]+\/)?[^/]+)/)?.[1]).filter(Boolean))].sort();
const text = pkgs.map((p) => {
  const dir = path.join('node_modules', p);
  const { version, license } = JSON.parse(fs.readFileSync(path.join(dir, 'package.json'), 'utf8'));
  const file = fs.readdirSync(dir).find((f) => /^licen[sc]e/i.test(f));
  if (!file) throw new Error(`${p} has no licence file`);
  return `${p} ${version} (${license})\n\n${fs.readFileSync(path.join(dir, file), 'utf8').trim()}\n`;
}).join('\n' + '-'.repeat(72) + '\n\n');
fs.writeFileSync(out, text);
console.log(`${pkgs.length} licences → ${out}`);
