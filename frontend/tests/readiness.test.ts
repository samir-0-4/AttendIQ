import { invalidateReadiness, serviceWasRecentlyReady, waitForReadiness } from '../src/services/readiness';

describe('service readiness', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => {
    invalidateReadiness();
    vi.unstubAllGlobals();
    vi.useRealTimers();
  });

  it('backs off across gateway errors, a timeout, and an HTML wake page', async () => {
    const fetch = vi.fn()
      .mockResolvedValueOnce(new Response(null, { status: 502 }))
      .mockResolvedValueOnce(new Response(null, { status: 503 }))
      .mockResolvedValueOnce(new Response(null, { status: 504 }))
      .mockImplementationOnce((_url, { signal }: RequestInit) => new Promise((_, reject) => {
        signal?.addEventListener('abort', () => reject(new DOMException('Timed out', 'AbortError')));
      }))
      .mockResolvedValueOnce(new Response('<h1>Loading</h1>', { headers: { 'Content-Type': 'text/html' } }))
      .mockResolvedValueOnce(Response.json({ status: 'UP' }));
    vi.stubGlobal('fetch', fetch);
    const start = Date.now();
    const attempts: number[] = [];
    const ready = waitForReadiness(new AbortController().signal, () => attempts.push(Date.now() - start));
    await vi.advanceTimersByTimeAsync(47_000);

    expect(await ready).toBe(true);
    expect(attempts).toEqual([0, 1_000, 3_000, 7_000, 30_000, 46_000]);
    expect(fetch).toHaveBeenLastCalledWith('/api/v1/readiness', expect.objectContaining({
      credentials: 'omit', cache: 'no-store',
    }));
    expect(serviceWasRecentlyReady()).toBe(true);
  });

  it('stops after its bounded retry budget', async () => {
    const fetch = vi.fn().mockRejectedValue(new TypeError('Network unavailable'));
    vi.stubGlobal('fetch', fetch);
    const ready = waitForReadiness(new AbortController().signal, () => undefined);
    await vi.advanceTimersByTimeAsync(200_000);
    expect(await ready).toBe(false);
    expect(fetch).toHaveBeenCalledTimes(12);
  });

  it('cancels future probes when the visitor leaves', async () => {
    const fetch = vi.fn().mockResolvedValue(new Response(null, { status: 503 }));
    vi.stubGlobal('fetch', fetch);
    const controller = new AbortController();
    const ready = waitForReadiness(controller.signal, () => undefined);
    await vi.advanceTimersByTimeAsync(100);
    controller.abort();
    await vi.advanceTimersByTimeAsync(200_000);
    expect(await ready).toBe(false);
    expect(fetch).toHaveBeenCalledTimes(1);
  });
});
