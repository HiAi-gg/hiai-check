import { test, expect } from 'bun:test';
import { frame, issues } from './src/inspect';
import { handle } from './serve';
const color = (n: number) => new Uint8ClampedArray([n, n, n, 255, n, n, n, 255]);
test('groups dark frames, avoids spurious still warnings', () => {
  const rows = [0, 1, 2, 3, 4].map((t) => frame(color(0), new Uint8Array(2), t).reading);
  expect(issues(rows, 1080, 1920, 'Vertical', 0.5).map((x) => x.label)).toEqual(['Near-black image']);
});
test('compares samples and identifies a hold', () => {
  const rows = [0, 1, 2, 3, 4].map((t) => frame(color(150), new Uint8Array([150, 150]), t).reading);
  expect(issues(rows, 1920, 1080, 'Original', null)[0].time).toBe(0);
  expect(frame(color(200), new Uint8Array([150, 150]), 1).reading.change).toBe(50);
});
test('unknown audio is not silent', () => expect(issues([], 1080, 1080, 'Square', null)).toHaveLength(0));
test('loud and silent clips', () => {
  expect(issues([], 1920, 1080, 'Landscape', 1)[0].label).toBe('High audio peak');
  expect(issues([], 1920, 1080, 'Landscape', 0)[0].label).toBe('Near silence');
});
test('flags low resolution and wrong crop', () =>
  expect(issues([], 320, 180, 'Vertical', null)).toHaveLength(2));
test('web serves offline app without upload endpoint', async () => {
  expect(handle(new Request('https://localhost/health')).status).toBe(200);
  expect(await handle(new Request('https://localhost/')).text()).toContain('Choose files');
  expect(handle(new Request('https://localhost/', { method: 'POST' })).status).toBe(405);
  expect(handle(new Request('https://localhost/unknown')).status).toBe(404);
});
