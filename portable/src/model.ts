import { sha256 } from '@noble/hashes/sha2.js';
import { bytesToHex } from '@noble/hashes/utils.js';
import { issues, type Reading } from './inspect';
import { MEDIA_ALLOWED_TYPES, MEDIA_UPLOAD_MAX_BYTES } from './vendor/media';

export const profiles: Record<string, number> = {
  Original: 0,
  'Instagram Reels · 9:16': 9 / 16,
  'YouTube · 16:9': 16 / 9,
  'Instagram portrait · 4:5': 0.8,
  'TikTok · 9:16': 9 / 16,
  'Square · 1:1': 1,
  'Grid · 3:4': 0.75,
  Custom: 0,
};
export type Copy = {
  title: string;
  description: string;
  tags: string;
  comment: string;
  alt: Record<string, string>;
};
export const blank = (): Copy => ({ title: '', description: '', tags: '', comment: '', alt: {} });
export type Note = {
  id: string;
  slide: string;
  author: string;
  text: string;
  at?: number;
  end?: number;
  done: boolean;
  shared: boolean;
};
export type Asset = {
  id: string;
  file: File;
  hash: string;
  w: number;
  h: number;
  video: boolean;
  duration: number;
  peak: number | null;
  rows: Reading[];
  error?: string;
  full?: { summary: string; events: { time: number; label: string }[] };
};
export type Version = {
  id: string;
  slides: Asset[];
  language: string;
  copy: Record<string, Copy>;
  profile: string;
  custom: number;
  notes: Note[];
  status: string;
  rights: string;
  cover?: Blob;
  position: number;
  reviewed?: string;
};
export type LibrarySort = 'project' | 'newest' | 'name' | 'status' | 'type';
export type Series = {
  id: string;
  name: string;
  versions: Version[];
  active: number;
  revision: number;
  project?: string;
  updatedAt?: number;
};
const statusOrder = ['New', 'Reviewed', 'Needs changes', 'Accepted'];
export function normalizeProject(raw = ''): string {
  return raw.trim().replace(/\s+/g, ' ').slice(0, 48);
}
export function allProjects(items: Series[], extra: string[] = []): string[] {
  const seen = new Map<string, string>();
  for (const name of [...extra, ...items.map((s) => s.project || '')]) {
    const clean = normalizeProject(name);
    if (clean && !seen.has(clean.toLowerCase())) seen.set(clean.toLowerCase(), clean);
  }
  return Array.from(seen.values()).sort((a, b) => a.localeCompare(b, undefined, { sensitivity: 'base' }));
}
export function sortSeries(items: Series[], mode: LibrarySort): Series[] {
  const list = [...items];
  const isVideo = (s: Series) => Boolean(s.versions[s.active]?.slides[0]?.video);
  const byNewest = (a: Series, b: Series) => (b.updatedAt ?? 0) - (a.updatedAt ?? 0);
  return list.sort((a, b) => {
    if (mode === 'project') {
      const pa = normalizeProject(a.project);
      const pb = normalizeProject(b.project);
      if (!pa !== !pb) return pa ? -1 : 1;
      const cmp = pa.localeCompare(pb, undefined, { sensitivity: 'base' });
      return cmp || byNewest(a, b);
    }
    if (mode === 'name') return a.name.localeCompare(b.name, undefined, { sensitivity: 'base' });
    if (mode === 'status') {
      const sa = statusOrder.indexOf(a.versions[a.active]?.status ?? '');
      const sb = statusOrder.indexOf(b.versions[b.active]?.status ?? '');
      return (sa < 0 ? 99 : sa) - (sb < 0 ? 99 : sb) || byNewest(a, b);
    }
    if (mode === 'type') return Number(isVideo(b)) - Number(isVideo(a)) || byNewest(a, b);
    return byNewest(a, b);
  });
}
export function groupByProject(items: Series[]): { name: string; items: Series[] }[] {
  const map = new Map<string, Series[]>();
  for (const item of items) {
    const key = normalizeProject(item.project);
    const bucket = map.get(key) ?? [];
    bucket.push(item);
    map.set(key, bucket);
  }
  return Array.from(map.entries())
    .sort(([a], [b]) => {
      if (!a !== !b) return a ? -1 : 1;
      return a.localeCompare(b, undefined, { sensitivity: 'base' });
    })
    .map(([name, group]) => ({ name, items: group }));
}
export const uid = () => crypto.randomUUID();
export function version(slides: Asset[], language = 'en'): Version {
  return {
    id: uid(),
    slides,
    language,
    copy: { [language]: blank() },
    profile: 'Original',
    custom: 1,
    notes: [],
    status: 'New',
    rights: 'Unverified',
    position: 0,
  };
}
export function series(name: string, v: Version, project = ''): Series {
  return {
    id: uid(),
    name,
    versions: [v],
    active: 0,
    revision: 0,
    project: normalizeProject(project),
    updatedAt: Date.now(),
  };
}
export async function digest(file: Blob, signal?: AbortSignal) {
  const hash = sha256.create();
  for (let n = 0; n < file.size; n += 2 ** 20) {
    signal?.throwIfAborted();
    hash.update(new Uint8Array(await file.slice(n, n + 2 ** 20).arrayBuffer()));
  }
  return bytesToHex(hash.digest());
}
export function ratio(v: Version) {
  return v.profile === 'Custom' ? Number(v.custom) || 0 : (profiles[v.profile] ?? 0);
}
export function findings(v: Version, a: Asset) {
  if (a.error) return [{ label: 'Decode error', detail: a.error, time: undefined }];
  const out = issues(a.rows, a.w, a.h, 'Original', a.peak);
  function warn(label: string, detail: string, time?: number) {
    out.push({ label, detail, time });
  }
  const target = ratio(v),
    first = v.slides[0];
  if (target && Math.abs(a.w / a.h / target - 1) > 0.02)
    warn('Check framing', 'Preview the centre crop or adjust your source.');
  if (!a.video) {
    if (v.slides.some((b) => b !== a && a.hash === b.hash))
      warn(
        'Duplicate',
        'Same bytes as slide ' +
          (v.slides.findIndex((b) => b !== a && a.hash === b.hash) + 1) +
          '. Check the order.',
      );
    if (a.w !== first.w || a.h !== first.h)
      warn('Different dimensions', 'Match the first slide or check the crop.');
    if (!MEDIA_ALLOWED_TYPES.some((t) => t === a.file.type) || a.file.size > MEDIA_UPLOAD_MAX_BYTES)
      warn('Check image compatibility', 'For the SDK image upload use JPEG, PNG, GIF or WebP up to 10 MiB.');
  } else {
    if (v.profile.includes('Reels') && a.duration > 90)
      warn('Long cut', 'Consider a shorter edit for the vertical feed.');
    if (v.profile !== 'Original' && a.file.type !== 'video/mp4')
      warn('Check playback', 'Consider an MP4 compatibility copy.');
    a.rows.forEach((r, i) => {
      if (i && Math.abs(r.light - a.rows[i - 1].light) > 120)
        warn('Brightness jump', 'Check the cut or flash.', r.time);
    });
  }
  return out;
}
export function derive(v: Version, slides: Asset[]): Version {
  const keep = new Set(slides.map((s) => s.id));
  return {
    ...version(slides, v.language),
    profile: v.profile,
    custom: v.custom,
    copy: Object.fromEntries(
      Object.entries(v.copy).map(([k, c]) => [
        k,
        { ...c, alt: Object.fromEntries(Object.entries(c.alt).filter(([id]) => keep.has(id))) },
      ]),
    ),
  };
}
export function report(v: Version) {
  return {
    schema: 'check.report/1',
    version: v.id,
    profile: v.profile,
    ratio: ratio(v),
    mode: 'quick',
    slides: v.slides.map((a, i) => ({
      slide: i + 1,
      sha256: a.hash,
      bytes: a.file.size,
      type: a.file.type,
      w: a.w,
      h: a.h,
      duration: a.duration,
      peak: a.peak,
      rows: a.rows,
      full: a.full,
      findings: findings(v, a),
      unchecked: a.video
        ? [...(a.full ? [] : ['full decode', 'codecs', 'fps', 'LUFS']), ...(a.peak === null ? ['audio'] : [])]
        : ['OCR', 'subject placement'],
    })),
  };
}
export function save(db: IDBDatabase, s: Series, remove = false) {
  return new Promise<void>((ok, fail) => {
    const tx = db.transaction('series', 'readwrite'),
      store = tx.objectStore('series');
    const read = store.get(s.id);
    tx.onabort = () => fail(tx.error ?? Error('Another window changed the project. Reload before editing.'));
    tx.oncomplete = () => ok();
    read.onsuccess = () => {
      if ((read.result?.revision ?? 0) !== s.revision) {
        tx.abort();
        return;
      }
      if (remove) store.delete(s.id);
      else store.put({ ...s, revision: s.revision + 1 });
    };
  });
}
export function library() {
  return new Promise<{ db: IDBDatabase; items: Series[] }>((ok, fail) => {
    const r = indexedDB.open('hiai-check', 1);
    r.onupgradeneeded = () => r.result.createObjectStore('series', { keyPath: 'id' });
    r.onerror = () => fail(r.error);
    r.onsuccess = () => {
      const db = r.result,
        req = db.transaction('series').objectStore('series').getAll();
      req.onerror = () => fail(req.error);
      req.onsuccess = () => ok({ db, items: req.result });
    };
  });
}
