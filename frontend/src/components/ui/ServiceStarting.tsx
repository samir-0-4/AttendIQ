import { ArrowLeft, LoaderCircle, RotateCw, WifiOff } from 'lucide-react';
import { Link } from 'react-router-dom';
import type { Readiness } from '../../hooks/useServiceReadiness';
import { Button, Card } from './Primitives';

const messages = {
  checking: ['Connecting to AttendIQ', 'Checking that the service is ready for sign-in.'],
  starting: ['Starting the service', 'The service may go to sleep when it’s idle. This page will continue as soon as it’s ready.'],
  'taking-longer': ['Still starting up', 'This is taking a little longer. We’re still checking the connection for you.'],
  unavailable: ['AttendIQ is temporarily unavailable', 'Check your internet connection or give the service a moment, then try again.'],
};

export function ServiceStarting({ status, retry }: { status: Exclude<Readiness, 'ready'>; retry: () => void }) {
  const [title, description] = messages[status];
  const unavailable = status === 'unavailable';

  return (
    <main className="flex min-h-screen items-center justify-center bg-slate-50 px-4 py-12 dark:bg-slate-950">
      <div className="w-full max-w-md space-y-5">
        <Link to="/" className="inline-flex items-center gap-2 text-sm font-semibold text-slate-900 dark:text-white">
          <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-brand-600 text-xs font-bold text-white">AQ</span>
          AttendIQ
        </Link>
        <Card className="border-t-4 border-t-brand-500 p-6 sm:p-8">
          <div role="status" aria-live="polite" aria-atomic="true" className="space-y-3">
            <div className="inline-flex rounded-xl bg-brand-50 p-3 text-brand-700 dark:bg-brand-900/40 dark:text-brand-300">
              {unavailable ? <WifiOff size={22} aria-hidden="true" /> : <LoaderCircle size={22} aria-hidden="true" className="motion-safe:animate-spin" />}
            </div>
            <h1 className="text-2xl font-semibold tracking-tight">{title}</h1>
            <p className="text-sm leading-6 text-slate-600 dark:text-slate-400">{description}</p>
          </div>
          <div className="mt-6 flex flex-wrap items-center gap-4">
            {unavailable && <Button onClick={retry}><RotateCw size={16} aria-hidden="true" /> Try again</Button>}
            <Link to="/" className="inline-flex items-center gap-2 text-sm font-medium text-slate-600 hover:underline dark:text-slate-400">
              <ArrowLeft size={16} aria-hidden="true" /> Back to home
            </Link>
          </div>
        </Card>
      </div>
    </main>
  );
}
