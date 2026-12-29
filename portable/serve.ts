export function handle(req: Request) {
  const path = new URL(req.url).pathname;
  if (!['GET', 'HEAD'].includes(req.method)) return new Response(null, { status: 405 });
  if (path === '/health') return Response.json({ status: 'ok' });
  const routes: Record<string, string> = {
    '/': 'index.html',
    '/index.html': 'index.html',
    '/check': 'web.html',
    '/check/app': 'web.html',
    '/video-check': 'web.html',
  };
  for (const name of ['manifest.webmanifest', 'sw.js', '192.png', '512.png']) routes['/check/' + name] = name;
  const file = routes[path];
  if (!file) return new Response(null, { status: 404 });
  const body = Bun.file('dist/' + file);
  return new Response(req.method === 'HEAD' ? null : body, {
    headers: {
      'Content-Type': file.endsWith('.webmanifest') ? 'application/manifest+json' : body.type,
      'Cache-Control': 'no-cache',
      'X-Content-Type-Options': 'nosniff',
      'Referrer-Policy': 'no-referrer',
    },
  });
}
if (import.meta.main)
  Bun.serve({ hostname: '127.0.0.1', port: Number(process.env.PORT || 4180), fetch: handle });
