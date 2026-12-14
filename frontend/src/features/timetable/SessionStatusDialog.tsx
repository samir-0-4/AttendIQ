import { useEffect, useRef, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Button, Input } from '../../components/ui/Primitives';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import type { AttendanceRecord, LectureSession } from '../../types/api';

export interface SessionTransition {
  session: LectureSession;
  status: 'OPEN' | 'CLOSED' | 'CANCELLED';
}

export function SessionStatusDialog({ transition, onDismiss, onSuccess }: {
  transition: SessionTransition;
  onDismiss: () => void;
  onSuccess: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [reason, setReason] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const { session, status } = transition;
  const closing = status === 'CLOSED';
  const reopening = status === 'OPEN' && session.status === 'CLOSED';
  const needsReason = reopening || status === 'CANCELLED';
  const action = closing ? 'Close' : reopening ? 'Reopen' : 'Cancel';
  const roster = useQuery({
    queryKey: ['attendance', 'session', session.id],
    queryFn: async () => unwrap<AttendanceRecord[]>(await api.get(`/attendance/session/${session.id}`)),
    enabled: closing,
    staleTime: 0,
  });
  const unmarked = roster.data?.filter((record) => record.status === 'NOT_MARKED') ?? [];

  useEffect(() => { dialog.current?.showModal(); }, []);

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    setSaving(true);
    setError('');
    try {
      await api.patch(`/lecture-sessions/${session.id}/status`, {
        status, reason: reason.trim(), confirmUnmarked: closing,
      });
      onSuccess();
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setSaving(false);
    }
  }

  return (
    <dialog ref={dialog} onCancel={onDismiss}
      className="w-[min(94vw,32rem)] rounded-xl border border-slate-200 bg-white p-6 text-slate-900 shadow-xl backdrop:bg-slate-950/60 dark:border-slate-800 dark:bg-slate-900 dark:text-slate-100"
      aria-labelledby="session-transition-title">
      <form onSubmit={submit} className="space-y-4">
        <h2 id="session-transition-title" className="text-lg font-semibold">{action} {session.subjectName}</h2>
        <p className="text-sm text-slate-500">{session.sessionDate} · {session.classSectionName}</p>
        {closing && (roster.isPending ? <p>Loading the roster…</p> : roster.isError ? (
          <p role="alert">The roster could not be loaded. <button type="button" className="underline" onClick={() => roster.refetch()}>Retry</button></p>
        ) : unmarked.length ? (
          <div className="space-y-2 text-sm">
            <p>{unmarked.length} students have no attendance record. Closing will apply your institution’s finalization policy.</p>
            <ul className="max-h-32 overflow-y-auto pl-4">
              {unmarked.map((record) => <li key={record.studentId}>{record.studentName} ({record.rollNumber})</li>)}
            </ul>
          </div>
        ) : <p className="text-sm">All students in the roster have an attendance record.</p>)}
        {needsReason && <Input label="Reason" required maxLength={500} value={reason} onChange={(event) => setReason(event.target.value)} />}
        {error && <p role="alert" className="text-sm text-red-600">{error}</p>}
        <div className="flex justify-end gap-2">
          <Button type="button" variant="outline" disabled={saving} onClick={onDismiss}>Go back</Button>
          <Button type="submit" variant={status === 'CANCELLED' ? 'danger' : 'primary'}
            disabled={saving || (closing && !roster.isSuccess) || (needsReason && !reason.trim())}>
            {saving ? 'Saving…' : `${action} session`}
          </Button>
        </div>
      </form>
    </dialog>
  );
}
