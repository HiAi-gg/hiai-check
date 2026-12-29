import { Zip, ZipPassThrough, unzipSync, strFromU8 } from 'fflate';
import { digest, blank, version, uid, report, type Version, type Asset } from './model';
export const limit = 512 * 1024 * 1024;
export function textCopy(v: Version) {
  const c = v.copy[v.language];
  return [c.title, c.description, c.tags, c.comment, ...v.slides.map((a) => c.alt[a.id] || '')].join('\n\n');
}
export async function pack(
  v: Version,
  include = true,
  signal?: AbortSignal,
  feedback?: { text: string; slide: number }[],
) {
  const entries: Record<string, Blob> = {};
  const assets = v.slides.map((s, i) => {
    const path =
      'media/' +
      String(i + 1).padStart(3, '0') +
      '.' +
      (s.file.name.match(/\.([a-z0-9]{1,6})$/i)?.[1] || 'bin');
    if (include) entries[path] = s.file;
    return {
      path,
      sha256: s.hash,
      bytes: s.file.size,
      mime: s.file.type,
      width: s.w,
      height: s.h,
      alt: v.copy[v.language].alt[s.id] || '',
    };
  });
  const { title, description, tags, comment } = v.copy[v.language];
  if (v.cover) entries['cover.jpg'] = v.cover;
  entries['copy.txt'] = new Blob([textCopy(v)]);
  entries['report.json'] = new Blob([JSON.stringify(report(v), null, 2)]);
  const checksums: Record<string, string> = {};
  for (const [name, file] of Object.entries(entries)) checksums[name] = await digest(file, signal);
  assets.forEach((a) => {
    if (include && checksums[a.path] !== a.sha256) throw Error('Source changed');
  });
  entries['manifest.json'] = new Blob([
    JSON.stringify(
      {
        feedback,
        schema: 'check/1',
        version: v.id,
        profile: v.profile,
        custom: v.custom,
        language: v.language,
        title,
        description,
        tags,
        comment,
        assets,
        checksums,
        include,
      },
      null,
      2,
    ),
  ]);
  const chunks: BlobPart[] = [];
  let failure: Error | undefined;
  const zip = new Zip((err, part) => {
    if (err) failure = err;
    else chunks.push(part as Uint8Array<ArrayBuffer>);
  });
  if (Object.values(entries).reduce((n, b) => n + b.size, 0) > 2 ** 31)
    throw Error('Use individual downloads above 2 GiB.');
  for (const [path, file] of Object.entries(entries)) {
    const entry = new ZipPassThrough(path);
    zip.add(entry);
    for (let n = 0; n < file.size; n += 2 ** 20) {
      signal?.throwIfAborted();
      entry.push(new Uint8Array(await file.slice(n, n + 2 ** 20).arrayBuffer()));
    }
    entry.push(new Uint8Array(), true);
  }
  zip.end();
  if (failure) throw failure;
  return new Blob(chunks, { type: 'application/zip' });
}
export async function unpack(blob: Blob, read: (file: File) => Promise<Asset>) {
  if (blob.size > limit)
    throw Error('Restore packages up to 512 MiB. Choose the original files for larger projects.');
  const seen = new Set<string>();
  const names = new Set<string>();
  let total = 0;
  const files = unzipSync(new Uint8Array(await blob.arrayBuffer()), {
    filter: (e) => {
      if (
        e.compression !== 0 ||
        names.has(e.name.toLowerCase()) ||
        e.originalSize !== e.size ||
        seen.size > 106 ||
        !/^(media\/\d+\.[a-z0-9]+|cover\.jpg|report\.json|manifest\.json|copy\.txt)$/i.test(e.name) ||
        (total += e.originalSize) > limit
      )
        throw Error('Unsupported ZIP entry');
      names.add(e.name.toLowerCase());
      seen.add(e.name);
      return true;
    },
  });
  if (!files['manifest.json'] || files['manifest.json'].length > 2 ** 20) throw Error('Missing manifest');
  const m = JSON.parse(strFromU8(files['manifest.json']));
  if (
    m.schema !== 'check/1' ||
    m.include !== true ||
    !m.checksums ||
    typeof m.checksums !== 'object' ||
    Array.isArray(m.checksums) ||
    Object.keys(m.checksums).length !== seen.size - 1 ||
    typeof m.language !== 'string' ||
    !Array.isArray(m.assets) ||
    !m.assets.length ||
    m.assets.length > 100 ||
    !/^[a-z]{2,3}(-[a-z0-9]{2,8})*$/i.test(m.language)
  )
    throw Error('Expected a complete Check package');
  if (
    m.feedback !== undefined &&
    (!Array.isArray(m.feedback) ||
      m.feedback.some((f: { slide: number; text: string }) =>
        !f || !Number.isInteger(f.slide) || f.slide < 1 || f.slide > m.assets.length || typeof f.text !== 'string',
      ))
  ) throw Error('Invalid feedback slide');
  const media = new Set([...seen].filter((path) => path.startsWith('media/')));
  if (media.size !== m.assets.length || m.assets.some((a: { path: string }) => !a || !media.delete(a.path)))
    throw Error('Unexpected or missing media');
  const slides: Asset[] = [],
    copy = blank();
  for (const key of ['title', 'description', 'tags', 'comment'] as const) copy[key] = String(m[key] ?? '');
  for (const name of seen) {
    if (
      name !== 'manifest.json' &&
      (await digest(new Blob([files[name] as Uint8Array<ArrayBuffer>]))) !== m.checksums[name]
    )
      throw Error('Checksum mismatch');
  }
  for (const a of m.assets) {
    if (
      !seen.delete(a.path) ||
      !a.path.startsWith('media/') ||
      a.bytes !== files[a.path].length ||
      m.checksums[a.path] !== a.sha256
    )
      throw Error('Media mismatch');
    const asset = await read(
      new File([files[a.path] as Uint8Array<ArrayBuffer>], a.path.split('/')[1], { type: a.mime }),
    );
    if (asset.error || asset.hash !== a.sha256) throw Error('Media mismatch');
    slides.push(asset);
    copy.alt[asset.id] = String(a.alt ?? '');
  }
  const v = version(slides, m.language);
  v.copy[v.language] = copy;
  v.profile = String(m.profile || 'Original');
  v.custom = Number(m.custom) || 1;
  if (files['cover.jpg'])
    v.cover = new Blob([files['cover.jpg'] as Uint8Array<ArrayBuffer>], { type: 'image/jpeg' });
  if (Array.isArray(m.feedback))
    for (const item of m.feedback)
      v.notes.push({
        id: uid(),
        slide: slides[item.slide - 1].id,
        text: String(item.text),
        author: 'Agent',
        shared: true,
        done: false,
      });
  return v;
}
