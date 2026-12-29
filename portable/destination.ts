/** Separate, interactive process. No outbound operation exists on the agent API. */
import { digest } from './src/model';
import { createInterface } from 'node:readline/promises';
import { readFileSync } from 'node:fs';

type Fetcher = (url: string, options: RequestInit) => Promise<Response>;
export async function deliver(
  origin: string,
  action: 'draft' | 'suggest' | 'revise',
  file: Blob,
  token: string,
  confirm: (preview: string) => Promise<boolean>,
  send: Fetcher = fetch,
) {
  const url = new URL(origin);
  if (
    url.origin !== origin ||
    !(url.protocol === 'https:' || (url.hostname === '127.0.0.1' && url.protocol === 'http:'))
  )
    throw Error('Use an exact HTTPS origin or loopback');
  if (!['draft', 'suggest', 'revise'].includes(action)) throw Error('Unsupported action');
  const request = async (path: string, options: RequestInit = {}) =>
    send(origin + path, {
      ...options,
      signal: AbortSignal.timeout(60000),
      redirect: 'error',
      headers: { Authorization: 'Bearer ' + token, ...options.headers },
    });
  const cap = await request('/v1/capabilities');
  if (!cap.ok) throw Error('Destination unavailable');
  const capabilities = (await cap.json()) as {
    actions: string[];
    maxBytes: number;
    cost: string;
    receiptLookup: boolean;
  };
  if (
    !capabilities.actions.includes(action) ||
    !capabilities.receiptLookup ||
    !(file.size <= capabilities.maxBytes)
  )
    throw Error('Incompatible destination');
  const sha256 = await digest(file);
  const key = await digest(new Blob([JSON.stringify({ origin, action, sha256 })]));
  const verify = async (r: Response) => {
    if (!r.ok) throw Error('No receipt. Retry the identical file and destination.');
    const receipt = (await r.json()) as {
      key: string;
      sha256: string;
      id: string;
      status: string;
      suggestions?: unknown;
    };
    if (
      receipt.key !== key ||
      receipt.sha256 !== sha256 ||
      !receipt.id ||
      receipt.status !== (action === 'draft' ? 'draft' : 'complete')
    )
      throw Error('Receipt mismatch');
    return {
      key,
      sha256,
      id: receipt.id,
      status: receipt.status,
      suggestions: action === 'suggest' ? receipt.suggestions : undefined,
    };
  };
  const prior = await request('/v1/receipts/' + key);
  if (prior.status !== 404) return verify(prior);
  const details = JSON.stringify({
    origin,
    action,
    bytes: file.size,
    sha256,
    cost: capabilities.cost || 'unknown',
    data: action === 'suggest' ? 'selected brief' : 'entire selected file, including metadata',
  });
  if (!(await confirm(details))) throw Error('Declined');
  const result = await request('/v1/' + action, {
    method: 'POST',
    headers: {
      'Idempotency-Key': key,
      'X-Content-SHA256': sha256,
      'Content-Type': 'application/octet-stream',
    },
    body: file,
  });
  return verify(result);
}
if (import.meta.main) {
  if (process.env.CHECK_SCOPE !== 'transfer' || !process.stdin.isTTY)
    throw Error('Interactive transfer scope required');
  const [action, path] = process.argv.slice(2);
  if (!path || !process.env.CHECK_DESTINATION || !process.env.CHECK_CREDENTIAL_FILE)
    throw Error('Set destination and credential reference');
  const source = Bun.file(path);
  if (source.size > 512 * 1024 * 1024) throw Error('Transfer limit is 512 MiB');
  const file = new Blob([await source.arrayBuffer()]);
  if (action === 'suggest' && (!path.endsWith('.txt') || file.size > 16384))
    throw Error('Select a short UTF-8 text brief');
  const rl = createInterface({ input: process.stdin, output: process.stderr });
  try {
    const receipt = await deliver(
      process.env.CHECK_DESTINATION,
      action as 'draft' | 'suggest' | 'revise',
      file,
      readFileSync(process.env.CHECK_CREDENTIAL_FILE, 'utf8').trim(),
      async (details) => {
        console.error(JSON.stringify({ path }), details);
        return (await rl.question('Type SEND to confirm this exact transfer > ')) === 'SEND';
      },
    );
    console.log(JSON.stringify(receipt));
  } finally {
    rl.close();
  }
}
