import { useEffect, useState } from 'react';
import { invalidateReadiness, serviceWasRecentlyReady, waitForReadiness } from '../services/readiness';

export type Readiness = 'checking' | 'starting' | 'taking-longer' | 'ready' | 'unavailable';

export function useServiceReadiness() {
  const [status, setStatus] = useState<Readiness>(() => serviceWasRecentlyReady() ? 'ready' : 'checking');
  const [check, setCheck] = useState(0);

  useEffect(() => {
    if (serviceWasRecentlyReady()) {
      setStatus('ready');
      return;
    }
    const controller = new AbortController();
    const longerThanUsual = setTimeout(() => setStatus('taking-longer'), 45_000);
    void waitForReadiness(controller.signal, (attempt) => {
      if (attempt > 1) setStatus((current) => current === 'checking' ? 'starting' : current);
    }).then((ready) => {
      clearTimeout(longerThanUsual);
      if (!controller.signal.aborted) setStatus(ready ? 'ready' : 'unavailable');
    });

    return () => {
      controller.abort();
      clearTimeout(longerThanUsual);
    };
  }, [check]);

  function retry() {
    invalidateReadiness();
    setStatus('checking');
    setCheck((current) => current + 1);
  }

  return { status, retry };
}
