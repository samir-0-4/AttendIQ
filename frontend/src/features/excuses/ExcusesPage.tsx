import React, { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { FileText, Upload, Download, AlertTriangle } from 'lucide-react';
import { useAuth } from '../../hooks/useAuth';
import { api, apiUrl, extractErrorMessage, unwrap } from '../../services/api';
import { useAppStore } from '../../store/useAppStore';
import { Button, Card, EmptyState, Input, PageHeader, Select, StatusBadge } from '../../components/ui/Primitives';
import type { ExcuseRequest, LectureSession, PageResponse } from '../../types/api';

export function ExcusesPage() {
  const { user } = useAuth();
  const addToast = useAppStore((s) => s.addToast);
  const qc = useQueryClient();
  const isStudent = user?.role === 'STUDENT';

  const [lectureSessionId, setLectureSessionId] = useState('');
  const [startDate, setStartDate] = useState(() => new Date().toISOString().slice(0, 10));
  const [endDate, setEndDate] = useState(() => new Date().toISOString().slice(0, 10));
  const [category, setCategory] = useState<ExcuseRequest['category']>('MEDICAL');
  const [explanation, setExplanation] = useState('');
  const [file, setFile] = useState<File | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const [selected, setSelected] = useState<ExcuseRequest | null>(null);
  const [reviewComment, setReviewComment] = useState('');
  const [clarificationText, setClarificationText] = useState('');

  const excusesQuery = useQuery({
    queryKey: ['excuses', user?.role],
    queryFn: async () => {
      if (isStudent) {
        return unwrap<ExcuseRequest[]>(await api.get('/excuses/my'));
      }
      const paged = unwrap<PageResponse<ExcuseRequest>>(await api.get('/excuses?size=50'));
      return paged.content;
    },
    enabled: !!user,
  });

  const sessionsQuery = useQuery({
    queryKey: ['lecture-sessions', 'excuses-form'],
    queryFn: async () => unwrap<LectureSession[]>(await api.get('/lecture-sessions')),
    enabled: isStudent,
  });

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    try {
      const fd = new FormData();
      if (lectureSessionId) fd.append('lectureSessionId', lectureSessionId);
      fd.append('startDate', startDate);
      fd.append('endDate', endDate);
      fd.append('category', category);
      fd.append('explanation', explanation);
      if (file) fd.append('document', file);
      await api.post('/excuses', fd);
      addToast({ title: 'Excuse request submitted', description: 'OCR analysis attached for faculty review.', variant: 'success' });
      setLectureSessionId('');
      setExplanation('');
      setFile(null);
      qc.invalidateQueries({ queryKey: ['excuses'] });
    } catch (err) {
      addToast({ title: 'Submission failed', description: extractErrorMessage(err), variant: 'error' });
    } finally {
      setSubmitting(false);
    }
  };

  const handleWithdraw = async (excuseId: number) => {
    if (!window.confirm('Withdraw this excuse request?')) return;
    try {
      await api.post(`/excuses/${excuseId}/withdraw`);
      addToast({ title: 'Excuse request withdrawn', variant: 'info' });
      setSelected(null);
      qc.invalidateQueries({ queryKey: ['excuses'] });
    } catch (err) {
      addToast({ title: 'Withdraw failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleReview = async (status: ExcuseRequest['status']) => {
    if (!selected) return;
    try {
      await api.post(`/excuses/${selected.id}/review`, { status, comment: reviewComment });
      addToast({ title: `Marked as ${status}`, variant: 'success' });
      setSelected(null);
      setReviewComment('');
      qc.invalidateQueries({ queryKey: ['excuses'] });
    } catch (err) {
      addToast({ title: 'Review failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleClarify = async (excuseId: number) => {
    try {
      await api.post(`/excuses/${excuseId}/clarify`, { clarification: clarificationText });
      addToast({ title: 'Clarification sent', variant: 'success' });
      setClarificationText('');
      setSelected(null);
      qc.invalidateQueries({ queryKey: ['excuses'] });
    } catch (err) {
      addToast({ title: 'Failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  return (
    <div>
      <PageHeader
        title="Excuse Letter Management"
        description={
          isStudent
            ? 'Submit absence documentation with automated OCR extraction and track faculty review.'
            : 'Review student excuse letters, OCR document insights, and approve excused absences.'
        }
      />

      {isStudent && (
        <Card className="mb-6 p-5">
          <h2 className="mb-4 text-sm font-semibold">Submit Absence Excuse Request</h2>
          <form onSubmit={handleSubmit} className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <Select label="Affected Lecture (Optional)" value={lectureSessionId} onChange={(e) => setLectureSessionId(e.target.value)}>
              <option value="">Date Range Only</option>
              {(sessionsQuery.data ?? []).filter((s) => s.status !== 'CANCELLED').map((s) => (
                <option key={s.id} value={s.id}>{s.sessionDate} {s.startTime.slice(0, 5)} · {s.subjectCode}</option>
              ))}
            </Select>
            <Input label="Start Date" type="date" required value={startDate} onChange={(e) => setStartDate(e.target.value)} />
            <Input label="End Date" type="date" required value={endDate} onChange={(e) => setEndDate(e.target.value)} />
            <Select label="Category" value={category} onChange={(e) => setCategory(e.target.value as ExcuseRequest['category'])}>
              <option value="MEDICAL">Medical</option>
              <option value="FAMILY">Family</option>
              <option value="PERSONAL">Personal</option>
              <option value="OFFICIAL_EVENT">Official Event</option>
              <option value="EMERGENCY">Emergency</option>
              <option value="OTHER">Other</option>
            </Select>
            <label className="block text-sm">
              <span className="mb-1.5 block font-medium text-slate-700 dark:text-slate-300">
                Supporting Document (JPG/PNG/PDF)
              </span>
              <input
                type="file"
                accept=".jpg,.jpeg,.png,.pdf"
                onChange={(e) => setFile(e.target.files?.[0] || null)}
                className="w-full rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs dark:border-slate-700 dark:bg-slate-950"
              />
            </label>
            <label className="block text-sm sm:col-span-2 lg:col-span-3">
              <span className="mb-1.5 block font-medium text-slate-700 dark:text-slate-300">Explanation</span>
              <input
                required
                value={explanation}
                onChange={(e) => setExplanation(e.target.value)}
                placeholder="Describe the reason for your absence..."
                className="w-full rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm dark:border-slate-700 dark:bg-slate-950"
              />
            </label>
            <div className="flex items-end">
              <Button type="submit" className="w-full" disabled={submitting}>
                <Upload className="h-4 w-4" /> {submitting ? 'Submitting...' : 'Submit Request'}
              </Button>
            </div>
          </form>
        </Card>
      )}

      <Card className="overflow-hidden">
        {excusesQuery.data && excusesQuery.data.length > 0 ? (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase text-slate-500 dark:border-slate-800 dark:bg-slate-950">
                <tr>
                  {!isStudent && <th className="px-4 py-3">Student</th>}
                  <th className="px-4 py-3">Dates</th>
                  <th className="px-4 py-3">Category</th>
                  <th className="px-4 py-3">Flags</th>
                  <th className="px-4 py-3">Status</th>
                  <th className="px-4 py-3 text-right">Details</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
                {excusesQuery.data.map((ex) => (
                  <tr key={ex.id} className="hover:bg-slate-50/70 dark:hover:bg-slate-800/30">
                    {!isStudent && (
                      <td className="px-4 py-3">
                        <div className="font-medium">{ex.studentName}</div>
                        <div className="text-xs text-slate-500">{ex.rollNumber}</div>
                      </td>
                    )}
                    <td className="px-4 py-3 tabular-nums text-xs">
                      {ex.startDate} → {ex.endDate}
                    </td>
                    <td className="px-4 py-3 text-xs font-medium">{ex.category.replace('_', ' ')}</td>
                    <td className="px-4 py-3 text-xs">
                      {ex.ocr?.duplicateHashMatch && (
                        <span className="mr-1 inline-flex items-center gap-1 rounded bg-red-50 px-1.5 py-0.5 text-red-700 dark:bg-red-950/50 dark:text-red-300">
                          <AlertTriangle className="h-3 w-3" /> Duplicate Doc
                        </span>
                      )}
                      {ex.ocr?.dateInconsistencyFlag && (
                        <span className="inline-flex items-center gap-1 rounded bg-amber-50 px-1.5 py-0.5 text-amber-700 dark:bg-amber-950/50 dark:text-amber-300">
                          <AlertTriangle className="h-3 w-3" /> Date Check
                        </span>
                      )}
                    </td>
                    <td className="px-4 py-3"><StatusBadge status={ex.status} /></td>
                    <td className="px-4 py-3 text-right">
                      <Button size="sm" variant="outline" onClick={() => setSelected(ex)}>
                        <FileText className="h-3.5 w-3.5" /> Inspect
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState title="No excuse requests" description="Submitted requests and document reviews appear here." />
        )}
      </Card>

      {selected && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4">
          <Card className="max-h-[90vh] w-full max-w-2xl overflow-y-auto p-6">
            <div className="flex items-start justify-between">
              <div>
                <h2 className="text-base font-semibold">Excuse Request #{selected.id}</h2>
                <p className="text-xs text-slate-500">
                  {selected.studentName} ({selected.rollNumber}) · {selected.startDate} to {selected.endDate}
                </p>
              </div>
              <StatusBadge status={selected.status} />
            </div>

            <div className="mt-4 space-y-3 text-sm">
              <div>
                <p className="text-xs font-medium text-slate-500">Student Explanation</p>
                <p className="mt-1 rounded-lg border border-slate-200 p-3 dark:border-slate-800">{selected.explanation}</p>
              </div>

              {selected.teacherComment && (
                <div>
                  <p className="text-xs font-medium text-slate-500">Faculty Comment</p>
                  <p className="mt-1 rounded-lg border border-slate-200 bg-slate-50 p-3 dark:border-slate-800 dark:bg-slate-950">
                    {selected.teacherComment}
                  </p>
                </div>
              )}

              {selected.ocr && (
                <div className="rounded-lg border border-slate-200 bg-slate-50 p-3.5 dark:border-slate-800 dark:bg-slate-950">
                  <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                    OCR &amp; Heuristic Analysis (Advisory Only — Does Not Verify Authenticity)
                  </p>
                  <p className="mt-1 text-xs"><strong>Suggested Category:</strong> {selected.ocr.suggestedCategory}</p>
                  <p className="mt-1 text-xs"><strong>Extracted Dates:</strong> {selected.ocr.extractedDates || 'None'}</p>
                  <p className="mt-1 text-xs"><strong>Flags:</strong> {selected.ocr.missingInfoFlags || 'None'}</p>
                  <p className="mt-2 max-h-32 overflow-y-auto whitespace-pre-wrap rounded border border-slate-200 bg-white p-2 font-mono text-[11px] dark:border-slate-800 dark:bg-slate-900">
                    {selected.ocr.extractedText || 'No text extracted.'}
                  </p>
                </div>
              )}

              {selected.attachmentId && (
                <a
                  href={apiUrl(`/attachments/${selected.attachmentId}/download`)}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex items-center gap-1.5 text-xs font-medium text-brand-600 hover:underline"
                >
                  <Download className="h-3.5 w-3.5" /> Download Original Attachment ({selected.attachmentName})
                </a>
              )}

              {isStudent && (selected.status === 'PENDING' || selected.status === 'CLARIFICATION_REQUIRED' || selected.status === 'ON_HOLD') && (
                <div className="flex flex-wrap gap-2 border-t border-slate-200 pt-3 dark:border-slate-800">
                  <Button size="sm" variant="outline" onClick={() => handleWithdraw(selected.id)}>
                    Withdraw Request
                  </Button>
                </div>
              )}

              {isStudent && selected.status === 'CLARIFICATION_REQUIRED' && (
                <div className="space-y-2 border-t border-slate-200 pt-3 dark:border-slate-800">
                  <Input
                    label="Respond to Clarification Request"
                    value={clarificationText}
                    onChange={(e) => setClarificationText(e.target.value)}
                    placeholder="Provide additional details..."
                  />
                  <Button size="sm" onClick={() => handleClarify(selected.id)}>Send Clarification</Button>
                </div>
              )}

              {!isStudent && (
                <div className="space-y-3 border-t border-slate-200 pt-3 dark:border-slate-800">
                  <Input
                    label="Review Comment"
                    value={reviewComment}
                    onChange={(e) => setReviewComment(e.target.value)}
                    placeholder="Optional feedback for student..."
                  />
                  <div className="flex flex-wrap gap-2">
                    <Button size="sm" onClick={() => handleReview('APPROVED')}>Approve &amp; Mark Excused</Button>
                    <Button size="sm" variant="danger" onClick={() => handleReview('REJECTED')}>Reject</Button>
                    <Button size="sm" variant="secondary" onClick={() => handleReview('ON_HOLD')}>Hold</Button>
                    <Button size="sm" variant="outline" onClick={() => handleReview('CLARIFICATION_REQUIRED')}>
                      Request Clarification
                    </Button>
                  </div>
                </div>
              )}
            </div>

            <div className="mt-5 flex justify-end">
              <Button variant="ghost" onClick={() => setSelected(null)}>Close</Button>
            </div>
          </Card>
        </div>
      )}
    </div>
  );
}
