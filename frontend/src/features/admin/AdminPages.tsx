import React, { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { AreaChart, Area, BarChart, Bar, XAxis, YAxis, Tooltip, ResponsiveContainer } from 'recharts';
import { Users, GraduationCap, Radio, TrendingUp, Upload, Shield, Activity } from 'lucide-react';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import { useAppStore } from '../../store/useAppStore';
import { Button, Card, Input, PageHeader, Select, StatMetric, StatusBadge } from '../../components/ui/Primitives';
import type { DashboardAnalytics, PageResponse, PredictionResult, Role } from '../../types/api';

export function AdminDashboard() {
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
      </Card>
    </div>
  );
}

export function AdminManagePage() {
  const addToast = useAppStore((s) => s.addToast);
  const qc = useQueryClient();

  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [role, setRole] = useState<Role>('STUDENT');
  const [identifierCode, setIdentifierCode] = useState('');
  const [bulkFile, setBulkFile] = useState<File | null>(null);

  const [deptCode, setDeptCode] = useState('');
  const [deptName, setDeptName] = useState('');
  const [secDeptId, setSecDeptId] = useState('');
  const [secName, setSecName] = useState('');
  const [enrollStudentId, setEnrollStudentId] = useState('');
  const [enrollSectionId, setEnrollSectionId] = useState('');

  const [parentId, setParentId] = useState('');
  const [linkStudentId, setLinkStudentId] = useState('');

  const usersQuery = useQuery({
    queryKey: ['admin', 'users'],
    queryFn: async () => unwrap<PageResponse<any>>(await api.get('/users?size=50')),
  });
  const studentsQuery = useQuery({
    queryKey: ['admin', 'students'],
    queryFn: async () => unwrap<PageResponse<any>>(await api.get('/students?size=100')),
  });
  const parentsQuery = useQuery({
    queryKey: ['admin', 'parents'],
    queryFn: async () => unwrap<PageResponse<any>>(await api.get('/parents?size=100')),
  });
  const deptsQuery = useQuery({
    queryKey: ['departments'],
    queryFn: async () => unwrap<Array<{ id: number; code: string; name: string }>>(await api.get('/departments')),
  });
  const sectionsQuery = useQuery({
    queryKey: ['class-sections'],
    queryFn: async () => unwrap<Array<{ id: number; name: string }>>(await api.get('/class-sections')),
  });

  const handleCreateUser = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/users', { fullName, email, password, role, identifierCode });
      addToast({ title: `${role} account created`, variant: 'success' });
      setFullName('');
      setEmail('');
      setPassword('');
      setIdentifierCode('');
      qc.invalidateQueries({ queryKey: ['admin'] });
    } catch (err) {
      addToast({ title: 'Creation failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleBulkImport = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!bulkFile) return;
    try {
      const fd = new FormData();
      fd.append('file', bulkFile);
      const res = unwrap<{ created: number; skipped: number }>(await api.post('/students/bulk-import', fd));
      addToast({ title: 'Import complete', description: `Created: ${res.created}, Skipped: ${res.skipped}`, variant: 'success' });
      setBulkFile(null);
      qc.invalidateQueries({ queryKey: ['admin'] });
    } catch (err) {
      addToast({ title: 'Import failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleCreateDept = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/departments', { code: deptCode, name: deptName });
      addToast({ title: 'Department added', variant: 'success' });
      setDeptCode('');
      setDeptName('');
      qc.invalidateQueries({ queryKey: ['departments'] });
    } catch (err) {
      addToast({ title: 'Error', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleCreateSection = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/class-sections', { departmentId: Number(secDeptId), name: secName, yearOfStudy: 1 });
      addToast({ title: 'Class section created', variant: 'success' });
      setSecName('');
      qc.invalidateQueries({ queryKey: ['class-sections'] });
    } catch (err) {
      addToast({ title: 'Error', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleEnroll = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/students/enroll', { studentId: Number(enrollStudentId), classSectionId: Number(enrollSectionId) });
      addToast({ title: 'Student enrolled in section', variant: 'success' });
      qc.invalidateQueries({ queryKey: ['admin', 'students'] });
    } catch (err) {
      addToast({ title: 'Error', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleLinkParent = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/parents/links', {
        parentId: Number(parentId),
        studentId: Number(linkStudentId),
        relationship: 'GUARDIAN',
        authorized: true,
      });
      addToast({ title: 'Parent linked to student', variant: 'success' });
    } catch (err) {
      addToast({ title: 'Error', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  return (
    <div className="space-y-6">
      <PageHeader title="Campus Directory & Onboarding" description="Manage users, bulk imports, academic sections, and parent authorizations." />

      <div className="grid gap-6 lg:grid-cols-2">
        <Card className="p-5">
          <h2 className="mb-3 text-sm font-semibold">Onboard User Account</h2>
          <form onSubmit={handleCreateUser} className="grid gap-3 sm:grid-cols-2">
            <Input label="Full Name" required value={fullName} onChange={(e) => setFullName(e.target.value)} />
            <Input label="Email" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
            <Input label="Password" type="password" required minLength={8} value={password} onChange={(e) => setPassword(e.target.value)} />
            <Select label="Role" value={role} onChange={(e) => setRole(e.target.value as Role)}>
              <option value="STUDENT">Student</option>
              <option value="TEACHER">Teacher</option>
              <option value="PARENT">Parent</option>
              <option value="ADMIN">Admin</option>
            </Select>
            <Input label="Roll / Employee Code" value={identifierCode} onChange={(e) => setIdentifierCode(e.target.value)} />
            <div className="flex items-end">
              <Button type="submit" className="w-full">Create Account</Button>
            </div>
          </form>

          <form onSubmit={handleBulkImport} className="mt-5 border-t border-slate-200 pt-4 dark:border-slate-800">
            <p className="mb-2 text-xs font-semibold text-slate-600 dark:text-slate-300">
              Bulk Student Import (.csv or .xlsx: FullName, Email, RollNo, SectionName)
            </p>
            <div className="flex gap-2">
              <input
                type="file"
                accept=".csv,.xlsx"
                onChange={(e) => setBulkFile(e.target.files?.[0] || null)}
                className="flex-1 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs dark:border-slate-700"
              />
              <Button type="submit" size="sm" disabled={!bulkFile}>
                <Upload className="h-3.5 w-3.5" /> Import
              </Button>
            </div>
          </form>
        </Card>

        <Card className="space-y-4 p-5">
          <h2 className="text-sm font-semibold">Academic Structure &amp; Enrollments</h2>
          <form onSubmit={handleCreateDept} className="grid gap-2 sm:grid-cols-3">
            <Input placeholder="Code (e.g. IT)" required value={deptCode} onChange={(e) => setDeptCode(e.target.value)} />
            <Input placeholder="Department Name" required value={deptName} onChange={(e) => setDeptName(e.target.value)} />
            <Button type="submit" size="sm">Add Dept</Button>
          </form>
          <form onSubmit={handleCreateSection} className="grid gap-2 sm:grid-cols-3">
            <Select required value={secDeptId} onChange={(e) => setSecDeptId(e.target.value)}>
              <option value="">Department</option>
              {(deptsQuery.data ?? []).map((d) => <option key={d.id} value={d.id}>{d.code}</option>)}
            </Select>
            <Input placeholder="Section (e.g. CSE-3B)" required value={secName} onChange={(e) => setSecName(e.target.value)} />
            <Button type="submit" size="sm">Add Section</Button>
          </form>
          <form onSubmit={handleEnroll} className="grid gap-2 sm:grid-cols-3">
            <Select required value={enrollStudentId} onChange={(e) => setEnrollStudentId(e.target.value)}>
              <option value="">Select Student</option>
              {(studentsQuery.data?.content ?? []).map((s: any) => (
                <option key={s.id} value={s.id}>{s.rollNumber} — {s.fullName}</option>
              ))}
            </Select>
            <Select required value={enrollSectionId} onChange={(e) => setEnrollSectionId(e.target.value)}>
              <option value="">Select Section</option>
              {(sectionsQuery.data ?? []).map((sec) => <option key={sec.id} value={sec.id}>{sec.name}</option>)}
            </Select>
            <Button type="submit" size="sm">Enroll Student</Button>
          </form>
          <form onSubmit={handleLinkParent} className="grid gap-2 sm:grid-cols-3">
            <Select required value={parentId} onChange={(e) => setParentId(e.target.value)}>
              <option value="">Select Parent</option>
              {(parentsQuery.data?.content ?? []).map((p: any) => (
                <option key={p.id} value={p.id}>{p.fullName}</option>
              ))}
            </Select>
            <Select required value={linkStudentId} onChange={(e) => setLinkStudentId(e.target.value)}>
              <option value="">Select Student</option>
              {(studentsQuery.data?.content ?? []).map((s: any) => (
                <option key={s.id} value={s.id}>{s.fullName}</option>
              ))}
            </Select>
            <Button type="submit" size="sm">Link Parent</Button>
          </form>
        </Card>
      </div>

      <Card className="overflow-hidden">
        <div className="border-b border-slate-200 px-5 py-3 dark:border-slate-800">
          <h2 className="text-sm font-semibold">Institution Directory</h2>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase text-slate-500 dark:border-slate-800 dark:bg-slate-950">
              <tr>
                <th className="px-4 py-2.5">Name</th>
                <th className="px-4 py-2.5">Email</th>
                <th className="px-4 py-2.5">Role</th>
                <th className="px-4 py-2.5">Status</th>
                <th className="px-4 py-2.5 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
              {(usersQuery.data?.content ?? []).map((u: any) => (
                <tr key={u.id}>
                  <td className="px-4 py-2.5 font-medium">{u.fullName}</td>
                  <td className="px-4 py-2.5 text-xs text-slate-500">{u.email}</td>
                  <td className="px-4 py-2.5 text-xs font-medium">{u.role}</td>
                  <td className="px-4 py-2.5">
                    <StatusBadge status={u.locked ? 'CANCELLED' : u.enabled ? 'OPEN' : 'CLOSED'} />
                  </td>
                  <td className="px-4 py-2.5 text-right">
                    {u.locked && (
                      <Button
                        size="sm"
                        variant="outline"
                        onClick={async () => {
                          await api.post(`/users/${u.id}/unlock`);
                          qc.invalidateQueries({ queryKey: ['admin', 'users'] });
                        }}
                      >
                        Unlock
                      </Button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Card>
    </div>
  );
}

export function AdminSettingsPage() {
  const addToast = useAppStore((s) => s.addToast);
  const qc = useQueryClient();

  const settingsQuery = useQuery({
    queryKey: ['settings'],
    queryFn: async () => unwrap<any>(await api.get('/settings')),
  });

  const auditQuery = useQuery({
    queryKey: ['audit'],
    queryFn: async () => unwrap<PageResponse<any>>(await api.get('/audit?size=30')),
  });

  const [form, setForm] = useState<any>(null);
  const active = form ?? settingsQuery.data;

  const saveSettings = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.put('/settings', active);
      addToast({ title: 'Institution policies saved', variant: 'success' });
      qc.invalidateQueries({ queryKey: ['settings'] });
    } catch (err) {
      addToast({ title: 'Save failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  return (
    <div className="space-y-6">
      <PageHeader title="Institution Policies & Audit Trail" description="Configure attendance thresholds, QR rotation, data retention, and inspect security logs." />

      {active && (
        <Card className="p-5">
          <div className="mb-4 flex items-center gap-2">
            <Shield className="h-4 w-4 text-brand-600" />
            <h2 className="text-sm font-semibold">Attendance &amp; Privacy Policies</h2>
          </div>
          <form onSubmit={saveSettings} className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <Input
              label="Required Attendance (%)"
              type="number"
              value={active.requiredAttendancePercentage}
              onChange={(e) => setForm({ ...active, requiredAttendancePercentage: Number(e.target.value) })}
            />
            <Input
              label="Late Window (minutes)"
              type="number"
              value={active.lateWindowMinutes}
              onChange={(e) => setForm({ ...active, lateWindowMinutes: Number(e.target.value) })}
            />
            <Input
              label="QR Rotation (seconds)"
              type="number"
              value={active.qrRotationSeconds}
              onChange={(e) => setForm({ ...active, qrRotationSeconds: Number(e.target.value) })}
            />
            <Input
              label="Biometric Retention (days)"
              type="number"
              value={active.biometricRetentionDays}
              onChange={(e) => setForm({ ...active, biometricRetentionDays: Number(e.target.value) })}
            />
            <label className="flex items-center gap-2 text-xs font-medium">
              <input
                type="checkbox"
                checked={active.lateCountsAsPresent}
                onChange={(e) => setForm({ ...active, lateCountsAsPresent: e.target.checked })}
                className="h-4 w-4 accent-brand-600"
              />
              Late counts toward attended
            </label>
            <label className="flex items-center gap-2 text-xs font-medium">
              <input
                type="checkbox"
                checked={active.excusedCountsAsPresent}
                onChange={(e) => setForm({ ...active, excusedCountsAsPresent: e.target.checked })}
                className="h-4 w-4 accent-brand-600"
              />
              Excused counts toward attended
            </label>
            <div className="flex items-end sm:col-span-2">
              <Button type="submit">Save Policies</Button>
            </div>
          </form>
        </Card>
      )}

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
              {(auditQuery.data?.content ?? []).map((a: any) => (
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
