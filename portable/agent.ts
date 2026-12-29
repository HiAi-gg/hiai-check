import { Database } from 'bun:sqlite';
import { join, resolve } from 'node:path';
import {
  constants,
  openSync,
  closeSync,
  readSync,
  writeSync,
  fstatSync,
  mkdirSync,
  renameSync,
  unlinkSync,
} from 'node:fs';
import { createInterface } from 'node:readline';
import { createHash } from 'node:crypto';
import { version, uid, type Asset } from './src/model';
import { pack } from './src/pack';

type Source = { sha256: string; ext: string; mime: string; width:number; height:number; bytes: number };
type RecordV = {
  series: string;
  id: string;
  files: Source[];
  notes: { text: string; slide: number }[];
  copy: Record<string, string>;
  language: string;
  report?: unknown[];
  submitted: boolean;
};
type Data = { revision: number; versions: RecordV[] };
type RequestData = {
  project: string;
  op: string;
  requestId?: string;
  revision?: number;
  series?: string;
  version?: string;
  files?: string[];
  slide?: number;
  text?: string;
  language?: string;
};
const read = ['capabilities', 'projects_list', 'videos_list', 'video_get', 'report_get', 'review_notes_list'];
const write = [
  'series_create',
  'version_add',
  'slide_add',
  'check_run',
  'copy_put',
  'review_note_add',
  'review_submit',
];
const types: Record<string, string> = {
  mp4: 'video/mp4',
  mov: 'video/quicktime',
  webm: 'video/webm',
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  png: 'image/png',
  webp: 'image/webp',
};
const fail = (code: string): never => {
  throw new Error(code);
};
function safeSource(root: string, name: string): Source {
  if (typeof name !== 'string' || !/^[-a-zA-Z0-9_][-. a-zA-Z0-9_]{0,150}\.[a-zA-Z0-9]+$/.test(name))
    fail('invalid_file');
  const ext = name.split('.').pop()!.toLowerCase(),
    mime = types[ext];
  if (!Object.hasOwn(types, ext)) fail('invalid_type');
  const fd = openSync(
    join(root, 'inbox', name),
    constants.O_RDONLY | constants.O_NOFOLLOW | constants.O_NONBLOCK,
  );
  const tmp = join(root, 'objects', uid());
  try {
    const st = fstatSync(fd);
    if (!st.isFile() || st.size > 512 * 1024 * 1024 || !st.size) fail('invalid_size');
    const out = openSync(tmp, 'wx', 0o600),
      hash = createHash('sha256');
    try {
      const buf = Buffer.alloc(1048576);
      let n,
        bytes = 0;
      while ((n = readSync(fd, buf, 0, buf.length, null)) > 0) {
        bytes += n;
        if (bytes > st.size) fail('source_changed');
        hash.update(buf.subarray(0, n));
        if (writeSync(out, buf, 0, n) !== n) fail('short_write');
      }
      if (bytes !== st.size) fail('source_changed');
    } finally {
      closeSync(out);
    }
    const sha256 = hash.digest('hex');
    const probe = Bun.spawnSync(
      [
        'ffprobe',
        '-v',
        'error',
        '-protocol_whitelist',
        'file',
        '-format_whitelist',
        'mov,matroska,webm,jpeg_pipe,png_pipe,webp_pipe',
        '-select_streams',
        'v:0',
        '-show_entries',
        'stream=width,height,codec_name',
        '-of',
        'json',
        tmp,
      ],
      { timeout: 10000 },
    );
    const stream = probe.exitCode === 0 && JSON.parse(probe.stdout.toString()).streams?.[0];
    if (!stream?.width || !stream.height || stream.width * stream.height > 50000000) fail('invalid_media');
    if (
      mime.startsWith('image/') &&
      stream.codec_name !==
        ({ jpeg: 'mjpeg', jpg: 'mjpeg', png: 'png', webp: 'webp' } as Record<string, string>)[ext]
    )
      fail('invalid_type');
    renameSync(tmp, join(root, 'objects', sha256));
    return { sha256, ext, mime, width:stream.width,height:stream.height, bytes: st.size };
  } finally {
    closeSync(fd);
    try {
      unlinkSync(tmp);
    } catch {}
  }
}
export function local(root: string, project: string, scope: string) {
  if (!/^[a-z0-9_-]{1,60}$/i.test(project)) fail('invalid_project');
  const dir = resolve(root, project);
  for (const name of ['inbox', 'objects', 'outbox'])
    mkdirSync(join(dir, name), { recursive: true, mode: 0o700 });
  const db = new Database(join(dir, 'state.sqlite'));
  db.exec(
    'CREATE TABLE IF NOT EXISTS state(id INTEGER PRIMARY KEY,data TEXT);CREATE TABLE IF NOT EXISTS receipts(id TEXT PRIMARY KEY,hash TEXT,result TEXT)',
  );
  const ops = scope === 'write' ? [...read, ...write] : read;
  function run(q: RequestData) {
    if (q.project !== project || !ops.includes(q.op)) fail('denied');
    return db
      .transaction(() => {
        const row = db.query('SELECT data FROM state WHERE id=1').get() as { data: string } | null;
        const data: Data = row ? JSON.parse(row.data) : { revision: 0, versions: [] };
        const revision = data.revision;
        const v = data.versions.find((x) => x.id === q.version);
        if (q.op === 'capabilities') return { project, ops, external: false, revision };
        if (q.op === 'projects_list') return { projects: [project], revision };
        if (q.op === 'videos_list')
          return {
            revision,
            versions: data.versions.map((x) => ({ id: x.id, series: x.series, submitted: x.submitted })),
          };
        if (read.includes(q.op)) {
          if (!v) return fail('not_found');
          return {
            revision,
            value: q.op === 'report_get' ? v.report : q.op === 'review_notes_list' ? v.notes : v,
          };
        }
        if (!q.requestId || !/^[-\w]{1,100}$/.test(q.requestId)) return fail('missing_request_id');
        const adding = ['series_create', 'version_add', 'slide_add'].includes(q.op);
        if (adding && (!Array.isArray(q.files) || !q.files.length || q.files.length > 100))
          fail('missing_files');
        const files = adding ? q.files!.map((name) => safeSource(dir, name)) : [];
        const hash = createHash('sha256')
          .update(JSON.stringify([q, files]))
          .digest('hex');
        const prior = db.query('SELECT hash,result FROM receipts WHERE id=?').get(q.requestId) as {
          hash: string;
          result: string;
        } | null;
        if (prior) return prior.hash === hash ? JSON.parse(prior.result) : fail('request_conflict');
        if (q.revision !== revision) fail('stale_revision');
        let target = v;
        if (adding) {
          if (q.op !== 'series_create' && !v) return fail('not_found');
          const list = q.op === 'slide_add' ? [...v!.files, ...files] : files;
          if (list.length > 100 || (list.length > 1 && list.some((f) => f.mime.startsWith('video'))))
            fail('invalid_series');
          target = {
            series: q.op === 'series_create' ? uid() : v!.series,
            id: uid(),
            files: list,
            language: 'en',
            notes: [],
            copy: {},
            submitted: false,
          };
          data.versions.push(target);
        }
        if (!target) return fail('not_found');
        const t = target;
        if (q.op === 'check_run') {
          t.report = t.files.map((f) => {
            const path = join(dir, 'objects', f.sha256);
            const video = f.mime.startsWith('video');
            const r = Bun.spawnSync(
              video
                ? [process.execPath, join(import.meta.dir, 'deep.ts'), path]
                : [
                    'ffmpeg',
                    '-nostdin',
                    '-v',
                    'error',
                    '-xerror',
                    '-protocol_whitelist',
                    'file',
                    '-format_whitelist',
                    'jpeg_pipe,png_pipe,webp_pipe',
                    '-i',
                    path,
                    '-frames:v',
                    '1',
                    '-f',
                    'null',
                    '-',
                  ],
              { timeout: 610000 },
            );
            return r.exitCode
              ? { error: 'decode_failed' }
              : video
                ? JSON.parse(r.stdout.toString())
                : { sha256: f.sha256, decoded: true };
          });
        }
        if (q.op === 'copy_put' || q.op === 'review_note_add') {
          if (typeof q.text !== 'string' || !q.text.trim() || q.text.length > 10000)
            return fail('invalid_text');
          if (q.op === 'copy_put') {
            t.language = Intl.getCanonicalLocales(q.language ?? 'en')[0] || 'en';
            t.copy[t.language] = q.text;
          } else {
            const slide = q.slide ?? 1;
            if (!Number.isInteger(slide) || !t.files[slide - 1]) fail('invalid_slide');
            t.notes.push({ text: q.text, slide });
          }
        }
        t.submitted = q.op === 'review_submit';
        const result = { revision: ++data.revision, series: t.series, version: t.id, submitted: t.submitted };
        db.query('INSERT OR REPLACE INTO state VALUES(1,?)').run(JSON.stringify(data));
        db.query('INSERT INTO receipts VALUES(?,?,?)').run(q.requestId, hash, JSON.stringify(result));
        return result;
      })
      .immediate();
  }
  async function handoff(id: string) {
    const t = run({ project, op: 'video_get', version: id }).value as RecordV;
    if (!t.submitted) fail('not_submitted');
    const slides: Asset[] = t.files.map((f) => ({
      file: new File([Bun.file(join(dir, 'objects', f.sha256))], 'asset.' + f.ext, { type: f.mime }),
      hash: f.sha256,
      id: uid(),
      video: f.mime.startsWith('video'),
      w: f.width,
      h: f.height,
      rows: [],
      peak: null,
      duration: 0,
    }));
    const v = version(slides, t.language);
    v.id = t.id;
    v.copy[t.language].description = t.copy[t.language] ?? '';
    await Bun.write(join(dir, 'outbox', t.id + '.zip'), await pack(v, true, undefined, t.notes));
    return t.id + '.zip';
  }
  return { ops, run, handoff, close: () => db.close() };
}
export const schema = {
  type: 'object',
  properties: {
    project: { type: 'string' },
    requestId: { type: 'string' },
    revision: { type: 'integer' },
    version: { type: 'string' },
    files: { type: 'array', items: { type: 'string' } },
    text: { type: 'string' },
    language: { type: 'string' },
    slide: { type: 'integer' },
  },
  required: ['project'],
  additionalProperties: false,
};
function reason(e: unknown) {
  return e instanceof Error && /^[a-z_]+$/.test(e.message) ? e.message : 'operation_failed';
}
if (import.meta.main) {
  process.umask(0o077);
  const [mode, arg] = process.argv.slice(2);
  const api = local(
    process.env.CHECK_ROOT || '.check',
    process.env.CHECK_PROJECT || 'default',
    process.env.CHECK_SCOPE || 'read',
  );
  if (mode === 'http') {
    const token = process.env.CHECK_TOKEN;
    if (!token || token.length < 32) throw Error('Set CHECK_TOKEN (32+ characters)');
    Bun.serve({
      hostname: '127.0.0.1',
      port: 4181,
      maxRequestBodySize: 65536,
      async fetch(req) {
        if (
          req.method !== 'POST' ||
          req.headers.has('origin') ||
          new URL(req.url).pathname !== '/v1' ||
          req.headers.get('authorization') !== 'Bearer ' + token
        )
          return new Response(null, { status: 403 });
        try {
          return Response.json(api.run((await req.json()) as RequestData));
        } catch (e) {
          return Response.json({ error: reason(e) }, { status: 400 });
        }
      },
    });
  } else if (mode === 'mcp') {
    const info = { name: 'hiai-check', version: '0.2.2' };
    for await (const line of createInterface({ input: process.stdin })) {
      let id = null;
      try {
        if (line.length > 65536) fail('too_large');
        const m = JSON.parse(line);
        id = m.id;
        if (id === undefined) continue;
        let result: unknown;
        if (m.method === 'initialize')
          result = { protocolVersion: '2025-11-25', serverInfo: info, capabilities: { tools: {} } };
        else if (m.method === 'ping') result = {};
        else if (m.method === 'tools/list')
          result = {
            tools: api.ops.map((name) => ({
              name,
              description:
                name.replaceAll('_', ' ') +
                ' in the configured local project. Writes require requestId and revision.',
              inputSchema: schema,
            })),
          };
        else if (m.method === 'tools/call') {
          try {
            result = {
              content: [
                { type: 'text', text: JSON.stringify(api.run({ ...m.params.arguments, op: m.params.name })) },
              ],
            };
          } catch (e) {
            result = { isError: true, content: [{ type: 'text', text: reason(e) }] };
          }
        } else {
          console.log(
            JSON.stringify({ jsonrpc: '2.0', id, error: { code: -32601, message: 'Method not found' } }),
          );
          continue;
        }
        console.log(JSON.stringify({ jsonrpc: '2.0', id, result }));
      } catch {
        console.log(
          JSON.stringify({ jsonrpc: '2.0', id, error: { code: -32600, message: 'Invalid request' } }),
        );
      }
    }
  } else if (mode === 'handoff' && process.env.CHECK_SCOPE === 'write') console.log(await api.handoff(arg));
  else if (mode === 'call') console.log(JSON.stringify(api.run(JSON.parse(arg))));
  else fail('usage');
}
