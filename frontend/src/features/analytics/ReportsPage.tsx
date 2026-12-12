import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Download } from 'lucide-react';
import { api, unwrap } from '../../services/api';
import { Button, Card, EmptyState, Input, PageHeader, Select, StatusBadge } from '../../components/ui/Primitives';
import type { AttendanceStatus, PageResponse } from '../../types/api';

interface ReportRow {
  recordId: number;
  sessionDate: string;
  studentName: string;
  rollNumber: string;
  departmentName: string;
  classSectionName: string;
  subjectCode: string;
  subjectName: string;
  teacherName: string;
  status: AttendanceStatus;
  method: string;
}

export function ReportsPage() {
  const [from, setFrom] = useState(() => {
    const d = new Date();
    d.setDate(d.getDate() - 30);
    return d.toISOString().slice(0, 10);
  });
  const [to, setTo] = useState(() => new Date().toISOString().slice(0, 10));
  const [status, setStatus] = useState('');
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);

  const reportQuery = useQuery({
    queryKey: ['reports', from, to, status, search, page],
    queryFn: async () => {
      const params = new URLSearchParams({ from, to, page: String(page), size: '20' });
      if (status) params.set('status', status);
      if (search.trim()) params.set('search', search.trim());
      return unwrap<PageResponse<ReportRow>>(await api.get(`/reports/attendance?${params.toString()}`));
    },
  });

  const exportUrl = (format: 'csv' | 'xlsx' | 'pdf') => {
    const params = new URLSearchParams({ format, from, to });
    if (status) params.set('status', status);
    if (search.trim()) params.set('search', search.trim());
    return `/api/v1/reports/attendance/export?${params.toString()}`;
  };

  return (
    <div>
      <PageHeader
        title="Attendance Reports & Exports"
        description="Filter verified lecture attendance records and export formula-safe CSV, Excel, or PDF reports."
        actions={
          <div className="flex flex-wrap gap-2">
            <a href={exportUrl('csv')} className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs font-medium hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900">
              <Download className="h-3.5 w-3.5" /> CSV
            </a>
            <a href={exportUrl('xlsx')} className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs font-medium hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900">
              <Download className="h-3.5 w-3.5" /> Excel (.xlsx)
            </a>
            <a href={exportUrl('pdf')} className="inline-flex items-center gap-1.5 rounded-lg bg-brand-600 px-3 py-2 text-xs font-medium text-white hover:bg-brand-700">
              <Download className="h-3.5 w-3.5" /> PDF
            </a>
          </div>
        }
      />

      <Card className="mb-5 p-4">
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <Input label="From Date" type="date" value={from} onChange={(e) => { setFrom(e.target.value); setPage(0); }} />
          <Input label="To Date" type="date" value={to} onChange={(e) => { setTo(e.target.value); setPage(0); }} />
          <Select label="Status" value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
            <option value="">All Statuses</option>
            <option value="PRESENT">Present</option>
            <option value="LATE">Late</option>
            <option value="EXCUSED">Excused</option>
            <option value="ABSENT">Absent</option>
          </Select>
          <Input label="Search" placeholder="Student, roll, or subject..." value={search} onChange={(e) => { setSearch(e.target.value); setPage(0); }} />
        </div>
      </Card>

      <Card className="overflow-hidden">
        {reportQuery.data && reportQuery.data.content.length > 0 ? (
          <>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase text-slate-500 dark:border-slate-800 dark:bg-slate-950">
                  <tr>
                    <th className="px-4 py-3">Date</th>
                    <th className="px-4 py-3">Student</th>
                    <th className="px-4 py-3">Section</th>
                    <th className="px-4 py-3">Subject</th>
                    <th className="px-4 py-3">Status</th>
                    <th className="px-4 py-3">Method</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
                  {reportQuery.data.content.map((r) => (
                    <tr key={r.recordId} className="hover:bg-slate-50/70 dark:hover:bg-slate-800/30">
                      <td className="px-4 py-3 tabular-nums text-xs">{r.sessionDate}</td>
                      <td className="px-4 py-3">
                        <div className="font-medium">{r.studentName}</div>
                        <div className="text-xs text-slate-500">{r.rollNumber}</div>
                      </td>
                      <td className="px-4 py-3 text-xs">{r.classSectionName}</td>
                      <td className="px-4 py-3 text-xs">{r.subjectCode} · {r.subjectName}</td>
                      <td className="px-4 py-3"><StatusBadge status={r.status} /></td>
                      <td className="px-4 py-3 text-xs text-slate-500">{r.method.replace(/_/g, ' ')}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div className="flex items-center justify-between border-t border-slate-200 px-4 py-3 text-xs text-slate-500 dark:border-slate-800">
              <span>
                Page {reportQuery.data.page + 1} of {Math.max(1, reportQuery.data.totalPages)} ({reportQuery.data.totalElements} records)
              </span>
              <div className="flex gap-2">
                <Button size="sm" variant="outline" disabled={page === 0} onClick={() => setPage((p) => p - 1)}>
                  Previous
                </Button>
                <Button size="sm" variant="outline" disabled={reportQuery.data.last} onClick={() => setPage((p) => p + 1)}>
                  Next
                </Button>
              </div>
            </div>
          </>
        ) : (
          <EmptyState title="No matching records" description="Adjust date range or filters to inspect attendance records." />
        )}
      </Card>
    </div>
  );
}
