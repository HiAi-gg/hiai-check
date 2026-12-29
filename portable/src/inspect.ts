export type Profile = 'Original' | 'Vertical' | 'Landscape' | 'Square';
export type Reading = { time: number; light: number; change: number; dark: boolean };
export const profiles: Record<Profile, number> = {
  Original: 0,
  Vertical: 9 / 16,
  Landscape: 16 / 9,
  Square: 1,
};
export function frame(pixels: Uint8ClampedArray, previous: Uint8Array | null, time: number) {
  const n = pixels.length / 4,
    gray = new Uint8Array(n);
  let sum = 0,
    diff = 0,
    blacks = 0;
  for (let i = 0; i < n; i++) {
    const j = i * 4,
      value = Math.round(0.2126 * pixels[j] + 0.7152 * pixels[j + 1] + 0.0722 * pixels[j + 2]);
    gray[i] = value;
    if (value < 14) blacks++;
    sum += value;
    if (previous) diff += Math.abs(previous[i] - value);
  }
  return {
    gray,
    reading: { time, light: sum / n, change: previous ? diff / n : Infinity, dark: blacks / n >= 0.98 },
  };
}
export function issues(rows: Reading[], w: number, h: number, profile: Profile, peak: number | null) {
  const result: { label: string; detail: string; time?: number }[] = [];
  const ratio = profiles[profile];
  if (ratio && Math.abs(w / h / ratio - 1) > 0.02)
    result.push({
      label: 'Check framing',
      detail: profile + ' framing expected. Review the crop before exporting.',
    });
  if (Math.min(w, h) < 720)
    result.push({ label: 'Low resolution', detail: 'The shorter side is under 720 pixels.' });
  if (peak !== null && peak < 0.001)
    result.push({
      label: 'Near silence',
      detail: 'Decoded audio peaks below −60 dBFS. Check if silence is intentional.',
    });
  if (peak !== null && peak >= 0.999)
    result.push({
      label: 'High audio peak',
      detail: 'Samples reach full scale. Listen for possible distortion.',
    });
  for (let i = 0; i < rows.length;) {
    const first = i;
    if (rows[i].dark) {
      while (rows[i]?.dark) i++;
      result.push({
        label: 'Near-black image',
        time: rows[first].time,
        detail: i - first + ' dark sample(s). Check transitions and fades.',
      });
    } else if (rows[i].change < 0.65) {
      while (i < rows.length && !rows[i].dark && rows[i].change < 0.65) i++;
      if (i - first >= 3 && rows[i - 1].time - rows[Math.max(0, first - 1)].time >= 1)
        result.push({
          label: 'Possible still section',
          time: rows[Math.max(0, first - 1)].time,
          detail: 'Very little change across successive samples. Check for an unintended hold.',
        });
    } else i++;
  }
  return result;
}
function waitFor(v: HTMLVideoElement, name: string, signal: AbortSignal) {
  return new Promise<void>((ok, fail) => {
    const finish = () => {
      clearTimeout(timer);
      v.removeEventListener(name, ready);
      v.removeEventListener('error', bad);
      signal.removeEventListener('abort', bad);
    };
    const ready = () => {
      finish();
      ok();
    };
    const bad = () => {
      finish();
      fail(new Error('Cannot read this video. Try a local H.264 MP4 file.'));
    };
    const timer = setTimeout(bad, 15000);
    v.addEventListener(name, ready);
    v.addEventListener('error', bad);
    signal.addEventListener('abort', bad);
    if (signal.aborted || v.error) bad();
  });
}
async function audio(file: File, duration: number) {
  if (file.size > 24 * 1024 * 1024 || duration > 90) return null;
  try {
    const ctx = new OfflineAudioContext(2, 1, 44100);
    const decoded = await ctx.decodeAudioData(await file.arrayBuffer());
    let peak = 0;
    for (let ch = 0; ch < decoded.numberOfChannels; ch++) {
      const values = decoded.getChannelData(ch);
      for (let i = 0; i < values.length; i++) peak = Math.max(peak, Math.abs(values[i]));
    }
    return peak;
  } catch {
    return null;
  }
}
export async function inspect(file: File, src: string, signal: AbortSignal, progress: (n: number) => void) {
  const v = document.createElement('video');
  v.muted = true;
  v.playsInline = true;
  v.preload = 'auto';
  try {
    v.src = src;
    if (v.readyState < 1) await waitFor(v, 'loadedmetadata', signal);
    const { videoWidth: w, videoHeight: h, duration } = v;
    if (!(w && h && duration > 0 && Number.isFinite(duration)))
      throw new Error('Unsupported or empty video.');
    const canvas = document.createElement('canvas');
    canvas.width = 96;
    canvas.height = 54;
    const ctx = canvas.getContext('2d', { willReadFrequently: true });
    if (!ctx) throw new Error('Frame decoding is not available on this device.');
    const rows: Reading[] = [];
    let prev: Uint8Array | null = null;
    const count = Math.max(2, Math.min(96, Math.ceil(duration * 4) + 1));
    for (let i = 0; i < count; i++) {
      signal.throwIfAborted();
      const target = ((duration - Math.min(0.05, duration / 4)) * i) / (count - 1);
      if (i === 0) {
        if (v.readyState < 2) await waitFor(v, 'loadeddata', signal);
      } else {
        const pending = waitFor(v, 'seeked', signal);
        v.currentTime = target;
        await pending;
      }
      ctx.drawImage(v, 0, 0, 96, 54);
      const { gray, reading } = frame(ctx.getImageData(0, 0, 96, 54).data, prev, target);
      prev = gray;
      rows.push(reading);
      progress(Math.round((95 * (i + 1)) / count));
    }
    const peak = await audio(file, duration);
    signal.throwIfAborted();
    return { w, h, duration, rows, peak };
  } finally {
    v.removeAttribute('src');
    v.load();
  }
}
