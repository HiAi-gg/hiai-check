<script lang="ts">
  import { onMount, tick } from 'svelte';
  import { swipe } from './vendor/swipe';
  import {
    profiles,
    series,
    version,
    derive,
    library,
    save,
    uid,
    findings,
    ratio,
    blank,
    report,
    normalizeProject,
    allProjects,
    sortSeries,
    groupByProject,
    type LibrarySort,
    type Series,
    type Version,
    type Asset,
  } from './model';
  import { analyze, frameCopy, imageCover } from './media';
  import { pack, unpack, textCopy } from './pack';
  let items = $state<Series[]>([]),
    id = $state(''),
    index = $state(0),
    mode = 'add',
    picker: HTMLInputElement;
  let current = $derived(items.find((s) => s.id === id)),
    v = $derived(current?.versions[current.active]),
    a = $derived(v?.slides[index]);
  type QueueItem = {
    id: string;
    title: string;
    kind: 'video' | 'photo' | 'carousel' | 'zip';
    project: string;
    status: 'queued' | 'checking' | 'done' | 'error' | 'cancelled';
    progress: number;
    stage: string;
    files: File[];
    action: string;
    targetSeriesId?: string;
    targetSlideIndex: number;
    resultId?: string;
    error?: string;
    ctl?: AbortController;
  };
  let player = $state<HTMLVideoElement>(),
    photo = $state<HTMLImageElement>(),
    coverPicker: HTMLInputElement,
    queue = $state<QueueItem[]>([]),
    queueOpen = $state(true),
    queueRunning = false,
    projects = $state<string[]>([]),
    projectFilter = $state<string | null>(null),
    sortBy = $state<LibrarySort>('project'),
    newProject = $state(''),
    error = $state(''),
    storage = $state('Opening library…');
  const PROJECTS_KEY = 'hiai-check-projects';
  let activeQueue = $derived(queue.find((q) => q.status === 'checking'));
  let pendingQueueCount = $derived(queue.filter((q) => q.status === 'queued').length);
  let finishedQueueCount = $derived(
    queue.filter((q) => q.status === 'done' || q.status === 'error' || q.status === 'cancelled').length,
  );
  let projectList = $derived(allProjects(items, projects));
  let fullPicker: HTMLInputElement;
  async function readFull(file?: File) {
    if (!file || !a || !a.video) return;
    try {
      if (file.size > 2 ** 20) throw Error('Choose a small full decode JSON report.');
      const asset = a;
      const data = JSON.parse(await file.text());
      if (
        asset !== a ||
        data.schema !== 'check.full/1' ||
        data.sha256 !== asset.hash ||
        !Array.isArray(data.events) ||
        !Array.isArray(data.streams) ||
        !Array.isArray(data.silences)
      )
        throw Error('Full report does not match this video.');
      const video = data.streams.find((s: any) => s.codec_type === 'video');
      if (!video) throw Error('Missing video track.');
      asset.full = {
        summary: [
          video.codec_name,
          video.avg_frame_rate + ' fps',
          data.format?.bit_rate + ' bps',
          data.streams.filter((s: any) => s.codec_type === 'audio').length + ' audio tracks',
          (data.integratedLUFS ?? '—') + ' LUFS',
          (data.truePeakDBTP ?? '—') + ' dBTP',
        ].join(' · '),
        events: [...data.events, ...data.silences.map((s: any) => ({ seconds: s.start, kind: 'Silence' }))]
          .slice(0, 750)
          .filter((x) => Number.isFinite(x.seconds) && x.seconds >= 0 && x.seconds <= asset.duration)
          .map((x) => ({ time: x.seconds, label: String(x.kind) })),
      };
      persist();
    } catch (e) {
      warn(e);
    }
  }
  let tab = $state('Check'),
    safe = $state(false),
    crop = $state(false),
    zoom = $state(1),
    query = $state(''),
    filter = $state(''),
    compare = $state(false),
    note = $state(''),
    lang = $state(''),
    shared = $state(false),
    timed = $state(true),
    end = $state<number>(),
    include = $state(true),
    help: HTMLDialogElement,
    downloads: HTMLDialogElement,
    loop = $state(false),
    continuous = $state(false),
    grid = $state(false);
  let db: IDBDatabase | undefined,
    chain = Promise.resolve(),
    ready = $state(false),
    offline = $state(''),
    drag = $state(false);
  let visible = $derived(
    sortSeries(
      items.filter((s) => {
        const w = s.versions[s.active];
        const proj = normalizeProject(s.project);
        const matchProj =
          projectFilter === null || (projectFilter === '' ? !proj : proj.toLowerCase() === projectFilter.toLowerCase());
        const matchFilter =
          !filter ||
          filter === w.status ||
          (filter === 'Videos' && Boolean(w.slides[0]?.video)) ||
          (filter === 'Carousels' && !w.slides[0]?.video) ||
          (filter === 'Findings' && w.slides.some((b) => findings(w, b).length));
        const matchQuery = [s.name, proj, ...Object.values(w.copy).flatMap((c) => [c.title, c.description, c.tags])]
          .join(' ')
          .toLowerCase()
          .includes(query.toLowerCase());
        return matchProj && matchFilter && matchQuery;
      }),
      sortBy,
    ),
  );
  let groupedVisible = $derived(
    sortBy === 'project' && projectFilter === null ? groupByProject(visible) : [],
  );
  let prev = $derived(
    compare && current && current.active > 0 ? current.versions[current.active - 1] : undefined,
  );
  const stamp = (n: number) => Math.floor(n / 60) + ':' + (n % 60).toFixed(2).padStart(5, '0');
  function source(el: HTMLImageElement | HTMLVideoElement, b: Blob) {
    let url = URL.createObjectURL(b);
    el.src = url;
    return {
      update(next: Blob) {
        if (next !== b) {
          URL.revokeObjectURL(url);
          b = next;
          url = URL.createObjectURL(b);
          el.src = url;
        }
      },
      destroy() {
        URL.revokeObjectURL(url);
      },
    };
  }
  function warn(e: unknown) {
    error = e instanceof Error ? e.message : String(e);
  }
  function persist(s = current) {
    if (!db || !s) return;
    storage = 'Saving…';
    const snapshot = $state.snapshot(s) as Series;
    s.revision++;
    chain = chain
      .then(() => save(db!, snapshot))
      .then(() => {
        storage = 'Saved on this device';
      })
      .catch((e) => {
        storage = 'Unsaved changes';
        warn(e?.name === 'QuotaExceededError' ? 'Storage full. Download your files before closing.' : e);
      });
  }
  function dirty() {
    if (v) {
      v.status = 'New';
      persist();
    }
  }
  function saveProjects(next: string[]) {
    projects = allProjects(items, next);
    try {
      localStorage.setItem(PROJECTS_KEY, JSON.stringify(projects));
    } catch {}
  }
  function createProject() {
    const clean = normalizeProject(newProject);
    if (!clean) return;
    saveProjects([...projects, clean]);
    newProject = '';
  }
  function renameProject(oldName: string) {
    const next = prompt('Rename project', oldName);
    const clean = normalizeProject(next ?? '');
    if (!clean || clean === oldName) return;
    for (const s of items) {
      if (normalizeProject(s.project).toLowerCase() === oldName.toLowerCase()) {
        s.project = clean;
        persist(s);
      }
    }
    saveProjects(projects.map((p) => (p.toLowerCase() === oldName.toLowerCase() ? clean : p)));
    if (projectFilter?.toLowerCase() === oldName.toLowerCase()) projectFilter = clean;
  }
  function removeProject(name: string) {
    if (!confirm('Remove project "' + name + '"? Items move to Unsorted.')) return;
    for (const s of items) {
      if (normalizeProject(s.project).toLowerCase() === name.toLowerCase()) {
        s.project = '';
        persist(s);
      }
    }
    saveProjects(projects.filter((p) => p.toLowerCase() !== name.toLowerCase()));
    if (projectFilter?.toLowerCase() === name.toLowerCase()) projectFilter = null;
  }
  function assignProject(s: Series, raw: string) {
    const clean = normalizeProject(raw);
    s.project = clean;
    s.updatedAt = Date.now();
    if (clean) saveProjects([...projects, clean]);
    persist(s);
  }
  function select(s: Series, n = s.active, i = 0) {
    shared = false;
    crop = false;
    id = s.id;
    index = i;
    note = '';
    lang = '';
    end = undefined;
    zoom = 1;
    compare = false;
    tab = 'Check';
    error = '';
    if (s.active !== n) {
      s.active = n;
      persist(s);
    }
  }
  function step(delta: number) {
    if (!current || !v) return;
    shared = false;
    if (v.slides[index + delta]) index += delta;
    else {
      const s = items[items.indexOf(current) + delta];
      if (s) select(s);
    }
    note = '';
    end = undefined;
    zoom = 1;
  }
  function choose(action: string) {
    mode = action;
    picker.value = '';
    picker.multiple = action !== 'replace';
    picker.click();
  }
  function addVersion(next: Version, i = 0) {
    if (!current) return;
    current.versions.push(next);
    current.active = current.versions.length - 1;
    index = i;
    compare = false;
    note = '';
    zoom = 1;
    persist();
  }
  function move(to: number) {
    if (!v || !a || !v.slides[to] || index === to) return;
    const list = [...v.slides];
    list.splice(to, 0, ...list.splice(index, 1));
    addVersion(derive(v, list), to);
  }
  function isVideoFile(f: File) {
    return f.type.startsWith('video/') || /\.(mp4|mov|webm|mkv|avi|m4v)$/i.test(f.name);
  }
  function cancelQueueItem(qid: string) {
    const q = queue.find((x) => x.id === qid);
    if (!q) return;
    if (q.status === 'queued') {
      q.status = 'cancelled';
      q.stage = 'Cancelled';
    } else if (q.status === 'checking') {
      q.ctl?.abort();
    }
  }
  function clearFinishedQueue() {
    queue = queue.filter((q) => q.status === 'queued' || q.status === 'checking');
  }
  async function load(files: File[], action = 'add') {
    if (!files.length || !ready) return;
    if (files.length > 100) {
      warn('Choose up to 100 files at a time.');
      return;
    }
    const targetProject = projectFilter && projectFilter !== '' ? projectFilter : '';
    const entries: QueueItem[] = [];
    if (action === 'add' || !v) {
      const photos: File[] = [];
      for (const f of files) {
        if (f.name.toLowerCase().endsWith('.zip')) {
          entries.push({
            id: uid(),
            title: f.name,
            kind: 'zip',
            project: targetProject,
            status: 'queued',
            progress: 0,
            stage: 'Queued',
            files: [f],
            action: 'add',
            targetSlideIndex: 0,
          });
        } else if (isVideoFile(f)) {
          entries.push({
            id: uid(),
            title: f.name,
            kind: 'video',
            project: targetProject,
            status: 'queued',
            progress: 0,
            stage: 'Queued',
            files: [f],
            action: 'add',
            targetSlideIndex: 0,
          });
        } else {
          photos.push(f);
        }
      }
      if (photos.length) {
        entries.push({
          id: uid(),
          title: photos.length > 1 ? photos[0].name + ' (+' + (photos.length - 1) + ')' : photos[0].name,
          kind: photos.length > 1 ? 'carousel' : 'photo',
          project: targetProject,
          status: 'queued',
          progress: 0,
          stage: 'Queued',
          files: photos,
          action: 'add',
          targetSlideIndex: 0,
        });
      }
    } else {
      entries.push({
        id: uid(),
        title: files.length > 1 ? files[0].name + ' (+' + (files.length - 1) + ')' : files[0].name,
        kind: files[0].name.toLowerCase().endsWith('.zip')
          ? 'zip'
          : isVideoFile(files[0])
            ? 'video'
            : files.length > 1
              ? 'carousel'
              : 'photo',
        project: current?.project ?? '',
        status: 'queued',
        progress: 0,
        stage: 'Queued',
        files,
        action,
        targetSeriesId: current?.id,
        targetSlideIndex: index,
      });
    }
    queue = [...queue, ...entries];
    queueOpen = true;
    void drainQueue();
  }
  async function drainQueue() {
    if (queueRunning) return;
    queueRunning = true;
    try {
      while (true) {
        const item = queue.find((q) => q.status === 'queued');
        if (!item) break;
        const ctl = new AbortController();
        item.ctl = ctl;
        item.status = 'checking';
        item.progress = 2;
        item.stage = 'Reading…';
        try {
          const next: Version[] = [],
            photos: Asset[] = [];
          const total = item.files.length || 1;
          for (let i = 0; i < item.files.length; i++) {
            const f = item.files[i];
            const base = Math.round((i * 100) / total);
            const span = Math.max(1, Math.round(100 / total));
            const read = async (file: File) => {
              item.stage = 'Checking ' + file.name;
              return analyze(file, ctl.signal, (p) => {
                item.progress = Math.min(99, base + Math.round((p * span) / 100));
                item.stage = 'Checking ' + file.name + ' · ' + p + '%';
              });
            };
            ctl.signal.throwIfAborted();
            if (f.name.toLowerCase().endsWith('.zip')) next.push(await unpack(f, read));
            else {
              const b = await read(f);
              if (b.video) next.push(version([b]));
              else photos.push(b);
            }
          }
          ctl.signal.throwIfAborted();
          if (photos.length) next.push(version(photos));
          const targetSeries = item.targetSeriesId ? items.find((s) => s.id === item.targetSeriesId) : undefined;
          const targetV = targetSeries?.versions[targetSeries.active];
          if (item.action === 'add' || !targetSeries || !targetV) {
            for (const w of next) {
              const s = series(w.slides[0].file.name, w, item.project);
              items.unshift(s);
              item.resultId = s.id;
              persist(s);
              if (!id && queue.filter((q) => q.status === 'checking' || q.status === 'queued').length <= 1) {
                id = s.id;
                index = 0;
                tab = 'Check';
              }
            }
          } else if (next.length !== 1) throw Error('Choose one video or one photo set.');
          else if (item.action === 'version') {
            targetSeries.versions.push(next[0]);
            targetSeries.active = targetSeries.versions.length - 1;
            targetSeries.updatedAt = Date.now();
            item.resultId = targetSeries.id;
            if (id === targetSeries.id) {
              index = 0;
              compare = false;
              note = '';
              zoom = 1;
            }
            persist(targetSeries);
          } else {
            if (next[0].slides.some((b) => b.video) || targetV.slides[item.targetSlideIndex]?.video)
              throw Error('Choose photos for a slide edit.');
            const list = [...targetV.slides];
            const at = item.action === 'replace' ? item.targetSlideIndex : list.length;
            list.splice(at, item.action === 'replace' ? 1 : 0, ...next[0].slides);
            if (list.length > 100) throw Error('A carousel can contain at most 100 files.');
            const derived = derive(targetV, list);
            targetSeries.versions.push(derived);
            targetSeries.active = targetSeries.versions.length - 1;
            targetSeries.updatedAt = Date.now();
            item.resultId = targetSeries.id;
            if (id === targetSeries.id) {
              index = at;
              compare = false;
              note = '';
              zoom = 1;
            }
            persist(targetSeries);
          }
          item.status = 'done';
          item.progress = 100;
          item.stage = 'Ready';
        } catch (e) {
          if (ctl.signal.aborted) {
            item.status = 'cancelled';
            item.stage = 'Cancelled';
          } else {
            item.status = 'error';
            item.stage = 'Failed';
            item.error = e instanceof Error ? e.message : String(e);
            warn(e);
          }
        } finally {
          item.ctl = undefined;
          item.files = [];
        }
      }
    } finally {
      queueRunning = false;
    }
  }
  async function erase(s: Series) {
    if (!confirm('Remove all local versions of ' + s.name + '? Your original files stay on disk.')) return;
    try {
      await chain;
      if (db) await save(db, $state.snapshot(s) as Series, true);
      items = items.filter((x) => x.id !== s.id);
      id = '';
      index = 0;
    } catch (e) {
      warn(e);
    }
  }
  function jump(t: number) {
    if (player) {
      player.pause();
      player.currentTime = t;
    }
  }
  function addNote() {
    if (!v || !a || !note.trim()) return;
    const at = timed && a.video ? player?.currentTime : undefined;
    v.notes.push({
      id: uid(),
      slide: a.id,
      text: note.trim(),
      at,
      end: at !== undefined && end && end > at ? end : undefined,
      shared,
      author: 'You',
      done: false,
    });
    note = '';
    end = undefined;
    shared = false;
    persist();
  }
  function locale() {
    if (!v) return;
    try {
      const code = Intl.getCanonicalLocales(lang)[0];
      if (!code) return;
      v.language = code;
      v.copy[code] ??= blank();
      lang = '';
      dirty();
    } catch {
      warn('Choose a language such as en or pt-BR.');
    }
  }
  async function capture(copy = false) {
    if (!v || !a || !(photo || player)) return;
    const original = v;
    try {
      const b = await frameCopy((player || photo)!, crop ? ratio(v) : 0, zoom);
      if (v !== original) return;
      if (copy) {
        await load([new File([b], 'crop.jpg', { type: b.type })], 'replace');
        crop = false;
      } else {
        v.cover = b;
        dirty();
      }
    } catch (e) {
      warn(e);
    }
  }
  async function download(blob: Blob, name: string) {
    const bridge = (window as any).CheckAndroid;
    if (bridge) {
      if (blob.size > 512 * 1024 * 1024) throw Error('Android export limit is 512 MiB.');
      bridge.begin(name);
      for (let p = 0; p < blob.size; p += 49152)
        bridge.write(
          btoa(String.fromCharCode(...new Uint8Array(await blob.slice(p, p + 49152).arrayBuffer()))),
        );
      bridge.finish();
      return;
    }
    const link = document.createElement('a');
    link.download = name;
    link.href = URL.createObjectURL(blob);
    document.body.append(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(link.href), 60000);
  }
  async function pickCoverFile(file?: File) {
    if (!file || !v) return;
    const original = v;
    try {
      const b = await imageCover(file);
      if (v !== original) return;
      v.cover = b;
      dirty();
    } catch (e) {
      warn(e);
    }
  }
  async function archive() {
    if (!v) return;
    const ctl = new AbortController();
    downloads.close();
    try {
      await download(await pack($state.snapshot(v) as Version, include, ctl.signal), 'check.zip');
    } catch (e) {
      warn(e);
    }
  }
  async function demo() {
    const files: File[] = [];
    for (let i = 0; i < 2; i++) {
      const canvas = document.createElement('canvas');
      canvas.width = 1080;
      canvas.height = i ? 1080 : 1350;
      const c = canvas.getContext('2d')!;
      c.fillStyle = i ? '#33445d' : '#264e49';
      c.fillRect(0, 0, 1080, 1350);
      c.fillStyle = '#c6fc72';
      c.beginPath();
      c.arc(540, 480, 260, 0, Math.PI * 2);
      c.fill();
      c.fillStyle = '#101418';
      c.font = 'bold 200px system-ui';
      c.fillText('0' + (i + 1), 400, 550);
      files.push(
        new File(
          [await new Promise<Blob>((ok) => canvas.toBlob((b) => ok(b!), 'image/png'))],
          'Sample ' + (i + 1) + '.png',
          { type: 'image/png' },
        ),
      );
    }
    await load(files);
  }
  onMount(() => {
    void (async () => {
      try {
        const data = await library();
        db = data.db;
        items = data.items;
        storage = 'On this device';
      } catch {
        storage = 'Session only';
        warn('Device storage unavailable. Export before closing.');
      }
      try {
        const stored = JSON.parse(localStorage.getItem(PROJECTS_KEY) || '[]');
        if (Array.isArray(stored)) projects = allProjects(items, stored.map(String));
      } catch {}
      ready = true;
      let chunks: BlobPart[] = [],
        incoming: File[] = [];
      (window as any).shareChunk = (data: string) =>
        chunks.push(Uint8Array.from(atob(data), (c) => c.charCodeAt(0)));
      (window as any).shareFile = (type: string) => {
        incoming.push(
          new File(chunks, 'Shared-' + (incoming.length + 1) + '.' + type.split('/')[1], { type }),
        );
        chunks = [];
      };
      (window as any).shareDone = () => {
        void load(incoming);
        incoming = [];
      };
      (window as any).CheckAndroid?.ready();
      if (
        location.pathname.startsWith('/check') &&
        'serviceWorker' in navigator &&
        !(window as any).CheckAndroid
      ) {
        try {
          const reg = await navigator.serviceWorker.register('/check/sw.js', { scope: '/check/' });
          const done = () => (offline = 'Offline launch available from the installed app.');
          if (reg.active) done();
          reg.installing?.addEventListener('statechange', () => {
            if (reg.waiting) offline = 'Update ready. Close all Check windows to apply.';
            else if (reg.active) done();
          });
        } catch {
          offline = 'Offline installation unavailable.';
        }
      }
    })();
    return () => {
      for (const q of queue) q.ctl?.abort();
      void chain.then(() => db?.close());
    };
  });
