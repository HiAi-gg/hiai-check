/** Full decode for trusted local media. Never accept a URL or expose this as an upload route. */
import { createHash } from 'node:crypto';
import { createReadStream } from 'node:fs';
import { resolve } from 'node:path';
import { stat } from 'node:fs/promises';
import { spawn } from 'node:child_process';
import { createInterface } from 'node:readline';
const arg = process.argv[2];
if (!arg) throw Error('Usage: bun deep.ts path/to/video.mp4');
const path = resolve(arg);
if (!(await stat(path)).isFile()) throw Error('Choose a local file');
const hash = createHash('sha256');
for await (const chunk of createReadStream(path)) hash.update(chunk);
const sha256 = hash.digest('hex');
const input = ['-protocol_whitelist', 'file', '-format_whitelist', 'mov,matroska,webm,avi', '-i', path];
const info = Bun.spawnSync([
  'ffprobe',
  '-v',
  'error',
  '-show_entries',
  'stream=index,codec_type,width,height,avg_frame_rate,r_frame_rate,bit_rate,channels,channel_layout,sample_rate,codec_name:stream_side_data=rotation:format=duration,format_name,size,bit_rate',
  '-of',
  'json',
  ...input,
]);
if (info.exitCode !== 0) throw Error('Unable to probe the file. Check ffprobe and the container format.');
const meta = JSON.parse(info.stdout.toString());
if (!meta.streams.some((s: { codec_type: string }) => s.codec_type === 'video'))
  throw Error('No video track found');
const hasAudio = meta.streams.some((s: { codec_type: string }) => s.codec_type === 'audio');
const allTracks = Bun.spawnSync(
  [
    'ffmpeg',
    '-nostdin',
    '-v',
    'error',
    '-xerror',
    ...input,
    '-map',
    '0:v',
    '-map',
    '0:a?',
    '-f',
    'null',
    '-',
  ],
  { timeout: 600000 },
);
if (allTracks.exitCode !== 0) throw Error('Corrupt or unsupported track. Full decode failed.');
const command = [
  '-nostdin',
  '-hide_banner',
  '-nostats',
  '-xerror',
  ...input,
  '-map',
  '0:v:0',
  '-vf',
  'blackframe=amount=98:threshold=24,freezedetect=n=-50dB:d=1,vfrdet',
  ...(hasAudio
    ? ['-map', '0:a:0', '-af', 'silencedetect=n=-50dB:d=0.5,ebur128=peak=true:framelog=verbose']
    : []),
  '-f',
  'null',
  '-',
];
const child = spawn('ffmpeg', command, { stdio: ['ignore', 'ignore', 'pipe'], timeout: 600000 });
const done = new Promise<number | null>((ok, fail) => {
  child.on('error', fail);
  child.on('close', ok);
});
const silences: { start: number; end: number | null }[] = [];
let variableFrameFraction: number | null = null;
const events: { seconds: number; kind: string }[] = [];
let integratedLUFS: number | null = null,
  truePeakDBTP: number | null = null,
  blackFrames = 0,
  holds = 0;
for await (const line of createInterface({ input: child.stderr })) {
  const start = line.match(/silence_start:\s*([\d.]+)/);
  const end = line.match(/silence_end: ([\d.]+)/);
  const vfr = line.match(/VFR:([\d.]+)/);
  if (vfr) variableFrameFraction = Number(vfr[1]);
  if (start && silences.length < 500) silences.push({ start: Number(start[1]), end: null });
  if (end && silences.at(-1)?.end === null) silences.at(-1)!.end = Number(end[1]);
  const b = line.match(/blackframe.*\bt:([\d.]+)/);
  const f = line.match(/freeze_start:\s*([\d.]+)/);
  const l = line.match(/I:\s*(-?[\d.]+) LUFS/);
  const p = line.match(/Peak:\s*(-?[\d.]+) dBFS/);
  if (b) blackFrames++;
  if (f) holds++;
  if ((b || f) && events.length < 250)
    events.push({ seconds: Number((b || f)![1]), kind: b ? 'near-black' : 'possible hold' });
  if (l) integratedLUFS = Number(l[1]);
  if (p) truePeakDBTP = Number(p[1]);
}
if ((await done) !== 0) throw Error('Full decode failed or exceeded ten minutes. No result issued.');
console.log(
  JSON.stringify(
    {
      method: 'full decode',
      schema: 'check.full/1',
      sha256,
      allTracksDecoded: true,
      measurements: 'first video and first audio stream',
      variableFrameFraction,
      silences,
      overload: truePeakDBTP === null ? null : truePeakDBTP >= 0,
      ...meta,
      hasAudio,
      integratedLUFS,
      truePeakDBTP,
      blackFrames,
      holds,
      events,
      truncated: blackFrames + holds > events.length,
    },
    null,
    2,
  ),
);
