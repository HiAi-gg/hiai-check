import { readdir, readFile } from 'node:fs/promises';
const lock = Bun.JSONC.parse(await Bun.file('bun.lock').text()) as { packages: Record<string, unknown> };
let notices =
  (await Bun.file('src/vendor/UI-LICENSE').text()) + (await Bun.file('src/vendor/SDK-LICENSE').text());
for (const pkg of Object.keys(lock.packages)) {
  const dir = 'node_modules/' + pkg;
  const files = (await readdir(dir)).filter((f) => /^(license|licence|copying)([.-]|$)/i.test(f));
  for (const f of files) notices += pkg + '\n' + (await readFile(dir + '/' + f, 'utf8')) + '\n\n';
}
await Bun.write('THIRD-PARTY.txt', notices);
