import React, { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { CalendarDays, Plus, Play, Square, XCircle } from 'lucide-react';
import { useAuth } from '../../hooks/useAuth';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import { useAppStore } from '../../store/useAppStore';
import { Button, Card, EmptyState, Input, PageHeader, Select, StatusBadge } from '../../components/ui/Primitives';
import { SessionStatusDialog, type SessionTransition } from './SessionStatusDialog';
import type { LectureSession, TimetableSlot } from '../../types/api';

const DAYS = ['', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];

export function TimetablePage() {
  const { user } = useAuth();
  const addToast = useAppStore((s) => s.addToast);
  const qc = useQueryClient();
  const [tab, setTab] = useState<'sessions' | 'weekly'>('sessions');
  const [showSlotForm, setShowSlotForm] = useState(false);
  const [transition, setTransition] = useState<SessionTransition | null>(null);

  const [classSectionId, setClassSectionId] = useState('');
  const [subjectId, setSubjectId] = useState('');
  const [teacherId, setTeacherId] = useState('');
  const [classroomId, setClassroomId] = useState('');
  const [dayOfWeek, setDayOfWeek] = useState(1);
  const [startTime, setStartTime] = useState('10:00');
  const [endTime, setEndTime] = useState('11:00');
  const [effectiveFrom, setEffectiveFrom] = useState(() => new Date().toISOString().slice(0, 10));
  const [effectiveTo, setEffectiveTo] = useState(() => {
    const d = new Date();
    d.setDate(d.getDate() + 60);
    return d.toISOString().slice(0, 10);
  });

  const sessionsQuery = useQuery({
    queryKey: ['lecture-sessions'],
    queryFn: async () => unwrap<LectureSession[]>(await api.get('/lecture-sessions')),
  });

  const timetableQuery = useQuery({
    queryKey: ['timetable'],
    queryFn: async () => unwrap<TimetableSlot[]>(await api.get('/timetable')),
  });

  const isAdmin = user?.role === 'ADMIN';
  const canManage = user?.role === 'ADMIN' || user?.role === 'TEACHER';

  const sectionsQuery = useQuery({
    queryKey: ['class-sections'],
    queryFn: async () => unwrap<Array<{ id: number; name: string }>>(await api.get('/class-sections')),
    enabled: isAdmin,
  });
  const subjectsQuery = useQuery({
    queryKey: ['subjects'],
    queryFn: async () => unwrap<Array<{ id: number; code: string; name: string }>>(await api.get('/subjects')),
    enabled: isAdmin,
  });
  const teachersQuery = useQuery({
    queryKey: ['teachers-list'],
    queryFn: async () => unwrap<{ content: Array<{ id: number; fullName: string }> }>(await api.get('/teachers?size=100')),
    enabled: isAdmin,
  });
  const classroomsQuery = useQuery({
    queryKey: ['classrooms'],
    queryFn: async () => unwrap<Array<{ id: number; roomCode: string }>>(await api.get('/classrooms')),
    enabled: isAdmin,
  });

  const handleCreateSlot = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/timetable', {
        classSectionId: Number(classSectionId),
        subjectId: Number(subjectId),
        teacherId: Number(teacherId),
        classroomId: classroomId ? Number(classroomId) : null,
        dayOfWeek,
        startTime,
        endTime,
        effectiveFrom,
        effectiveTo,
      });
      addToast({ title: 'Timetable slot added', variant: 'success' });
      setShowSlotForm(false);
      qc.invalidateQueries({ queryKey: ['timetable'] });
    } catch (err) {
      addToast({ title: 'Schedule conflict or invalid input', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleGenerate = async () => {
    try {
      const to = new Date();
      to.setDate(to.getDate() + 14);
      const res = unwrap<{ createdCount: number }>(
        await api.post('/lecture-sessions/generate', {
          fromDate: new Date().toISOString().slice(0, 10),
          toDate: to.toISOString().slice(0, 10),
        }),
      );
      addToast({ title: `Generated ${res.createdCount} lecture session(s)`, variant: 'success' });
      qc.invalidateQueries({ queryKey: ['lecture-sessions'] });
    } catch (err) {
      addToast({ title: 'Generation failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const openSession = async (id: number) => {
    try {
      await api.patch(`/lecture-sessions/${id}/status`, { status: 'OPEN' });
      addToast({ title: 'Session opened', variant: 'success' });
      qc.invalidateQueries({ queryKey: ['lecture-sessions'] });
    } catch (err) {
      addToast({ title: 'Update failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  return (
    <div>
      <PageHeader
        title="Timetable & Lecture Sessions"
        description="View weekly recurring schedules and manage individual lecture sessions."
        actions={
          isAdmin && (
            <>
              <Button variant="outline" onClick={handleGenerate}>
                <CalendarDays className="h-4 w-4" /> Generate Next 14 Days
              </Button>
              {isAdmin && (
                <Button onClick={() => setShowSlotForm((v) => !v)}>
                  <Plus className="h-4 w-4" /> Add Timetable Slot
                </Button>
              )}
            </>
          )
        }
      />

      {showSlotForm && isAdmin && (
        <Card className="mb-6 p-5">
          <h2 className="mb-4 text-sm font-semibold">Create Weekly Timetable Slot (Conflict-Checked)</h2>
          <form onSubmit={handleCreateSlot} className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <Select label="Class Section" required value={classSectionId} onChange={(e) => setClassSectionId(e.target.value)}>
              <option value="">Select section</option>
              {sectionsQuery.data?.map((s) => (
                <option key={s.id} value={s.id}>{s.name}</option>
              ))}
            </Select>
            <Select label="Subject" required value={subjectId} onChange={(e) => setSubjectId(e.target.value)}>
              <option value="">Select subject</option>
              {subjectsQuery.data?.map((s) => (
                <option key={s.id} value={s.id}>{s.code} — {s.name}</option>
              ))}
            </Select>
            <Select label="Teacher" required value={teacherId} onChange={(e) => setTeacherId(e.target.value)}>
              <option value="">Select teacher</option>
              {teachersQuery.data?.content.map((t) => (
                <option key={t.id} value={t.id}>{t.fullName}</option>
              ))}
            </Select>
            <Select label="Classroom" value={classroomId} onChange={(e) => setClassroomId(e.target.value)}>
              <option value="">Optional room</option>
              {classroomsQuery.data?.map((c) => (
                <option key={c.id} value={c.id}>{c.roomCode}</option>
              ))}
            </Select>
            <Select label="Day of Week" value={dayOfWeek} onChange={(e) => setDayOfWeek(Number(e.target.value))}>
              {[1, 2, 3, 4, 5, 6, 7].map((d) => (
                <option key={d} value={d}>{DAYS[d]}</option>
              ))}
            </Select>
            <Input label="Start Time" type="time" required value={startTime} onChange={(e) => setStartTime(e.target.value)} />
            <Input label="End Time" type="time" required value={endTime} onChange={(e) => setEndTime(e.target.value)} />
            <Input label="Effective From" type="date" required value={effectiveFrom} onChange={(e) => setEffectiveFrom(e.target.value)} />
            <Input label="Effective To" type="date" required value={effectiveTo} onChange={(e) => setEffectiveTo(e.target.value)} />
            <div className="flex items-end gap-2 sm:col-span-2">
              <Button type="submit">Save Slot</Button>
              <Button type="button" variant="ghost" onClick={() => setShowSlotForm(false)}>Cancel</Button>
            </div>
          </form>
        </Card>
      )}

      <div className="mb-4 flex gap-2">
        <Button variant={tab === 'sessions' ? 'primary' : 'outline'} size="sm" onClick={() => setTab('sessions')}>
          Upcoming &amp; Recent Sessions
        </Button>
        <Button variant={tab === 'weekly' ? 'primary' : 'outline'} size="sm" onClick={() => setTab('weekly')}>
          Weekly Timetable
        </Button>
      </div>

      {tab === 'sessions' ? (
        <Card className="overflow-hidden">
          {sessionsQuery.isPending ? <p className="p-5 text-sm">Loading sessions…</p> : sessionsQuery.isError ? (
            <p className="p-5 text-sm text-red-600" role="alert">{extractErrorMessage(sessionsQuery.error)}</p>
          ) : sessionsQuery.data?.length ? (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase text-slate-500 dark:border-slate-800 dark:bg-slate-950">
                  <tr>
                    <th className="px-4 py-3">Date &amp; Time</th>
                    <th className="px-4 py-3">Subject</th>
                    <th className="px-4 py-3">Section</th>
                    <th className="px-4 py-3">Teacher</th>
                    <th className="px-4 py-3">Status</th>
                    {canManage && <th className="px-4 py-3 text-right">Controls</th>}
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
                  {sessionsQuery.data.map((s) => (
                    <tr key={s.id} className="hover:bg-slate-50/70 dark:hover:bg-slate-800/30">
                      <td className="px-4 py-3 tabular-nums">
                        <div className="font-medium">{s.sessionDate}</div>
                        <div className="text-xs text-slate-500">{s.startTime.slice(0, 5)} – {s.endTime.slice(0, 5)}</div>
                      </td>
                      <td className="px-4 py-3">
                        <div className="font-medium">{s.subjectCode}</div>
                        <div className="text-xs text-slate-500">{s.subjectName}</div>
                      </td>
                      <td className="px-4 py-3">{s.classSectionName}</td>
                      <td className="px-4 py-3 text-slate-600 dark:text-slate-300">{s.teacherName}</td>
                      <td className="px-4 py-3"><StatusBadge status={s.status} /></td>
                      {canManage && (
                        <td className="px-4 py-3 text-right">
                          <div className="inline-flex gap-1.5">
                            {s.status === 'SCHEDULED' && (
                              <Button size="sm" onClick={() => openSession(s.id)}>
                                <Play className="h-3.5 w-3.5" /> Open
                              </Button>
                            )}
                            {s.status === 'OPEN' && (
                              <Button size="sm" variant="secondary" onClick={() => setTransition({ session: s, status: 'CLOSED' })}>
                                <Square className="h-3.5 w-3.5" /> Close
                              </Button>
                            )}
                            {isAdmin && s.status === 'CLOSED' && (
                              <Button size="sm" variant="outline" onClick={() => setTransition({ session: s, status: 'OPEN' })}>Reopen</Button>
                            )}
                            {s.status !== 'CANCELLED' && s.status !== 'CLOSED' && (
                              <Button size="sm" variant="ghost" onClick={() => setTransition({ session: s, status: 'CANCELLED' })}>
                                <XCircle className="h-3.5 w-3.5 text-red-600" /> Cancel
                              </Button>
                            )}
                          </div>
                        </td>
                      )}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : (
            <EmptyState
              title="No lecture sessions in range"
              description="Generate sessions from your weekly timetable or ask your administrator to configure classes."
            />
          )}
        </Card>
      ) : (
        <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
          {(timetableQuery.data ?? []).map((slot) => (
            <Card key={slot.id} className="p-4">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold uppercase tracking-wider text-brand-600">
                  {DAYS[slot.dayOfWeek]}
                </span>
                <span className="text-xs tabular-nums text-slate-500">
                  {slot.startTime.slice(0, 5)} – {slot.endTime.slice(0, 5)}
                </span>
              </div>
              <h3 className="mt-2 text-sm font-semibold">{slot.subjectCode} · {slot.subjectName}</h3>
              <p className="mt-1 text-xs text-slate-500">
                Section {slot.classSectionName} · {slot.teacherName}
                {slot.classroomCode ? ` · Room ${slot.classroomCode}` : ''}
              </p>
            </Card>
          ))}
        </div>
      )}
      {transition && (
        <SessionStatusDialog transition={transition} onDismiss={() => setTransition(null)} onSuccess={() => {
          setTransition(null);
          addToast({ title: 'Session updated', variant: 'success' });
          qc.invalidateQueries({ queryKey: ['lecture-sessions'] });
          qc.invalidateQueries({ queryKey: ['attendance'] });
        }} />
      )}
    </div>
  );
}
