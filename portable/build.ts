import { compile } from 'svelte/compiler';
import { mkdir } from 'node:fs/promises';
const result = await Bun.build({
  entrypoints: ['./main.ts'],
  target: 'browser',
  format: 'iife',
  minify: true,
  conditions: ['browser', 'svelte'],
  define: { 'process.env.NODE_ENV': '"production"' },
  plugins: [
    {
      name: 'svelte',
      setup(build) {
        build.onLoad({ filter: /\.svelte$/ }, async ({ path }) => {
          const compiled = compile(await Bun.file(path).text(), {
            generate: 'client',
            css: 'injected',
            filename: 'Check.svelte',
          });
          return { contents: compiled.js.code, loader: 'js' };
        });
      },
    },
  ],
});
if (!result.success) throw new AggregateError(result.logs);
const script = (await result.outputs[0].text()).replaceAll(/<\/script/gi, '<\\/script');
await mkdir('dist', { recursive: true });
const notice = (await Bun.file('THIRD-PARTY.txt').text()).replaceAll('--', '- -');
const style = await Bun.file('style.css').text();
const description =
  'Review video, photos and carousels on your device. Check framing, brightness and audio, compare versions and download a local media kit.';
const schema = JSON.stringify({
  '@context': 'https://schema.org',
  '@graph': [
    {
      '@type': 'SoftwareApplication',
      name: 'HiAi-Check',
      description,
      applicationCategory: 'MultimediaApplication',
      operatingSystem: 'Web, Android',
      offers: { '@type': 'Offer', price: '0', priceCurrency: 'EUR' },
    },
    { '@type': 'Organization', name: 'HiAi', url: 'https://hiai.gg/' },
    { '@type': 'WebSite', name: 'HiAi', url: 'https://hiai.gg/' },
    {
      '@type': 'FAQPage',
      mainEntity: [
        {
          '@type': 'Question',
          name: 'Where are my files processed?',
          acceptedAnswer: { '@type': 'Answer', text: 'Checks run locally on your device.' },
        },
      ],
    },
  ],
});
function page(web: boolean) {
  return `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; media-src blob:; img-src 'self' data: blob:; connect-src 'none'; worker-src 'self'; manifest-src 'self'; base-uri 'none'; form-action 'none'">
<title>HiAi-Check | Local video and photo checker</title><meta name="description" content="${description}"><meta name="theme-color" content="#101418">
${web ? '<link rel="canonical" href="https://hiai.gg/check"><link rel="manifest" href="/check/manifest.webmanifest"><link rel="apple-touch-icon" href="/check/192.png"><link rel="icon" href="/check/192.png"><script type="application/ld+json">' + schema + '</script>' : ''}
<style>${style}</style></head><body><main><h1>HiAi-Check</h1><p>${description}</p><p>Choose files with JavaScript enabled or use the offline command-line checker.</p><h2>Where are my files processed?</h2><p>Checks run locally on your device.</p><table><tr><th>Browser</th><td>Up to 96 samples</td></tr><tr><th>FFmpeg CLI</th><td>Full decode</td></tr></table>${web ? '<p><a href="/check/apk">Android app</a> · <a href="/check/downloads/HiAi-Check-0.2.2-source.zip" download>Offline app and MIT source</a> · <a href="/check/downloads/HiAi-Check-v1.0.0.apk" download>Android APK</a> · <a href="/check/downloads/HiAi-Check-v1.0.0-android-source.zip" download>Android source</a> · <a href="/check/downloads/SHA256SUMS" download>Checksums</a></p>' : ''}</main><script>${script}</script></body></html><!--${notice}-->`;
}
await Bun.write('dist/index.html', page(false));
await Bun.write('dist/web.html', page(true));
for (const file of ['192.png', '512.png', 'manifest.webmanifest'])
  await Bun.write('dist/' + file, Bun.file('pwa/' + file));
const revision = new Bun.CryptoHasher('sha256')
  .update(page(true))
  .update(await Bun.file('pwa/manifest.webmanifest').text())
  .digest('hex');
await Bun.write('dist/sw.js', (await Bun.file('pwa/sw.js').text()).replace('REVISION', revision));
if (process.argv.includes('--landing')) {
  const base = '../../apps/web/';
  await Bun.write(base + 'src/lib/check-page.html', page(true));
  for (const name of ['192.png', '512.png', 'manifest.webmanifest', 'sw.js'])
    await Bun.write(base + 'static/check/' + name, Bun.file('dist/' + name));
}