</script>

<svelte:window
  ondragover={(e) => {
    e.preventDefault();
    drag = true;
  }}
  ondragleave={() => (drag = false)}
  ondrop={(e) => {
    e.preventDefault();
    drag = false;
    void load(Array.from(e.dataTransfer?.files ?? []));
  }}
  onkeydown={(e) => {
    if ((e.target as HTMLElement)?.closest('input,textarea,select,dialog,video')) return;
    if (e.key === 'ArrowRight') step(1);
    if (e.key === 'ArrowLeft') step(-1);
  }}
/>
<input
  hidden
  multiple
  type="file"
  accept="image/*,video/*,.zip"
  bind:this={picker}
  onchange={() => load(Array.from(picker.files ?? []), mode)}
/>
<input
  hidden
  type="file"
  bind:this={fullPicker}
  accept=".json"
  onchange={() => {
    void readFull(fullPicker.files?.[0]);
    fullPicker.value = '';
  }}
/>
<input
  hidden
  type="file"
  bind:this={coverPicker}
  accept="image/*"
  onchange={() => {
    void pickCoverFile(coverPicker.files?.[0]);
    coverPicker.value = '';
  }}
/>
<header>
  <strong>
    <svg width="32" height="32" viewBox="0 0 32 32">
      <path d="M3 9V3H9M23 3H29V9M29 23V29H23M9 29H3V23M10 16L14 20L22 11" />
    </svg>HiAi-Check
  </strong>
  <button class="plain" aria-label="Local storage help" onclick={() => help.showModal()}>
    <svg width="17" height="20" viewBox="0 0 18 21">
      <rect x="2" y="9" width="14" height="10" rx="2" /><path d="M5 9V6a4 4 0 0 1 8 0V9" />
    </svg><span>{storage}</span>
  </button>
  <button class="plain" onclick={() => help.showModal()}>ⓘ Help</button>
