import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { AreaChart, Area, BarChart, Bar, XAxis, YAxis, Tooltip, ResponsiveContainer } from 'recharts';
import { Users, GraduationCap, Radio, TrendingUp, Activity, ArrowRight } from 'lucide-react';
import { api, unwrap } from '../../services/api';
import { useCampusSetup } from '../academic/academicApi';
import { AttendancePoliciesCard, InstitutionProfileCard } from '../academic/InstitutionSettingsPages';
import { Button, Card, EmptyState, PageHeader, StatMetric, StatusBadge } from '../../components/ui/Primitives';
import type { DashboardAnalytics, PageResponse, PredictionResult } from '../../types/api';

export function AdminDashboard() {
  const setupQuery = useCampusSetup();
  const analyticsQuery = useQuery({
    queryKey: ['analytics', 'overview'],
    queryFn: async () => unwrap<DashboardAnalytics>(await api.get('/analytics/overview')),
  });

  const aiStatusQuery = useQuery({
    queryKey: ['ai-status'],
    queryFn: async () => unwrap<{ status: string; ai_available: boolean; model_version: string; ai_mode: string }>(
      await api.get('/recognition/ai-status'),
    ),
  });

  const riskQuery = useQuery({
    queryKey: ['risk-radar'],
    queryFn: async () => unwrap<PredictionResult[]>(await api.get('/predictions/risk-radar')),
  });

  const data = analyticsQuery.data;
  const setup = setupQuery.data;

  return (
    <div className="space-y-6">
      <PageHeader
        title="Institution Command Center"
        description="Real-time attendance operations, department metrics, and early risk intelligence."
        actions={
          <div className="flex items-center gap-2 rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs dark:border-slate-800 dark:bg-slate-900">
            <Activity className={`h-3.5 w-3.5 ${aiStatusQuery.data?.ai_available ? 'text-emerald-600' : 'text-amber-600'}`} />
            <span>
              AI Service: <strong>{aiStatusQuery.data?.status ?? 'checking'}</strong>
              {aiStatusQuery.data?.model_version ? ` (${aiStatusQuery.data.model_version})` : ''}
            </span>
          </div>
        }
      />

      {setup && !setup.completed && (
        <Card className="flex flex-wrap items-center justify-between gap-4 border-brand-200 bg-brand-50/70 p-4 dark:border-brand-900 dark:bg-brand-950/30">
          <div>
            <p className="text-sm font-semibold text-slate-900 dark:text-white">
              Campus setup is in progress (Step {setup.step} of 9)
            </p>
            <p className="text-xs text-slate-600 dark:text-slate-300">
              Complete academic years, departments, programs, semesters, subjects, classrooms, and sections before launching timetables.
            </p>
          </div>
          <Link to="/admin/setup">
            <Button size="sm">
              Resume Campus Setup <ArrowRight className="h-3.5 w-3.5" />
            </Button>
          </Link>
        </Card>
      )}

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatMetric label="Total Students" value={data?.totalStudents ?? 0} icon={<GraduationCap className="h-4 w-4" />} />
        <StatMetric label="Total Faculty" value={data?.totalTeachers ?? 0} icon={<Users className="h-4 w-4" />} />
        <StatMetric label="Active Sessions" value={data?.activeSessions ?? 0} tone="brand" icon={<Radio className="h-4 w-4" />} />
        <StatMetric
          label="30-Day Attendance"
          value={`${(data?.overallAttendancePercentage ?? 0).toFixed(1)}%`}
          subtext={`${data?.todayPresentCount ?? 0} / ${data?.todayTotalMarked ?? 0} present today`}
          tone="success"
          icon={<TrendingUp className="h-4 w-4" />}
        />
      </div>

      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-7">
          <h2 className="mb-4 text-sm font-semibold">Attendance Trend (Last 30 Days)</h2>
          <div className="h-64">
            <ResponsiveContainer width="100%" height="100%">
              <AreaChart data={data?.trend ?? []}>
                <XAxis dataKey="date" tick={{ fontSize: 11 }} />
                <YAxis domain={[0, 100]} tick={{ fontSize: 11 }} />
                <Tooltip />
                <Area type="monotone" dataKey="percentage" stroke="#4F46E5" fill="#E0E7FF" strokeWidth={2} />
              </AreaChart>
            </ResponsiveContainer>
          </div>
        </Card>

        <Card className="p-5 lg:col-span-5">
          <h2 className="mb-4 text-sm font-semibold">Department Performance</h2>
          <div className="h-64">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={data?.departmentPerformance ?? []}>
                <XAxis dataKey="departmentName" tick={{ fontSize: 11 }} />
                <YAxis domain={[0, 100]} tick={{ fontSize: 11 }} />
                <Tooltip />
                <Bar dataKey="averagePercentage" fill="#4F46E5" radius={[6, 6, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </Card>
      </div>

      <Card className="p-5">
        <h2 className="mb-3 text-sm font-semibold">Students Requiring Early Attention</h2>
        {data && (data.totalTeachers === 0 || data.totalStudents === 0) ? (
          <EmptyState
            title={data.totalTeachers === 0 ? 'Add your first teacher' : 'Onboard your students'}
            description={
              data.totalTeachers === 0
                ? 'Add teachers to begin assigning subjects and creating lecture schedules.'
                : 'Add or bulk-import students and enroll them into active class sections.'
            }
            action={
              <div className="flex flex-wrap justify-center gap-2">
                {data.totalTeachers === 0 && (
                  <Link to="/admin/teachers"><Button size="sm">Add Teacher</Button></Link>
                )}
                {data.totalStudents === 0 && (
                  <Link to="/admin/students"><Button size="sm" variant="outline">Add Students</Button></Link>
                )}
              </div>
            }
          />
        ) : (riskQuery.data ?? []).length === 0 ? (
          <EmptyState title="No at-risk students flagged" description="Conducted sessions and risk evaluations will populate early attention alerts here." />
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-200 text-xs uppercase text-slate-500 dark:border-slate-800">
                <tr>
                  <th className="py-2.5 pr-4">Student</th>
                  <th className="py-2.5 pr-4">Current %</th>
                  <th className="py-2.5 pr-4">Projected %</th>
                  <th className="py-2.5 pr-4">Risk Level</th>
                  <th className="py-2.5">Primary Factor</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
                {(riskQuery.data ?? []).slice(0, 8).map((r) => (
                  <tr key={r.studentId}>
                    <td className="py-2.5 pr-4 font-medium">{r.studentName} <span className="text-xs text-slate-500">({r.rollNumber})</span></td>
                    <td className="py-2.5 pr-4 tabular-nums">{r.currentPercentage.toFixed(1)}%</td>
                    <td className="py-2.5 pr-4 tabular-nums">{r.projectedPercentage.toFixed(1)}%</td>
                    <td className="py-2.5 pr-4"><StatusBadge status={r.riskLevel} /></td>
                    <td className="py-2.5 text-xs text-slate-600 dark:text-slate-400">{r.riskFactors[0]}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>
    </div>
  );
}

export function AdminSettingsPage() {
  const aiStatusQuery = useQuery({
    queryKey: ['ai-status'],
    queryFn: async () => unwrap<{ status: string; ai_available: boolean; model_version: string; ai_mode: string }>(
      await api.get('/recognition/ai-status'),
    ),
  });

  const auditQuery = useQuery({
    queryKey: ['audit'],
    queryFn: async () => unwrap<PageResponse<{
      id: number;
      createdAt: string;
      actorEmail: string;
      actorRole: string;
      action: string;
      outcome: string;
      details: string;
    }>>(await api.get('/audit?size=30')),
  });

  return (
    <div className="space-y-6">
      <PageHeader
        title="Institution Settings, Policies & Audit Trail"
        description="Manage campus identity, attendance rules, delegation, retention, service health, and security logs."
        actions={
          <div className="flex items-center gap-2 rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs dark:border-slate-800 dark:bg-slate-900">
            <Activity className={`h-3.5 w-3.5 ${aiStatusQuery.data?.ai_available ? 'text-emerald-600' : 'text-amber-600'}`} />
            <span>
              AI Service: <strong>{aiStatusQuery.data?.status ?? 'checking'}</strong>
              {aiStatusQuery.data?.ai_mode ? ` · ${aiStatusQuery.data.ai_mode}` : ''}
            </span>
          </div>
        }
      />

      <div className="space-y-4">
        <h2 className="text-sm font-semibold">Institution Profile</h2>
        <InstitutionProfileCard />
      </div>

      <div className="space-y-4">
        <h2 className="text-sm font-semibold">Attendance, Check-in &amp; Privacy Policies</h2>
        <AttendancePoliciesCard />
      </div>

      <Card className="overflow-hidden">
        <div className="border-b border-slate-200 px-5 py-3 dark:border-slate-800">
          <h2 className="text-sm font-semibold">Security &amp; Attendance Audit Log</h2>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead className="border-b border-slate-200 bg-slate-50 uppercase text-slate-500 dark:border-slate-800 dark:bg-slate-950">
              <tr>
                <th className="px-4 py-2.5">Time</th>
                <th className="px-4 py-2.5">Actor</th>
                <th className="px-4 py-2.5">Action</th>
                <th className="px-4 py-2.5">Outcome</th>
                <th className="px-4 py-2.5">Details</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
              {(auditQuery.data?.content ?? []).map((a) => (
                <tr key={a.id}>
                  <td className="px-4 py-2.5 tabular-nums text-slate-500">{new Date(a.createdAt).toLocaleString()}</td>
                  <td className="px-4 py-2.5">{a.actorEmail} ({a.actorRole})</td>
                  <td className="px-4 py-2.5 font-medium">{a.action}</td>
                  <td className="px-4 py-2.5"><StatusBadge status={a.outcome === 'SUCCESS' ? 'APPROVED' : 'REJECTED'} /></td>
                  <td className="px-4 py-2.5 text-slate-600 dark:text-slate-400">{a.details}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Card>
    </div>
  );
}
