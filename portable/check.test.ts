import { test, expect } from 'bun:test';
import { frame, issues } from './src/inspect';
import { handle } from './serve';
import { allProjects, groupByProject, normalizeProject, series, sortSeries, version } from './src/model';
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
test('organizes projects, sorts videos and carousels, and tolerates missing project', () => {
  const mk = (name: string, video: boolean, project: string | undefined, updatedAt: number, status = 'New') => {
    const v = version([
      { id: name, file: new File(['x'], name), hash: name, w: 1080, h: 1920, video, duration: video ? 10 : 0, peak: null, rows: [] },
    ]);
    v.status = status;
    const s = series(name, v, project);
    s.project = project;
    s.updatedAt = updatedAt;
    return s;
  };
  const a = mk('Zebra.png', false, 'Beta', 100, 'Accepted');
  const b = mk('Alpha.mp4', true, undefined, 300, 'New');
  const c = mk('Mid.mp4', true, '  Alpha  ', 200, 'Reviewed');
  expect(normalizeProject('  Spring   Campaign  ')).toBe('Spring Campaign');
  expect(allProjects([a, b, c], ['Empty'])).toEqual(['Alpha', 'Beta', 'Empty']);
  expect(sortSeries([a, b, c], 'project').map((s) => s.name)).toEqual(['Mid.mp4', 'Zebra.png', 'Alpha.mp4']);
  expect(sortSeries([a, b, c], 'newest').map((s) => s.name)).toEqual(['Alpha.mp4', 'Mid.mp4', 'Zebra.png']);
  expect(sortSeries([a, b, c], 'type').map((s) => s.name)).toEqual(['Alpha.mp4', 'Mid.mp4', 'Zebra.png']);
  expect(groupByProject([a, b, c]).map((g) => g.name)).toEqual(['Alpha', 'Beta', '']);
});