</header>
{#if error}<p role="alert">{error} <button onclick={() => (error = '')}>Dismiss</button></p>{/if}
{#if queue.length}
  <section class="queue" aria-label="Check queue">
    <div class="bar">
      <button class="plain" onclick={() => (queueOpen = !queueOpen)}>
        {#if activeQueue}
          <b>Checking {activeQueue.title} · {activeQueue.progress}%</b>
          <small>{activeQueue.stage}{pendingQueueCount ? ' · +' + pendingQueueCount + ' queued' : ''}</small>
        {:else if pendingQueueCount}
          <b>{pendingQueueCount} queued</b>
        {:else}
          <b>Queue complete</b>
        {/if}
        <span>{queueOpen ? '▾' : '▸'}</span>
      </button>
      {#if finishedQueueCount}<button onclick={clearFinishedQueue}>Clear done</button>{/if}
    </div>
    {#if activeQueue}<div class="progress-track"><div class="progress-fill" style:width={activeQueue.progress + '%'}></div></div>{/if}
    {#if queueOpen}
      <ul class="queue-list">
        {#each queue as q (q.id)}
          <li>
            <div>
              <b>{q.title}</b>
              <small>
                {q.kind}{#if q.project} · {q.project}{/if} · {q.status === 'checking' ? q.stage : q.status === 'error' ? (q.error || 'Failed') : q.stage}
              </small>
              {#if q.status === 'checking'}<div class="progress-track"><div class="progress-fill" style:width={q.progress + '%'}></div></div>{/if}
            </div>
            {#if q.status === 'queued' || q.status === 'checking'}
              <button onclick={() => cancelQueueItem(q.id)}>Cancel</button>
            {:else if q.status === 'done' && q.resultId}
              <button class="primary" onclick={() => { const target = items.find((s) => s.id === q.resultId); if (target) select(target); }}>Open</button>
            {/if}
          </li>
        {/each}
      </ul>
    {/if}
  </section>
{/if}
{#if !v || !a || !current}
  <section class="drop" class:drag>
    <svg width="142" viewBox="0 0 150 110">
      <rect x="4" y="4" width="94" height="74" rx="10" /><circle cx="69" cy="25" r="8" /><path
        d="M12 61L39 35L65 61"
      /><rect x="64" y="43" width="82" height="63" rx="10" fill="#121a1e" /><path d="M96 62L117 75L96 88Z" />
    </svg>
    <h1>Check your media</h1>
    <p>Drop multiple videos, photos or carousels — checks run in a queue while you keep working.</p>
    <button class="primary large" disabled={!ready} onclick={() => choose('add')}>
      Choose files
    </button>
    <button class="plain muted" disabled={!ready} onclick={demo}>Try a sample carousel</button>
  </section>
{:else}
  {@const copy = v.copy[v.language]}
  {@const results = findings(v, a)}
  {@const r = (crop && ratio(v)) || a.w / a.h || 1}
  <div class="bar">
    <button
      onclick={() => {
        id = '';
        note = '';
      }}
    >
      ← Library
    </button><b>{current.name}</b>
    <select
      aria-label="Version"
      value={current.active}
      onchange={(e) => select(current!, Number(e.currentTarget.value))}
    >
      {#each current.versions as w, i}<option value={i}>v{i + 1} · {w.status}</option>{/each}
    </select>
    <button onclick={() => choose('version')}>+ Version</button>
    <select
      aria-label="Project"
      value={current.project || ''}
      onchange={(e) => {
        if (e.currentTarget.value === '__new__') {
          const name = prompt('New project name');
          if (name) assignProject(current!, name);
          e.currentTarget.value = current!.project || '';
        } else {
          assignProject(current!, e.currentTarget.value);
        }
      }}
    >
      <option value="">No project</option>
      {#each projectList as p}<option value={p}>{p}</option>{/each}
      <option value="__new__">+ New project…</option>
    </select>
    {#if current.active > 0}<button class:active={compare} onclick={() => (compare = !compare)}>
        Compare
      </button>{/if}
  </div>
  <div class="workspace">
    <section>
      <div
        class="stage"
        class:compare={!!prev}
        use:swipe={{ onSwipeLeft: () => step(1), onSwipeRight: () => step(-1) }}
      >
        {#if prev}
          {@const old = prev.slides[index] ?? prev.slides[0]}
          <div>
            {#if old.video}<video use:source={old.file} controls playsinline></video>{:else}<img
                use:source={old.file}
                alt="Previous version"
              />{/if}<small>Previous · {old.file.name}</small>
          </div>
        {/if}
        <div class="picture" style:aspect-ratio={r} style:width={'min(100%,' + r * 57 + 'dvh)'} class:safe>
          {#key a.id}
            {#if a.error}<p>Preview unavailable</p>
            {:else if a.video}
              <video
                controls
                playsinline
                bind:this={player}
                use:source={a.file}
                {loop}
                onloadedmetadata={() => jump(v?.position ?? 0)}
                onpause={() => {
                  if (v && player) {
                    v.position = player.currentTime;
                    persist();
                  }
                }}
                onended={async () => {
                  if (continuous) {
                    step(1);
                    await tick();
                    void player?.play().catch(warn);
                  }
                }}
              ></video>
            {:else}<img
                draggable="false"
                bind:this={photo}
                style:transform={'scale(' + zoom + ')'}
                use:source={a.file}
                alt={copy.alt[a.id] || a.file.name}
              />{/if}
          {/key}
        </div>
      </div>
      {#if a.video}
        <div class="timeline">
          {#each a.rows as row}<button
              aria-label={'Seek ' + stamp(row.time)}
              title={stamp(row.time)}
              style:height={10 + row.light / 7 + 'px'}
              class:flag={row.dark || results.some((x) => x.time === row.time)}
              onclick={() => jump(row.time)}
            ></button>{/each}
        </div>
        <div class="row">
          <label><input type="checkbox" bind:checked={loop} /> Repeat</label><label>
            <input type="checkbox" bind:checked={continuous} /> Play next
          </label>
          {#each a.rows
            .filter((row) => row.light > 55 && row.light < 220 && row.change > 5)
            .filter((_, i, list) => i % Math.ceil(list.length / 3) === 0) as row}<button
              onclick={() => jump(row.time)}
            >
              {stamp(row.time)}
            </button>{/each}
        </div>
      {:else}
        <div class="strip">
          {#each v.slides as b, i}<button
              class:active={index === i}
              onclick={() => {
                index = i;
                note = '';
                shared = false;
                end = undefined;
                zoom = 1;
              }}
            >
              <img use:source={b.file} alt={'Slide ' + (i + 1)} />{i + 1}{findings(v, b).length ? ' ⚠' : ''}
            </button>{/each}
        </div>
        <div class="row">
          <button disabled={!index} onclick={() => move(index - 1)}>← Move</button><button
            disabled={!index}
            onclick={() => move(0)}
          >
            Make first
          </button><button disabled={index === v.slides.length - 1} onclick={() => move(index + 1)}>
            Move →
          </button><button onclick={() => choose('replace')}>Replace</button><button
            onclick={() => choose('append')}
          >
            + Slide
          </button>
        </div>
      {/if}
      <div class="row cover-row">
        {#if v.cover}<img class="thumb" use:source={v.cover} alt="Cover" />{/if}
        <button onclick={() => coverPicker.click()}>Add cover</button>
        <button onclick={() => capture()}>{a.video ? 'Frame as cover' : 'Use slide'}</button>
        {#if v.cover}<button onclick={() => { v!.cover = undefined; dirty(); }}>Remove cover</button>{/if}
        <label><input type="checkbox" bind:checked={safe} /> Safe zone</label>
        <label><input type="checkbox" bind:checked={crop} /> Crop preview</label>
        {#if !a.video && crop}<input
            type="range"
            min="1"
            max="3"
            step=".1"
            aria-label="Zoom"
            bind:value={zoom}
          /><button onclick={() => capture(true)}>Save crop as version</button>{/if}
      </div>
      <div class="bar">
        <button onclick={() => step(-1)}>← Back</button><small>
          {a.video ? stamp(a.duration) : 'Slide ' + (index + 1) + ' / ' + v.slides.length} · {v.language}
        </small><button onclick={() => step(1)}>Next →</button>
      </div>
    </section>
    <aside>
      <nav>
        {#each ['Check', 'Notes', 'Copy'] as t}<button class:active={tab === t} onclick={() => (tab = t)}>
            {t}
          </button>{/each}
      </nav>
      {#if tab === 'Check'}
        <label>
          Profile<select
            aria-label="Profile"
            value={v.profile}
            onchange={(e) => {
              v!.profile = e.currentTarget.value;
              dirty();
            }}
          >
            {#each Object.keys(profiles) as p}<option>{p}</option>{/each}
          </select>
        </label>
        {#if v.profile === 'Custom'}<label>
            Width ÷ height<input
              type="number"
              min=".05"
              max="20"
              step=".01"
              bind:value={v.custom}
              onchange={() => dirty()}
            />
          </label>{/if}
        <small>
          Editorial framing guide · {a.w} × {a.h} · {a.w === a.h
            ? 'Square'
            : a.w > a.h
              ? 'Landscape'
              : 'Portrait'} · {(a.file.size / 1048576).toFixed(2)} MiB · {a.file.type}
        </small>
        {#if a.video}
          <button onclick={() => fullPicker.click()}>Import FFmpeg report</button>
          {#if a.full}<h3>Full decode · imported</h3>
            <small>{a.full.summary}</small>
            {#each a.full.events as marker}<button onclick={() => jump(marker.time)}>
                {stamp(marker.time)} · {marker.label}
              </button>{/each}
          {/if}{/if}
        <h3>Quick findings</h3>
        {#each results as item}
          <div class="finding">
            <b>⚠ {item.label}</b><small>{item.detail}</small>{#if item.time !== undefined}<button
                onclick={() => jump(item.time!)}
              >
                ▶ {stamp(item.time)}
              </button>{/if}
          </div>
        {:else}<p class="ok">✓ No flags in quick checks</p>{/each}
        <small>
          {a.video
            ? a.rows.length +
              ' frame samples · Peak ' +
              (a.peak === null
                ? 'unchecked'
                : a.peak === 0
                  ? 'silent'
                  : (20 * Math.log10(a.peak)).toFixed(1) + ' dBFS') +
              '. Codecs, FPS, loudness and full decode require the local CLI.'
            : 'Image decode and exact duplicates. Check text and subject placement manually. OCR unavailable.'}
        </small>
      {:else if tab === 'Notes'}
        <h3>Review · {a.file.name}</h3>
        {#each v.notes.filter((x) => x.slide === a?.id) as n}
          <article>
            <b>{n.author} · {n.shared ? 'Shared copy' : 'Private'}</b>
            <p>{n.text}</p>
            {#if n.at !== undefined}<button onclick={() => jump(n.at!)}>
                {stamp(n.at)}{n.end ? ' – ' + stamp(n.end) : ''}
              </button>{/if}
            <button
              onclick={() => {
                n.done = !n.done;
                persist();
              }}
            >
              {n.done ? 'Reopen' : 'Resolve'}
            </button>
          </article>
        {/each}
        <textarea placeholder="Add a private note" bind:value={note}></textarea>
        {#if a.video}<label>
            <input type="checkbox" bind:checked={timed} /> At playhead
          </label>{#if timed}<input
              type="number"
              min="0"
              placeholder="Optional end (seconds)"
              bind:value={end}
            />{/if}{/if}
        <label><input type="checkbox" bind:checked={shared} /> Include in review file</label>
        <button onclick={addNote}>Add note</button>
        <button
          onclick={() =>
            download(
              new Blob([
                JSON.stringify(
                  v!.notes
                    .filter((n) => n.shared)
                    .map((n) => ({
                      version: v!.id,
                      slide: v!.slides.findIndex((b) => b.id === n.slide) + 1,
                      text: n.text,
                      at: n.at,
                      end: n.end,
                      done: n.done,
                    })),
                ),
              ]),
              'review.json',
            )}
        >
          Save shared notes
        </button>
      {:else}
        <label>
          Language<select
            value={v.language}
            onchange={(e) => {
              v!.language = e.currentTarget.value;
              dirty();
            }}
          >
            {#each Object.keys(v.copy) as l}<option>{l}</option>{/each}
          </select>
        </label>
        <div class="row">
          <input placeholder="pt-BR" aria-label="New locale" bind:value={lang} /><button onclick={locale}>
            Add
          </button>
        </div>
        <label>Title<input bind:value={copy.title} onchange={() => dirty()} /></label>
        <label>Description<textarea bind:value={copy.description} onchange={() => dirty()}></textarea></label>
        <label>Hashtags<input bind:value={copy.tags} onchange={() => dirty()} /></label>
        <button
          onclick={() => navigator.clipboard.writeText(copy.description + '\n' + copy.tags).catch(warn)}
        >
          Copy caption
        </button>
        <label>First comment<textarea bind:value={copy.comment} onchange={() => dirty()}></textarea></label>
        <button onclick={() => navigator.clipboard.writeText(copy.comment).catch(warn)}>Copy comment</button>
        <label>
          Alt · {index + 1}<textarea bind:value={copy.alt[a.id]} onchange={() => dirty()}></textarea>
        </label>
      {/if}
      <div class="row">
        <select
          aria-label="Rights"
          value={v.rights}
          onchange={(e) => {
            v!.rights = e.currentTarget.value;
            dirty();
          }}
        >
          <option>Unverified</option><option>Rights cleared</option><option>Restricted</option>
        </select>
        <select
          aria-label="Review status"
          value={v.status}
          onchange={(e) => {
            v!.status = e.currentTarget.value;
            persist();
          }}
        >
          <option>New</option><option>Reviewed</option><option>Needs changes</option><option>Accepted</option>
        </select>
      </div>
      <button class="primary" onclick={() => downloads.showModal()}>↑ Export</button>
    </aside>
  </div>
{/if}
<section class="library">
  <div class="bar">
    <b class="folder">
      <svg width="22" height="18" viewBox="0 0 24 20"><path d="M2 3H9L12 6H22V18H2Z" /></svg> Local library ({items.length})
    </b>{#if !items.length}<span>No media yet.</span>{:else}<button onclick={() => choose('add')}>
        + Files
      </button>{/if}
  </div>
  <div class="row projects-bar">
    <button class:active={projectFilter === null} onclick={() => (projectFilter = null)}>All ({items.length})</button>
    <button class:active={projectFilter === ''} onclick={() => (projectFilter = '')}>Unsorted ({items.filter((s) => !normalizeProject(s.project)).length})</button>
    {#each projectList as p}
      <button
        class:active={projectFilter?.toLowerCase() === p.toLowerCase()}
        onclick={() => (projectFilter = p)}
      >
        {p} ({items.filter((s) => normalizeProject(s.project).toLowerCase() === p.toLowerCase()).length})
      </button>
    {/each}
    <input placeholder="New project" aria-label="New project" bind:value={newProject} onkeydown={(e) => { if (e.key === 'Enter') createProject(); }} />
    <button onclick={createProject}>+ Project</button>
    {#if projectFilter && projectFilter !== ''}
      <button onclick={() => renameProject(projectFilter!)}>Rename</button>
      <button onclick={() => removeProject(projectFilter!)}>Remove project</button>
    {/if}
  </div>
  {#if items.length}
    <div class="row">
      <input type="search" placeholder="Find media, project, captions or tags" bind:value={query} /><select
        aria-label="Filter"
        bind:value={filter}
      >
        <option value="">All</option><option>Videos</option><option>Carousels</option><option>Findings</option><option>New</option><option>
          Reviewed
        </option><option>Needs changes</option><option>Accepted</option>
      </select><select aria-label="Sort" bind:value={sortBy}>
        <option value="project">By project</option>
        <option value="newest">Newest</option>
        <option value="name">Name</option>
        <option value="status">Status</option>
        <option value="type">Type</option>
      </select><button onclick={() => (grid = !grid)}>{grid ? 'List' : 'Grid'}</button>
    </div>
    {#if groupedVisible.length}
      {#each groupedVisible as group (group.name)}
        <h3 class="project-heading">{group.name || 'Unsorted'} <small>{group.items.length} item(s)</small></h3>
        <div class:grid>
          {#each group.items as s (s.id)}
            {@const w = s.versions[s.active]}
            <div class="bar library-item">
              <button class="plain" onclick={() => select(s)}>
                {#if grid && (w.cover || !w.slides[0].video)}<img
                    use:source={w.cover || w.slides[0].file}
                    alt=""
                  />{/if}{s.name} · v{s.active + 1} · {w.status}
              </button>
              <div class="row">
                <select
                  aria-label={'Project for ' + s.name}
                  value={s.project || ''}
                  onchange={(e) => {
                    if (e.currentTarget.value === '__new__') {
                      const name = prompt('New project name');
                      if (name) assignProject(s, name);
                      e.currentTarget.value = s.project || '';
                    } else assignProject(s, e.currentTarget.value);
                  }}
                >
                  <option value="">Unsorted</option>
                  {#each projectList as p}<option value={p}>{p}</option>{/each}
                  <option value="__new__">+ New…</option>
                </select>
                <button onclick={() => erase(s)}>Remove</button>
              </div>
            </div>
          {/each}
        </div>
      {/each}
    {:else}
      <div class:grid>
        {#each visible as s (s.id)}
          {@const w = s.versions[s.active]}
          <div class="bar library-item">
            <button class="plain" onclick={() => select(s)}>
              {#if grid && (w.cover || !w.slides[0].video)}<img
                  use:source={w.cover || w.slides[0].file}
                  alt=""
                />{/if}{s.name} · v{s.active + 1} · {w.status}{#if s.project} · [{s.project}]{/if}
            </button>
            <div class="row">
              <select
                aria-label={'Project for ' + s.name}
                value={s.project || ''}
                onchange={(e) => {
                  if (e.currentTarget.value === '__new__') {
                    const name = prompt('New project name');
                    if (name) assignProject(s, name);
                    e.currentTarget.value = s.project || '';
                  } else assignProject(s, e.currentTarget.value);
                }}
              >
                <option value="">Unsorted</option>
                {#each projectList as p}<option value={p}>{p}</option>{/each}
                <option value="__new__">+ New…</option>
              </select>
              <button onclick={() => erase(s)}>Remove</button>
            </div>
          </div>
        {/each}
      </div>
    {/if}{/if}
</section>
<dialog bind:this={help}>
  <h2>On this device</h2>
  <p>
    Files and notes stay in this browser. Storage can be cleared or evicted. Export your work before leaving.
    Restore a complete ZIP with Choose files.
  </p>
  <p>{offline}</p>
  <p>
    Video checks sample up to 96 frames. Audio needs a supported decoder and a file within 24 MiB and 90
    seconds. Run bun deep.ts clip.mp4 for full decoding. Profile guides are approximate.
  </p>
  {#if location.hostname === 'hiai.gg'}
    <p>
      <a href="/check/apk">Android app</a> ·
      <a href="/check/downloads/HiAi-Check-v1.1.0.apk" download>Android APK</a> ·
      <a href="/check/downloads/HiAi-Check-v1.1.0-android-source.zip" download>Android source</a> ·
      <a href="/check/downloads/HiAi-Check-0.3.0-source.zip" download>Offline app &amp; source</a> ·
      <a href="/check/downloads/SHA256SUMS" download>Checksums</a>
    </p>
    <a href="/video-check/downloads/HiAi-Video-Check-0.1.0.zip" download>
      Legacy offline ZIP
    </a>
    · <a href="/video-check/downloads/HiAi-Video-Check-0.1.0.zip.sha256">SHA-256</a>{/if}<button
    onclick={() => help.close()}
  >
    Close
  </button>
</dialog>
<dialog bind:this={downloads}>
  {#if v && a}
    <h2>Export · {v.language}</h2>
    <p>Private notes stay here. Originals may contain location or camera metadata.</p>
    <div class="row">
      <button onclick={() => download(a!.file, a!.file.name)}>Original</button>
      {#if v.cover}<button onclick={() => download(v!.cover!, 'cover.jpg')}>Cover</button>{/if}
      <button onclick={() => download(new Blob([textCopy(v!)]), 'copy.txt')}>Text</button>
      <button onclick={() => download(new Blob([JSON.stringify(report(v!), null, 2)]), 'report.json')}>
        JSON
      </button>
      {#if a.video}<button
          onclick={() =>
            download(
              new Blob([
                JSON.stringify({
                  name: a!.file.name,
                  profile: v!.profile,
                  method: 'sampled',
                  w: a!.w,
                  h: a!.h,
                  duration: a!.duration,
                  rows: a!.rows,
                  peak: a!.peak,
                  findings: findings(v!, a!),
                }),
              ]),
              'video-check.json',
            )}
        >
          Legacy JSON
        </button>{/if}
    </div>
    <label><input type="checkbox" bind:checked={include} /> Include originals in ZIP</label>
    <p>No connected destination. Use the local package for review.</p>
    <div class="bar">
      <button onclick={() => downloads.close()}>Close</button><button class="primary" onclick={archive}>
        Download ZIP
      </button>
    </div>
  {/if}
</dialog>
