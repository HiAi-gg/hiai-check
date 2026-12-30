import { inspect } from './inspect';
import { uid, digest, type Asset } from './model';
export async function analyze(
  file: File,
  signal: AbortSignal,
  progress: (n: number) => void,
): Promise<Asset> {
  const video = file.type.startsWith('video/') || /\.(mp4|mov|webm|mkv|avi|m4v)$/i.test(file.name);
  const a: Asset = {
    file,
    id: uid(),
    hash: await digest(file, signal),
    video,
    w: 0,
    h: 0,
    duration: 0,
    peak: null,
    rows: [],
  };
  const url = URL.createObjectURL(file);
  try {
    if (!file.size) throw Error('Empty file');
    if (video) Object.assign(a, await inspect(file, url, signal, progress));
    else {
      if (!/^image\/(jpeg|png|gif|webp|avif|heic|heif)$/i.test(file.type))
        throw Error('Unsupported image type');
      const img = new Image();
      img.src = url;
      await img.decode();
      a.w = img.naturalWidth;
      a.h = img.naturalHeight;
    }
  } catch (e) {
    signal.throwIfAborted();
    a.error = e instanceof Error ? e.message : 'Cannot decode. Try another format.';
  } finally {
    URL.revokeObjectURL(url);
  }
  return a;
}
export async function frameCopy(el: HTMLVideoElement | HTMLImageElement, target: number, zoom: number) {
  const video = el instanceof HTMLVideoElement;
  const w = video ? el.videoWidth : el.naturalWidth,
    h = video ? el.videoHeight : el.naturalHeight;
  if (!w || !h) throw Error('Wait for the picture to load.');
  const r = target || w / h,
    sw = Math.min(w, h * r) / zoom,
    sh = sw / r;
  const canvas = document.createElement('canvas');
  canvas.width = Math.max(1, Math.round(sw));
  canvas.height = Math.max(1, Math.round(sh));
  canvas
    .getContext('2d')!
    .drawImage(el, (w - sw) / 2, (h - sh) / 2, sw, sh, 0, 0, canvas.width, canvas.height);
  return new Promise<Blob>((ok, fail) =>
    canvas.toBlob((b) => (b ? ok(b) : fail(Error('Frame unavailable'))), 'image/jpeg', 0.94),
  );
}
export async function imageCover(file: File): Promise<Blob> {
  if (!/^image\//i.test(file.type)) throw Error('Choose an image file for the cover.');
  const url = URL.createObjectURL(file);
  try {
    const img = new Image();
    img.src = url;
    await img.decode();
    const maxDim = 2048;
    const scale = Math.min(1, maxDim / Math.max(img.naturalWidth, img.naturalHeight));
    const canvas = document.createElement('canvas');
    canvas.width = Math.max(1, Math.round(img.naturalWidth * scale));
    canvas.height = Math.max(1, Math.round(img.naturalHeight * scale));
    canvas.getContext('2d')!.drawImage(img, 0, 0, canvas.width, canvas.height);
    return await new Promise<Blob>((ok, fail) =>
      canvas.toBlob((b) => (b ? ok(b) : fail(Error('Cover unavailable'))), 'image/jpeg', 0.94),
    );
  } finally {
    URL.revokeObjectURL(url);
  }
}
