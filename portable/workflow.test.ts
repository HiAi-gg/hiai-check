import { test, expect } from 'bun:test';
import { mkdtempSync, copyFileSync, symlinkSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { local } from './agent';
import { digest, version, derive, uid, findings, type Asset } from './src/model';
import { pack, unpack } from './src/pack';
import { unzipSync, zipSync, strFromU8 } from 'fflate';
async function read(file: File): Promise<Asset> {
  return {
    file,
    id: uid(),
    hash: await digest(file),
    w: 1000,
    h: 1200,
    duration: 0,
    video: false,
    rows: [],
    peak: null,
  };
}
test('ordered duplicate names, seven slides, independent notes, copy and tamper detection', async () => {
  const slides = await Promise.all(
    [0, 1, 2, 3, 4, 5, 0].map((n) => read(new File(['slide-' + n], 'same.jpg', { type: 'image/jpeg' }))),
  );
  const initial = version(slides);
  initial.notes.push({
    text: 'private test',
    id: uid(),
    slide: slides[0].id,
    author: 'You',
    shared: false,
    done: false,
  });
  initial.copy.en.alt[slides[1].id] = 'Second';
  initial.status = 'Accepted';
  const v = derive(initial, [slides[1], slides[0], ...slides.slice(2)]);
  expect(v.status).toBe('New');
  expect(v.notes).toHaveLength(0);
  expect(findings(v, slides[0]).some((x) => x.label === 'Duplicate')).toBe(true);
  expect(await (await pack(initial)).text()).not.toContain('private test');
  const zip = await pack(v);
  const restored = await unpack(zip, read);
  expect(restored.slides.map((s) => s.hash)).toEqual(v.slides.map((s) => s.hash));
  expect(restored.copy.en.alt[restored.slides[0].id]).toBe('Second');
  const entries = unzipSync(new Uint8Array(await zip.arrayBuffer()));
  entries['media/001.jpg'][0] ^= 1;
  await expect(
    unpack(new Blob([zipSync(entries, { level: 0 }) as Uint8Array<ArrayBuffer>]), read),
  ).rejects.toThrow('Checksum');
});
test('project ACL, no symlinks, revision conflict, request replay and agent handoff', async () => {
  const root = mkdtempSync(join(tmpdir(), 'check-'));
  const writer = local(root, 'one', 'write'),
    reader = local(root, 'one', 'read');
  const dir = join(root, 'one', 'inbox');
  copyFileSync('pwa/192.png', join(dir, 'a.png'));
  symlinkSync(join(dir, 'a.png'), join(dir, 'link.png'));
  const q = { project: 'one', op: 'series_create', files: ['a.png'], requestId: 'req1', revision: 0 };
  expect(() => reader.run(q)).toThrow('denied');
  expect(() => writer.run({ ...q, project: 'two' })).toThrow('denied');
  expect(() => writer.run({ ...q, files: ['../b.png'] })).toThrow('invalid_file');
  expect(() => writer.run({ ...q, files: ['link.png'] })).toThrow();
  const first = writer.run(q);
  expect(writer.run(q)).toEqual(first);
  expect(() => writer.run({ ...q, requestId: 'other' })).toThrow('stale_revision');
  copyFileSync('pwa/512.png', join(dir, 'a.png'));
  expect(() => writer.run(q)).toThrow('request_conflict');
  const req = { project: 'one', version: first.version };
  const second = writer.run({
    ...q,
    version: first.version,
    op: 'version_add',
    revision: 1,
    requestId: 'v2',
  });
  const target = { ...req, version: second.version };
  writer.run({ ...target, op: 'check_run', revision: 2, requestId: 'check' });
  writer.run({ ...target, op: 'review_note_add', text: 'Please review', revision: 3, requestId: 'note' });
  writer.run({ ...target, op: 'copy_put', text: 'Olá', language: 'pt-BR', revision: 4, requestId: 'copy' });
  writer.run({ ...target, op: 'review_submit', revision: 5, requestId: 'submit' });
  const name = await writer.handoff(second.version);
  const v = await unpack(Bun.file(join(root, 'one', 'outbox', name)), read);
  expect(v.notes[0].text).toBe('Please review');
  expect(v.copy['pt-BR'].description).toBe('Olá');
  writer.close();
  reader.close();
});
import { deliver } from './destination';
test('destination refuses unapproved actions, reconciles lost receipt without a second write', async () => {
  const input = new Blob(['en, pt-BR. Suggest cover titles.']);
  let writes = 0,
    receipt: unknown;
  const fake = async (url: string, opts: RequestInit) => {
    if (url.endsWith('capabilities'))
      return Response.json({ actions: ['suggest'], maxBytes: 200, cost: 'free', receiptLookup: true });
    if (url.includes('receipts'))
      return receipt ? Response.json(receipt) : new Response(null, { status: 404 });
    writes++;
    const headers = new Headers(opts.headers);
    receipt = {
      key: headers.get('Idempotency-Key'),
      sha256: headers.get('X-Content-SHA256'),
      id: 'demo',
      status: 'complete',
      suggestions: { en: 'Light', 'pt-BR': 'Luz' },
    };
    throw Error('Disconnected');
  };
  const ask = (approve: boolean) =>
    deliver('https://example.invalid', 'suggest', input, 'test', async () => approve, fake);
  await expect(ask(false)).rejects.toThrow('Declined');
  expect(writes).toBe(0);
  await expect(ask(true)).rejects.toThrow('Disconnected');
  expect((await ask(true)).suggestions).toEqual({ en: 'Light', 'pt-BR': 'Luz' });
  expect(writes).toBe(1);
});

test('restore rejects detached files, stale checksums and feedback for an absent slide', async () => {
  const v = version([await read(new File(['sample'], 'photo.jpg', { type: 'image/jpeg' }))]);
  const zip = await pack(v, true, undefined, [{ slide: 1, text: 'Keep' }]);
  const restored = await unpack(zip, read);
  expect(restored.notes[0].slide).toBe(restored.slides[0].id);
  const files = unzipSync(new Uint8Array(await zip.arrayBuffer()));
  const m = JSON.parse(strFromU8(files['manifest.json']));
  const modified = (patch: object, extra = {}) => new Blob([
    zipSync({ ...files, ...extra, 'manifest.json': new TextEncoder().encode(JSON.stringify({ ...m, ...patch })) },
      { level: 0 }) as Uint8Array<ArrayBuffer>,
  ]);
  for (const slide of [0, 1.1, 2, '1'])
    await expect(unpack(modified({ feedback: [{ slide, text: 'invalid' }] }), read)).rejects.toThrow('feedback');
  const checksums = { ...m.checksums, 'media/002.jpg': m.assets[0].sha256 };
  await expect(unpack(modified({ checksums }), read)).rejects.toThrow('complete');
  await expect(unpack(modified({ checksums }, { 'media/002.jpg': files['media/001.jpg'] }), read))
    .rejects.toThrow('Unexpected');
  await expect(unpack(modified({}, { 'MEDIA/001.JPG': files['media/001.jpg'] }), read))
    .rejects.toThrow('Unsupported');
});
