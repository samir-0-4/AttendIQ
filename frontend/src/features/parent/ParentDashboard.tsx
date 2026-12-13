import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { BarChart, Bar, XAxis, YAxis, Tooltip, ResponsiveContainer, ReferenceLine } from 'recharts';
import { ShieldCheck, Users } from 'lucide-react';
import { api, unwrap } from '../../services/api';
import { Card, EmptyState, PageHeader, Select, StatMetric, StatusBadge } from '../../components/ui/Primitives';
import type { AnnouncementItem, HolidayItem, PredictionResult, StudentAttendanceSummary } from '../../types/api';

interface LinkedChild {
  id: number;
  studentId: number;
  studentName: string;
  rollNumber: string;
  relationship: string;
}

export function ParentDashboard() {
  const linksQuery = useQuery({
    queryKey: ['parent', 'children'],
    queryFn: async () => unwrap<LinkedChild[]>(await api.get('/parents/my-students')),
  });

  const [selectedStudentId, setSelectedStudentId] = useState<number | null>(null);
  const activeStudentId = linksQuery.data?.find((student) => student.studentId === selectedStudentId)?.studentId
    ?? linksQuery.data?.[0]?.studentId ?? null;

  const summaryQuery = useQuery({
    queryKey: ['parent', 'summary', activeStudentId],
    queryFn: async () => unwrap<StudentAttendanceSummary>(await api.get(`/attendance/student/${activeStudentId}/summary`)),
    enabled: !!activeStudentId,
  });

  const predictionQuery = useQuery({
    queryKey: ['parent', 'prediction', activeStudentId],
    queryFn: async () => unwrap<PredictionResult>(await api.get(`/predictions/student/${activeStudentId}`)),
    enabled: !!activeStudentId,
  });

  const announcementsQuery = useQuery({
    queryKey: ['announcements'],
    queryFn: async () => unwrap<AnnouncementItem[]>(await api.get('/announcements')),
  });

  const holidaysQuery = useQuery({
    queryKey: ['holidays'],
    queryFn: async () => unwrap<HolidayItem[]>(await api.get('/holidays')),
  });

  if (!linksQuery.isLoading && (!linksQuery.data || linksQuery.data.length === 0)) {
    return (
      <div>
        <PageHeader title="Parent Portal" description="Authorized attendance overview for linked students." />
        <EmptyState
          title="No linked students authorized"
          description="Ask your institution administrator to link your account to your student and verify student consent."
        />
      </div>
    );
  }

  const summary = summaryQuery.data;
  const pred = predictionQuery.data;

  return (
    <div className="space-y-6">
      <PageHeader
        title="Parent & Guardian Overview"
        description="Monitor authorized student attendance, subject standing, and campus notices."
        actions={
          linksQuery.data && linksQuery.data.length > 0 && (
            <Select
              value={activeStudentId ?? ''}
              onChange={(e) => setSelectedStudentId(Number(e.target.value))}
            >
              {linksQuery.data.map((c) => (
                <option key={c.studentId} value={c.studentId}>
                  {c.studentName} ({c.rollNumber})
                </option>
              ))}
            </Select>
          )
        }
      />

      <div className="grid gap-4 sm:grid-cols-3">
        <StatMetric
          label="Overall Attendance"
          value={summary ? `${summary.overallPercentage.toFixed(1)}%` : '—'}
          subtext={summary ? `Required minimum: ${summary.requiredPercentage}%` : undefined}
          tone={summary?.belowThreshold ? 'danger' : 'success'}
          icon={<Users className="h-4 w-4" />}
        />
        <StatMetric
          label="Attendance credit"
          value={summary?.weightedAttended ?? '—'}
          subtext={summary ? `Over ${summary.totalLectures} finalized lectures` : undefined}
        />
        <StatMetric
          label="Risk Standing"
          value={pred?.riskLevel ?? '—'}
          subtext={pred ? `Projected: ${pred.projectedPercentage.toFixed(1)}%` : undefined}
          tone={pred?.riskLevel === 'LOW' ? 'success' : 'warning'}
          icon={<ShieldCheck className="h-4 w-4" />}
        />
      </div>

      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-7">
          <h2 className="mb-4 text-sm font-semibold">Subject-wise Attendance</h2>
          <div className="h-64">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={summary?.subjects ?? []}>
                <XAxis dataKey="subjectCode" tick={{ fontSize: 11 }} />
                <YAxis domain={[0, 100]} tick={{ fontSize: 11 }} />
                <Tooltip />
                <ReferenceLine y={summary?.requiredPercentage ?? 75} stroke="#4F46E5" strokeDasharray="3 3" />
                <Bar dataKey="percentage" fill="#4F46E5" radius={[6, 6, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </Card>

        <Card className="space-y-4 p-5 lg:col-span-5">
          <h2 className="text-sm font-semibold">Academic Alerts &amp; Holidays</h2>
          <div className="space-y-2">
            {(announcementsQuery.data ?? []).slice(0, 3).map((a) => (
              <div key={a.id} className="rounded-lg border border-slate-200 p-3 text-xs dark:border-slate-800">
                <div className="flex justify-between font-semibold">
                  <span>{a.title}</span>
                  <StatusBadge status={a.severity === 'EMERGENCY' ? 'CRITICAL' : 'SCHEDULED'} />
                </div>
                <p className="mt-1 text-slate-600 dark:text-slate-400">{a.body}</p>
              </div>
            ))}
            {(holidaysQuery.data ?? []).slice(0, 2).map((h) => (
              <div key={h.id} className="rounded-lg border border-slate-200 p-3 text-xs dark:border-slate-800">
                <span className="font-medium">{h.holidayDate}</span> — {h.title}
              </div>
            ))}
          </div>
          <p className="text-[11px] text-slate-400">
            Privacy notice: Medical documents, biometric embeddings, and private assistant chats are hidden by institutional policy.
          </p>
        </Card>
      </div>
    </div>
  );
}
