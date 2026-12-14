import React, { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Bell, Calendar, Megaphone, Trash2 } from 'lucide-react';
import { useAuth } from '../../hooks/useAuth';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import { useAppStore } from '../../store/useAppStore';
import { Button, Card, Input, PageHeader, Select } from '../../components/ui/Primitives';
import type { AnnouncementItem, HolidayItem, NotificationItem, PageResponse } from '../../types/api';

export function AlertsAndCalendarPage() {
  const { user } = useAuth();
  const addToast = useAppStore((s) => s.addToast);
  const qc = useQueryClient();
  const isAdmin = user?.role === 'ADMIN';

  const [holidayDate, setHolidayDate] = useState('');
  const [holidayTitle, setHolidayTitle] = useState('');
  const [holidayType, setHolidayType] = useState<HolidayItem['holidayType']>('PUBLIC');

  const [annTitle, setAnnTitle] = useState('');
  const [annBody, setAnnBody] = useState('');
  const [annSeverity, setAnnSeverity] = useState<AnnouncementItem['severity']>('INFO');

  const holidaysQuery = useQuery({
    queryKey: ['holidays'],
    queryFn: async () => unwrap<HolidayItem[]>(await api.get('/holidays')),
  });

  const announcementsQuery = useQuery({
    queryKey: ['announcements'],
    queryFn: async () => unwrap<AnnouncementItem[]>(await api.get('/announcements')),
  });

  const notifQuery = useQuery({
    queryKey: ['notifications', 'all'],
    queryFn: async () => unwrap<PageResponse<NotificationItem>>(await api.get('/notifications?size=20')),
  });

  const prefsQuery = useQuery({
    queryKey: ['notifications', 'prefs'],
    queryFn: async () =>
      unwrap<{
        inAppEnabled: boolean;
        emailEnabled: boolean;
        lowAttendanceAlerts: boolean;
        excuseUpdates: boolean;
        timetableChanges: boolean;
        emergencyAlerts: boolean;
        weeklySummary: boolean;
      }>(await api.get('/notifications/preferences')),
  });

  const createHoliday = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/holidays', { holidayDate, title: holidayTitle, holidayType });
      addToast({ title: 'Holiday declared', variant: 'success' });
      setHolidayDate('');
      setHolidayTitle('');
      qc.invalidateQueries({ queryKey: ['holidays'] });
    } catch (err) {
      addToast({ title: 'Error', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const createAnnouncement = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/announcements', { title: annTitle, body: annBody, severity: annSeverity, targetRole: 'ALL' });
      addToast({ title: 'Announcement published', variant: 'success' });
      setAnnTitle('');
      setAnnBody('');
      qc.invalidateQueries({ queryKey: ['announcements'] });
    } catch (err) {
      addToast({ title: 'Error', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const togglePref = async (key: string, val: boolean) => {
    if (!prefsQuery.data) return;
    const next = { ...prefsQuery.data, [key]: val };
    await api.put('/notifications/preferences', next);
    qc.invalidateQueries({ queryKey: ['notifications', 'prefs'] });
    addToast({ title: 'Preference updated', variant: 'success' });
  };

  return (
    <div className="space-y-6">
      <PageHeader title="Academic Calendar, Announcements & Alerts" description="Manage holidays, emergency broadcasts, and notification preferences." />

      <div className="grid gap-6 lg:grid-cols-2">
        <Card className="p-5">
          <div className="mb-4 flex items-center gap-2">
            <Calendar className="h-4 w-4 text-brand-600" />
            <h2 className="text-sm font-semibold">Declared Holidays</h2>
          </div>
          {isAdmin && (
            <form onSubmit={createHoliday} className="mb-4 grid gap-2 sm:grid-cols-3">
              <Input type="date" required value={holidayDate} onChange={(e) => setHolidayDate(e.target.value)} />
              <Input placeholder="Holiday title" required value={holidayTitle} onChange={(e) => setHolidayTitle(e.target.value)} />
              <div className="flex gap-2">
                <Select value={holidayType} onChange={(e) => setHolidayType(e.target.value as any)}>
                  <option value="PUBLIC">Public</option>
                  <option value="ACADEMIC">Academic</option>
                  <option value="EMERGENCY">Emergency</option>
                </Select>
                <Button type="submit" size="sm">Add</Button>
              </div>
            </form>
          )}
          <div className="space-y-2">
            {(holidaysQuery.data ?? []).map((h) => (
              <div key={h.id} className="flex items-center justify-between rounded-lg border border-slate-200 p-3 text-sm dark:border-slate-800">
                <div>
                  <p className="font-medium">{h.title}</p>
                  <p className="text-xs text-slate-500 tabular-nums">{h.holidayDate} · {h.holidayType}</p>
                </div>
                {isAdmin && (
                  <button
                    type="button"
                    onClick={async () => {
                      await api.delete(`/holidays/${h.id}`);
                      qc.invalidateQueries({ queryKey: ['holidays'] });
                    }}
                    className="text-slate-400 hover:text-red-600"
                    aria-label="Delete holiday"
                  >
                    <Trash2 className="h-4 w-4" />
                  </button>
                )}
              </div>
            ))}
          </div>
        </Card>

        <Card className="p-5">
          <div className="mb-4 flex items-center gap-2">
            <Megaphone className="h-4 w-4 text-brand-600" />
            <h2 className="text-sm font-semibold">Campus Announcements &amp; Emergency Alerts</h2>
          </div>
          {isAdmin && (
            <form onSubmit={createAnnouncement} className="mb-4 space-y-2">
              <div className="grid gap-2 sm:grid-cols-3">
                <div className="sm:col-span-2">
                  <Input placeholder="Announcement title" required value={annTitle} onChange={(e) => setAnnTitle(e.target.value)} />
                </div>
                <Select value={annSeverity} onChange={(e) => setAnnSeverity(e.target.value as any)}>
                  <option value="INFO">Info</option>
                  <option value="WARNING">Warning</option>
                  <option value="EMERGENCY">Emergency</option>
                </Select>
              </div>
              <div className="flex gap-2">
                <input
                  required
                  value={annBody}
                  onChange={(e) => setAnnBody(e.target.value)}
                  placeholder="Message body..."
                  className="flex-1 rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm dark:border-slate-700 dark:bg-slate-950"
                />
                <Button type="submit">Publish</Button>
              </div>
            </form>
          )}
          <div className="space-y-2.5">
            {(announcementsQuery.data ?? []).map((a) => (
              <div
                key={a.id}
                className={`rounded-lg border p-3 text-sm ${
                  a.severity === 'EMERGENCY'
                    ? 'border-red-300 bg-red-50/70 dark:border-red-900 dark:bg-red-950/30'
                    : 'border-slate-200 dark:border-slate-800'
                }`}
              >
                <div className="flex items-center justify-between">
                  <span className="font-semibold">{a.title}</span>
                  <span className="text-[11px] font-medium uppercase text-slate-500">{a.severity}</span>
                </div>
                <p className="mt-1 text-xs text-slate-600 dark:text-slate-300">{a.body}</p>
              </div>
            ))}
          </div>
        </Card>
      </div>

      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-7">
          <div className="mb-3 flex items-center gap-2">
            <Bell className="h-4 w-4 text-brand-600" />
            <h2 className="text-sm font-semibold">Recent Notifications</h2>
          </div>
          <div className="space-y-2">
            {(notifQuery.data?.content ?? []).map((n) => (
              <div key={n.id} className="rounded-lg border border-slate-200 p-3 text-xs dark:border-slate-800">
                <div className="flex justify-between font-medium">
                  <span>{n.title}</span>
                  <span className="text-slate-400">{n.read ? 'Read' : 'Unread'}</span>
                </div>
                <p className="mt-1 text-slate-600 dark:text-slate-400">{n.message}</p>
              </div>
            ))}
          </div>
        </Card>

        <Card className="p-5 lg:col-span-5">
          <h2 className="mb-3 text-sm font-semibold">Notification Preferences</h2>
          {prefsQuery.data && (
            <div className="space-y-2.5 text-sm">
              {[
                ['inAppEnabled', 'In-App Notifications'],
                ['emailEnabled', 'Email Notifications'],
                ['lowAttendanceAlerts', 'Low Attendance Warnings'],
                ['excuseUpdates', 'Excuse & Correction Updates'],
                ['timetableChanges', 'Timetable & Lecture Changes'],
                ['emergencyAlerts', 'Emergency & Holiday Broadcasts'],
              ].map(([key, label]) => (
                <label key={key} className="flex items-center justify-between rounded-lg border border-slate-200 px-3 py-2 dark:border-slate-800">
                  <span className="text-xs font-medium">{label}</span>
                  <input
                    type="checkbox"
                    checked={(prefsQuery.data as any)[key]}
                    onChange={(e) => togglePref(key, e.target.checked)}
                    className="h-4 w-4 accent-brand-600"
                  />
                </label>
              ))}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}
