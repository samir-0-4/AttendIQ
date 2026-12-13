import { apiUrl } from './api';

const PROBE_TIMEOUT_MS = 15_000;
const TOTAL_TIMEOUT_MS = 200_000;
const MAX_ATTEMPTS = 12;
const MAX_RETRY_DELAY_MS = 22_000;
const RECENT_READINESS_MS = 30_000;
let lastReadyAt: number | undefined;

export function serviceWasRecentlyReady() {
  return lastReadyAt !== undefined && Date.now() - lastReadyAt < RECENT_READINESS_MS;
}

export function invalidateReadiness() {
  lastReadyAt = undefined;
}

async function probe(signal: AbortSignal, timeoutMs: number) {
  const request = new AbortController();
  const cancel = () => request.abort();
  signal.addEventListener('abort', cancel, { once: true });
  const timeout = setTimeout(cancel, timeoutMs);
  try {
    const response = await fetch(apiUrl('/readiness'), {
      signal: request.signal,
      credentials: 'omit',
      cache: 'no-store',
      headers: { Accept: 'application/json' },
    });
    if ([429, 502, 503, 504].includes(response.status)) return 'retry';
    if (!response.ok) return 'unavailable';
    // A proxy can return an HTML startup page with status 200.
    if (!response.headers.get('content-type')?.includes('application/json')) return 'retry';
    const body = await response.json();
    return body?.status === 'UP' ? 'ready' : 'retry';
  } catch {
    return 'retry';
  } finally {
    clearTimeout(timeout);
    signal.removeEventListener('abort', cancel);
  }
}

function wait(delayMs: number, signal: AbortSignal) {
  return new Promise<void>((resolve) => {
    const finish = () => {
      clearTimeout(timer);
      signal.removeEventListener('abort', finish);
      resolve();
    };
    const timer = setTimeout(finish, delayMs);
    signal.addEventListener('abort', finish, { once: true });
  });
}

export async function waitForReadiness(signal: AbortSignal, onAttempt: (attempt: number) => void) {
  const deadline = Date.now() + TOTAL_TIMEOUT_MS;
  for (let attempt = 1; attempt <= MAX_ATTEMPTS && !signal.aborted; attempt += 1) {
    const remaining = deadline - Date.now();
    if (remaining <= 0) break;
    onAttempt(attempt);
    const result = await probe(signal, Math.min(remaining, PROBE_TIMEOUT_MS));
    if (signal.aborted) break;
    if (result === 'ready') {
      lastReadyAt = Date.now();
      return true;
    }
    if (result === 'unavailable' || attempt === MAX_ATTEMPTS) break;
    const backoff = Math.min(1_000 * 2 ** (attempt - 1), MAX_RETRY_DELAY_MS);
    const delay = Math.min(backoff, deadline - Date.now());
    if (delay <= 0) break;
    await wait(delay, signal);
  }
  return false;
}
