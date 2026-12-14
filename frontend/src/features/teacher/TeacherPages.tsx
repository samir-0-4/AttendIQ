import React, { useEffect, useRef, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { QRCodeSVG } from 'qrcode.react';
import {
  Camera,
  CheckCircle2,
  FileSpreadsheet,
  Play,
  QrCode,
  RefreshCw,
  Square,
  Users,
  WifiOff,
} from 'lucide-react';
import { Link } from 'react-router-dom';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import { useAppStore } from '../../store/useAppStore';
import { Button, Card, EmptyState, Input, PageHeader, Select, StatMetric, StatusBadge } from '../../components/ui/Primitives';
import { SessionStatusDialog } from '../timetable/SessionStatusDialog';
import type { AttendanceRecord, AttendanceStatus, CorrectionItem, ExcuseRequest, LectureSession, PageResponse, PredictionResult } from '../../types/api';

export function TeacherDashboard() {
  const sessionsQuery = useQuery({
    queryKey: ['lecture-sessions'],
    queryFn: async () => unwrap<LectureSession[]>(await api.get('/lecture-sessions')),
  });

  const riskQuery = useQuery({
    queryKey: ['teacher', 'risk-radar'],
    queryFn: async () => unwrap<PredictionResult[]>(await api.get('/predictions/risk-radar')),
  });

  const correctionsQuery = useQuery({
    queryKey: ['corrections'],
    queryFn: async () => unwrap<CorrectionItem[]>(await api.get('/attendance/corrections')),
  });

  const excusesQuery = useQuery({
    queryKey: ['excuses', 'teacher-pending'],
    queryFn: async () => unwrap<PageResponse<ExcuseRequest>>(await api.get('/excuses?status=PENDING&size=5')),
  });

  const subjectsQuery = useQuery({
    queryKey: ['teacher', 'subjects'],
    queryFn: async () => unwrap<Array<{ id: number; code: string; name: string }>>(await api.get('/subjects')),
  });

  const sectionsQuery = useQuery({
    queryKey: ['teacher', 'sections'],
    queryFn: async () => unwrap<Array<{ id: number; name: string }>>(await api.get('/class-sections')),
  });

  const todayStr = new Date().toISOString().slice(0, 10);
  const todaySessions = (sessionsQuery.data ?? []).filter((s) => s.sessionDate === todayStr);
  const openSessions = (sessionsQuery.data ?? []).filter((s) => s.status === 'OPEN');
  const pendingCorr = (correctionsQuery.data ?? []).filter((c) => c.status === 'PENDING');
  const pendingExcuses = excusesQuery.data?.totalElements ?? 0;
  const atRisk = (riskQuery.data ?? []).filter((r) => r.riskScore >= 45);

  return (
    <div className="space-y-6">
      <PageHeader
        title="Faculty Teaching Console"
        description="Manage today's lectures, launch QR or AI attendance, and review student risk."
        actions={
          <div className="flex flex-wrap gap-2">
            <Link to="/excuses">
              <Button variant="outline">Review Excuses ({pendingExcuses})</Button>
            </Link>
            <Link to="/teacher/attendance">
              <Button>Take Attendance</Button>
            </Link>
          </div>
        }
      />

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
        <StatMetric label="Today's Lectures" value={todaySessions.length} icon={<Users className="h-4 w-4" />} />
        <StatMetric label="Open Sessions" value={openSessions.length} tone="brand" icon={<Play className="h-4 w-4" />} />
        <StatMetric label="Pending Excuses" value={pendingExcuses} tone={pendingExcuses ? 'warning' : 'neutral'} />
        <StatMetric label="Pending Corrections" value={pendingCorr.length} tone={pendingCorr.length ? 'warning' : 'neutral'} />
        <StatMetric label="At-Risk Students" value={atRisk.length} tone={atRisk.length ? 'danger' : 'success'} />
      </div>

      {((subjectsQuery.data?.length ?? 0) > 0 || (sectionsQuery.data?.length ?? 0) > 0) && (
        <Card className="p-4">
          <div className="flex flex-wrap items-center gap-x-6 gap-y-2 text-xs text-slate-600 dark:text-slate-300">
            <span>
              <strong>Assigned Subjects:</strong>{' '}
              {(subjectsQuery.data ?? []).map((s) => `${s.code} (${s.name})`).join(', ') || 'None'}
            </span>
            <span>
              <strong>Assigned Sections:</strong>{' '}
              {(sectionsQuery.data ?? []).map((sec) => sec.name).join(', ') || 'None'}
            </span>
          </div>
        </Card>
      )}

      <div className="grid gap-6 lg:grid-cols-2">
        <Card className="p-5">
          <h2 className="mb-3 text-sm font-semibold">Today &amp; Upcoming Lectures</h2>
          <div className="space-y-2.5">
            {(sessionsQuery.data ?? []).slice(0, 6).map((s) => (
              <div key={s.id} className="flex items-center justify-between rounded-lg border border-slate-200 p-3 text-sm dark:border-slate-800">
                <div>
                  <p className="font-medium">{s.subjectCode} · {s.subjectName}</p>
                  <p className="text-xs text-slate-500 tabular-nums">
                    {s.sessionDate} · {s.startTime.slice(0, 5)}–{s.endTime.slice(0, 5)} · {s.classSectionName}
                  </p>
                </div>
                <div className="flex items-center gap-2">
                  <StatusBadge status={s.status} />
                  <Link to={`/teacher/attendance?sessionId=${s.id}`}>
                    <Button size="sm" variant="outline">Manage</Button>
                  </Link>
                </div>
              </div>
            ))}
            {(!sessionsQuery.data || sessionsQuery.data.length === 0) && (
              <EmptyState title="No lectures scheduled" description="Generate lecture sessions in Timetable & Sessions." />
            )}
          </div>
        </Card>

        <Card className="p-5">
          <h2 className="mb-3 text-sm font-semibold">Assigned Students Risk Radar</h2>
          <div className="space-y-2">
            {(riskQuery.data ?? []).slice(0, 6).map((r) => (
              <div key={r.studentId} className="flex items-center justify-between rounded-lg border border-slate-200 p-3 text-xs dark:border-slate-800">
                <div>
                  <p className="font-medium text-slate-900 dark:text-slate-100">
                    {r.studentName} ({r.rollNumber})
                  </p>
                  <p className="text-slate-500">{r.riskFactors[0]}</p>
                </div>
                <div className="flex items-center gap-2.5">
                  <span className="font-semibold tabular-nums">{r.currentPercentage.toFixed(1)}%</span>
                  <StatusBadge status={r.riskLevel} />
                </div>
              </div>
            ))}
          </div>
        </Card>
      </div>
    </div>
  );
}

interface ClassroomDetectionPreview {
  lectureSessionId: number;
  previewToken: string;
  totalFacesDetected: number;
  matchedCount: number;
  unknownFacesCount: number;
  modelVersion: string;
  aiMode: string;
  detections: Array<{
    studentId: number | null;
    studentName: string;
    rollNumber: string | null;
    confidence: number;
    boundingBox: number[];
    matched: boolean;
  }>;
}

type MarkableStatus = Exclude<AttendanceStatus, 'NOT_MARKED'>;
type AttendanceMode = 'manual' | 'qr' | 'excel' | 'photo' | 'corrections';
interface ExcelRow { rowNumber: number; identifier: string; studentName: string | null; status: string | null; error: string | null }
interface ExcelPreview { rows: ExcelRow[]; validCount: number; invalidCount: number }

export function TeacherAttendancePage() {
  const addToast = useAppStore((s) => s.addToast);
  const { offlineDrafts, queueOfflineDraft, removeOfflineDraft } = useAppStore();
  const qc = useQueryClient();

  const [selectedSessionId, setSelectedSessionId] = useState<number | null>(null);
  const [mode, setMode] = useState<AttendanceMode>('manual');
  const [draftStatuses, setDraftStatuses] = useState<Record<number, MarkableStatus>>({});
  const [rosterSearch, setRosterSearch] = useState('');
  const [saving, setSaving] = useState(false);
  const [closeSession, setCloseSession] = useState(false);
  const [reviewReasons, setReviewReasons] = useState<Record<number, string>>({});

  // QR state
  const [qrData, setQrData] = useState<{ token: string; expiresAt: string; rotationSeconds: number } | null>(null);
  const [qrCountdown, setQrCountdown] = useState(0);
  const [qrGenerating, setQrGenerating] = useState(false);

  // Excel state
  const [excelFile, setExcelFile] = useState<File | null>(null);
  const [excelPreview, setExcelPreview] = useState<ExcelPreview | null>(null);
  const [excelBusy, setExcelBusy] = useState(false);

  // Classroom Photo AI state
  const [photoPreviewUrl, setPhotoPreviewUrl] = useState<string | null>(null);
  const [photoPreviewResult, setPhotoPreviewResult] = useState<ClassroomDetectionPreview | null>(null);
  const [selectedMatchedIds, setSelectedMatchedIds] = useState<number[]>([]);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  const videoRef = useRef<HTMLVideoElement | null>(null);
  const [camActive, setCamActive] = useState(false);
  const streamRef = useRef<MediaStream | null>(null);
  const [photoBusy, setPhotoBusy] = useState(false);

  const sessionsQuery = useQuery({
    queryKey: ['lecture-sessions'],
    queryFn: async () => unwrap<LectureSession[]>(await api.get('/lecture-sessions')),
  });

  const activeSession = (sessionsQuery.data ?? []).find((s) => s.id === selectedSessionId)
    ?? (sessionsQuery.data ?? []).find((s) => s.status === 'OPEN')
    ?? sessionsQuery.data?.[0]
    ?? null;

  const rosterQuery = useQuery({
    queryKey: ['attendance', 'session', activeSession?.id],
    queryFn: async () => unwrap<AttendanceRecord[]>(await api.get(`/attendance/session/${activeSession!.id}`)),
    enabled: !!activeSession,
  });

  const correctionsQuery = useQuery({
    queryKey: ['corrections'],
    queryFn: async () => unwrap<CorrectionItem[]>(await api.get('/attendance/corrections')),
  });

  const sessionId = activeSession?.id;
  const isOpen = activeSession?.status === 'OPEN';
  const visibleRoster = (rosterQuery.data ?? []).filter((record) =>
    `${record.studentName} ${record.rollNumber}`.toLowerCase().includes(rosterSearch.trim().toLowerCase()),
  );
  const unmarkedCount = (rosterQuery.data ?? []).filter((record) => record.status === 'NOT_MARKED').length;

  useEffect(() => {
    setDraftStatuses({});
    setQrData(null);
    setExcelFile(null);
    setExcelPreview(null);
    setPhotoPreviewUrl(null);
    setPhotoPreviewResult(null);
    setSelectedMatchedIds([]);
  }, [sessionId]);

  useEffect(() => () => {
    if (photoPreviewUrl) URL.revokeObjectURL(photoPreviewUrl);
  }, [photoPreviewUrl]);

  useEffect(() => {
    if (mode !== 'photo' || !isOpen) {
      streamRef.current?.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
      setCamActive(false);
    }
    return () => {
      streamRef.current?.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    };
  }, [mode, sessionId, isOpen]);

  useEffect(() => {
    if (!qrData || !isOpen || mode !== 'qr') return;
    const timer = window.setInterval(() => {
      const seconds = Math.max(0, Math.ceil((new Date(qrData.expiresAt).getTime() - Date.now()) / 1000));
      setQrCountdown(seconds);
    }, 400);
    return () => window.clearInterval(timer);
  }, [qrData, mode, isOpen]);

  useEffect(() => {
    if (!qrData || !isOpen || mode !== 'qr' || qrCountdown > 0 || qrGenerating || !sessionId) return;
    void generateQrChallenge();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [qrData, isOpen, mode, qrCountdown, qrGenerating, sessionId]);

  // Draw bounding boxes when photoPreviewResult updates
  useEffect(() => {
    if (!photoPreviewUrl || !photoPreviewResult || !canvasRef.current) return;
    const img = new Image();
    img.onload = () => {
      const canvas = canvasRef.current;
      if (!canvas) return;
      canvas.width = img.width;
      canvas.height = img.height;
      const ctx = canvas.getContext('2d');
      if (!ctx) return;
      ctx.drawImage(img, 0, 0);
      photoPreviewResult.detections.forEach((det) => {
        if (det.boundingBox.length !== 4) return;
        const [x, y, w, h] = det.boundingBox;
        ctx.strokeStyle = det.matched ? '#059669' : '#DC2626';
        ctx.lineWidth = Math.max(2, Math.round(img.width / 250));
        ctx.strokeRect(x, y, w, h);
        const label = det.matched
          ? `${det.studentName} (${(det.confidence * 100).toFixed(0)}%)`
          : 'Unknown';
        ctx.fillStyle = det.matched ? '#059669' : '#DC2626';
        ctx.fillRect(x, Math.max(0, y - 22), Math.max(100, label.length * 7.5), 22);
        ctx.fillStyle = '#FFFFFF';
        ctx.font = '13px Inter, sans-serif';
        ctx.fillText(label, x + 5, Math.max(15, y - 6));
      });
    };
    img.src = photoPreviewUrl;
  }, [photoPreviewUrl, photoPreviewResult]);

  const openSession = async () => {
    if (!activeSession) return;
    try {
      await api.patch(`/lecture-sessions/${activeSession.id}/status`, { status: 'OPEN' });
      addToast({ title: 'Session opened', variant: 'success' });
      qc.invalidateQueries({ queryKey: ['lecture-sessions'] });
    } catch (err) {
      addToast({ title: 'Status update failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleBulkSave = async () => {
    if (!activeSession || !isOpen || !rosterQuery.data) return;
    const changed = rosterQuery.data.filter((record) => draftStatuses[record.studentId] && draftStatuses[record.studentId] !== record.status);
    const overwrites = changed.filter((record) => record.status !== 'NOT_MARKED');
    const reason = overwrites.length ? window.prompt(`Change ${overwrites.length} saved record(s)? Enter the reason for the audit log.`)?.trim() : '';
    if (!changed.length || (overwrites.length && !reason)) return;

    const items = changed.map((record) => ({
      studentId: record.studentId,
      status: draftStatuses[record.studentId],
      remarks: reason || '',
    }));
    if (!navigator.onLine) {
      if (overwrites.length) {
        addToast({ title: 'Reconnect to change saved records', variant: 'error' });
        return;
      }
      queueOfflineDraft({ sessionId: activeSession.id, items });
      addToast({ title: 'Attendance draft queued', description: 'Use Sync Drafts when you reconnect.', variant: 'info' });
      setDraftStatuses({});
      return;
    }

    setSaving(true);
    try {
      await api.post('/attendance/bulk', {
        lectureSessionId: activeSession.id,
        items,
        allowOverridePresent: overwrites.some((record) => record.status === 'PRESENT'),
      });
      addToast({ title: 'Attendance saved', variant: 'success' });
      setDraftStatuses({});
      qc.invalidateQueries({ queryKey: ['attendance', 'session', activeSession.id] });
    } catch (err) {
      addToast({ title: 'Save failed', description: extractErrorMessage(err), variant: 'error' });
    } finally {
      setSaving(false);
    }
  };

  function markUnrecorded(status: 'PRESENT' | 'ABSENT') {
    const records = visibleRoster.filter((record) => record.status === 'NOT_MARKED');
    if (status === 'ABSENT' && !window.confirm(`Set ${records.length} visible unmarked students to Absent?`)) return;
    setDraftStatuses((previous) => ({
      ...previous,
      ...Object.fromEntries(records.map((record) => [record.studentId, status])),
    }));
  }

  const syncOfflineDrafts = async () => {
    for (const draft of offlineDrafts) {
      try {
        await api.post('/attendance/bulk', {
          lectureSessionId: draft.sessionId,
          items: draft.items,
          allowOverridePresent: false,
        });
        removeOfflineDraft(draft.id);
        addToast({ title: `Synced offline draft for session #${draft.sessionId}`, variant: 'success' });
      } catch (err) {
        addToast({ title: `Sync failed for session #${draft.sessionId}`, description: extractErrorMessage(err), variant: 'error' });
      }
    }
    qc.invalidateQueries({ queryKey: ['attendance'] });
  };

  const generateQrChallenge = async () => {
    if (!activeSession || !isOpen || qrGenerating) return;
    setQrGenerating(true);
    try {
      const res = unwrap<{ token: string; expiresAt: string; rotationSeconds: number }>(
        await api.post(`/attendance/qr/generate/${activeSession.id}`),
      );
      setQrData(res);
      setQrCountdown(res.rotationSeconds);
    } catch (err) {
      setQrData(null);
      addToast({ title: 'QR generation failed', description: extractErrorMessage(err), variant: 'error' });
    } finally {
      setQrGenerating(false);
    }
  };

  async function downloadExcelTemplate() {
    if (!activeSession) return;
    try {
      const { data } = await api.get<Blob>(`/attendance/session/${activeSession.id}/excel-template`, { responseType: 'blob' });
      const url = URL.createObjectURL(data);
      const link = document.createElement('a');
      link.href = url;
      link.download = `attendiq-attendance-${activeSession.id}.xlsx`;
      link.click();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (err) {
      addToast({ title: 'Could not download template', description: extractErrorMessage(err), variant: 'error' });
    }
  }

  async function submitExcel(confirm: boolean) {
    if (!activeSession || !excelFile || !isOpen) return;
    setExcelBusy(true);
    try {
      const form = new FormData();
      form.append('file', excelFile);
      const base = `/attendance/session/${activeSession.id}`;
      if (confirm) {
        const result = unwrap<{ processed: number; skipped: number; rows: ExcelRow[] }>(await api.post(`${base}/import-excel`, form));
        addToast({ title: 'Excel import completed', description: `${result.processed} processed, ${result.skipped} skipped`, variant: 'success' });
        setExcelPreview({ rows: result.rows, validCount: 0, invalidCount: result.skipped });
        setExcelFile(null);
        qc.invalidateQueries({ queryKey: ['attendance', 'session', activeSession.id] });
      } else {
        setExcelPreview(unwrap<ExcelPreview>(await api.post(`${base}/preview-excel`, form)));
      }
    } catch (err) {
      addToast({ title: 'Workbook could not be processed', description: extractErrorMessage(err), variant: 'error' });
    } finally {
      setExcelBusy(false);
    }
  }

  async function handlePhotoUpload(file: Blob, name = 'classroom.jpg') {
    if (!activeSession || !isOpen || photoBusy) return;
    setPhotoBusy(true);
    setPhotoPreviewUrl(URL.createObjectURL(file));
    setPhotoPreviewResult(null);
    setSelectedMatchedIds([]);
    try {
      const form = new FormData();
      form.append('lectureSessionId', String(activeSession.id));
      form.append('image', file, name);
      const result = unwrap<ClassroomDetectionPreview>(await api.post('/recognition/classroom-photo', form));
      setPhotoPreviewResult(result);
    } catch (err) {
      addToast({ title: 'Photo recognition unavailable', description: `${extractErrorMessage(err)} Use the manual roster or QR if available.`, variant: 'error' });
    } finally {
      setPhotoBusy(false);
    }
  }

  async function confirmPhotoMatches() {
    if (!activeSession || !photoPreviewResult || !selectedMatchedIds.length) return;
    setPhotoBusy(true);
    try {
      await api.post('/recognition/classroom-confirm', {
        lectureSessionId: activeSession.id,
        presentStudentIds: selectedMatchedIds,
        previewToken: photoPreviewResult.previewToken,
        method: 'FACE_CLASSROOM_PHOTO',
      });
      addToast({ title: `Confirmed ${selectedMatchedIds.length} students as present`, variant: 'success' });
      setPhotoPreviewResult(null);
      setPhotoPreviewUrl(null);
      qc.invalidateQueries({ queryKey: ['attendance', 'session', activeSession.id] });
    } catch (err) {
      addToast({ title: 'Confirmation failed', description: extractErrorMessage(err), variant: 'error' });
    } finally {
      setPhotoBusy(false);
    }
  }

  async function startCamera() {
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } });
      streamRef.current = stream;
      if (videoRef.current) videoRef.current.srcObject = stream;
      setCamActive(true);
    } catch {
      addToast({ title: 'Camera unavailable', description: 'Check camera permission or upload a photo.', variant: 'error' });
    }
  }

  function stopCamera() {
    streamRef.current?.getTracks().forEach((track) => track.stop());
    streamRef.current = null;
    setCamActive(false);
  }

  function capturePhoto() {
    const video = videoRef.current;
    if (!video?.videoWidth) return;
    const image = document.createElement('canvas');
    image.width = video.videoWidth;
    image.height = video.videoHeight;
    image.getContext('2d')?.drawImage(video, 0, 0);
    image.toBlob((blob) => { if (blob) void handlePhotoUpload(blob); }, 'image/jpeg');
    stopCamera();
  }

  async function reviewCorrection(id: number, approve: boolean) {
    const reviewComment = reviewReasons[id]?.trim();
    if (!reviewComment) return;
    try {
      await api.post(`/attendance/corrections/${id}/review`, { approve, reviewComment });
      qc.invalidateQueries({ queryKey: ['corrections'] });
      addToast({ title: approve ? 'Correction approved' : 'Correction rejected', variant: 'success' });
    } catch (err) {
      addToast({ title: 'Review failed', description: extractErrorMessage(err), variant: 'error' });
    }
  }

  return (
    <div className="space-y-6">
      <PageHeader
        title="Classroom Attendance Workspace"
        description="Mark session attendance manually, via rotating QR, Excel upload, or teacher-confirmed AI."
        actions={
          activeSession && (
            <div className="flex items-center gap-2">
              <StatusBadge status={activeSession.status} />
              {activeSession.status === 'SCHEDULED' && (
                <Button size="sm" onClick={() => openSession()}>
                  <Play className="h-3.5 w-3.5" /> Open Session
                </Button>
              )}
              {isOpen && (
                <Button size="sm" variant="secondary" onClick={() => setCloseSession(true)}>
                  <Square className="h-3.5 w-3.5" /> Close Session
                </Button>
              )}
            </div>
          )
        }
      />

      {offlineDrafts.length > 0 && (
        <Card className="flex items-center justify-between border-amber-300 bg-amber-50 p-4 dark:border-amber-800 dark:bg-amber-950/30">
          <div className="flex items-center gap-2 text-xs text-amber-900 dark:text-amber-200">
            <WifiOff className="h-4 w-4" />
            <span>{offlineDrafts.length} offline attendance draft(s) queued for sync.</span>
          </div>
          <Button size="sm" onClick={syncOfflineDrafts}>Sync Drafts</Button>
        </Card>
      )}

      <div className="flex flex-wrap items-end justify-between gap-4">
        <div className="w-full max-w-md">
          <Select
            label="Active Lecture Session"
            value={activeSession?.id ?? ''}
            disabled={saving || excelBusy || photoBusy || qrGenerating}
            onChange={(e) => setSelectedSessionId(Number(e.target.value))}
          >
            {(sessionsQuery.data ?? []).map((s) => (
              <option key={s.id} value={s.id}>
                {s.sessionDate} {s.startTime.slice(0, 5)} · {s.subjectCode} ({s.classSectionName}) [{s.status}]
              </option>
            ))}
          </Select>
        </div>

        <div className="flex flex-wrap gap-1.5">
          {([
            ['manual', 'Manual Roster'],
            ['qr', 'Dynamic QR'],
            ['photo', 'Classroom Photo'],
            ['excel', 'Excel Upload'],
            ['corrections', 'Corrections'],
          ] as const).map(([k, label]) => (
            <Button key={k} size="sm" variant={mode === k ? 'primary' : 'outline'} onClick={() => setMode(k)}>
              {label}
            </Button>
          ))}
        </div>
      </div>

      {sessionsQuery.isPending ? <p>Loading lecture sessions…</p> : sessionsQuery.isError ? (
        <p role="alert" className="text-sm text-red-600">{extractErrorMessage(sessionsQuery.error)}</p>
      ) : !activeSession && mode !== 'corrections' ? (
        <EmptyState title="No lecture sessions assigned" description="Your administrator can generate sessions from the weekly timetable." />
      ) : !isOpen && mode !== 'manual' && mode !== 'corrections' ? (
        <EmptyState title="Session is closed to check-ins" description="Open a scheduled lecture to use this attendance method." />
      ) : mode === 'manual' && activeSession ? (
        <Card className="overflow-hidden">
          <div className="flex flex-wrap items-end justify-between gap-3 border-b border-slate-200 px-5 py-3 dark:border-slate-800">
            <Input label="Search roster" placeholder="Name or roll number" value={rosterSearch} onChange={(event) => setRosterSearch(event.target.value)} />
            <span className="text-sm text-slate-500">{unmarkedCount} unmarked</span>
            {isOpen && <div className="flex flex-wrap gap-2">
              <Button size="sm" variant="outline" disabled={!visibleRoster.some((r) => r.status === 'NOT_MARKED')} onClick={() => markUnrecorded('PRESENT')}>Mark visible present</Button>
              <Button size="sm" variant="outline" disabled={!visibleRoster.some((r) => r.status === 'NOT_MARKED')} onClick={() => markUnrecorded('ABSENT')}>Mark visible absent</Button>
              <Button size="sm" disabled={saving || !Object.keys(draftStatuses).length} onClick={handleBulkSave}>{saving ? 'Saving…' : 'Save changes'}</Button>
            </div>}
          </div>
          {rosterQuery.isPending && <p className="p-4 text-sm">Loading roster…</p>}
          {rosterQuery.isError && <p className="p-4 text-sm text-red-600" role="alert">{extractErrorMessage(rosterQuery.error)}</p>}
          {rosterQuery.isSuccess && !visibleRoster.length && <p className="p-4 text-sm">No students match this roster view.</p>}
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs uppercase text-slate-500 dark:border-slate-800 dark:bg-slate-950">
                <tr>
                  <th className="px-4 py-2.5">Roll No</th>
                  <th className="px-4 py-2.5">Student</th>
                  <th className="px-4 py-2.5">Current</th>
                  <th className="px-4 py-2.5">Mark Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
                {visibleRoster.map((r) => (
                  <tr key={r.studentId}>
                    <td className="px-4 py-2.5 font-mono text-xs">{r.rollNumber}</td>
                    <td className="px-4 py-2.5 font-medium">{r.studentName}</td>
                    <td className="px-4 py-2.5"><StatusBadge status={r.status} />
                      {r.method && <p className="text-xs text-slate-500">{r.method.replaceAll('_', ' ')}{r.markedAt && ` · ${new Date(r.markedAt).toLocaleString()}`}</p>}
                    </td>
                    <td className="px-4 py-2.5">
                      <div className="flex flex-wrap gap-1.5">
                        {(['PRESENT', 'LATE', 'ABSENT', 'EXCUSED'] as const).map((st) => (
                          <button
                            key={st}
                            type="button"
                            disabled={!isOpen || saving}
                            aria-pressed={draftStatuses[r.studentId] === st}
                            onClick={() => setDraftStatuses((prev) => ({ ...prev, [r.studentId]: st }))}
                            className={`rounded-md border px-2.5 py-1 text-xs font-medium transition-colors ${
                              draftStatuses[r.studentId] === st
                                ? 'border-brand-600 bg-brand-600 text-white'
                                : 'border-slate-200 bg-white text-slate-600 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-300'
                            }`}
                          >
                            {st}
                          </button>
                        ))}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </Card>
      ) : mode === 'qr' ? (
        <Card className="p-6 text-center">
          <div className="mx-auto max-w-md space-y-4">
            <div className="flex items-center justify-center gap-2">
              <QrCode className="h-5 w-5 text-brand-600" />
              <h2 className="text-base font-semibold">Dynamic Rotating Session QR</h2>
            </div>
            <p className="text-xs text-slate-500">
              Students scan this code from their AttendIQ dashboard. Tokens expire automatically and prevent replay.
            </p>
            {qrData && qrCountdown > 0 ? (
              <div className="space-y-3">
                <div className="mx-auto inline-block rounded-xl border border-slate-200 bg-white p-4">
                  <QRCodeSVG value={qrData.token} size={220} />
                </div>
                <p className="text-sm font-semibold tabular-nums text-brand-600">
                  Rotates in {qrCountdown}s
                </p>
                <p className="break-all rounded bg-slate-100 p-2 font-mono text-[10px] text-slate-600 dark:bg-slate-950 dark:text-slate-400">
                  {qrData.token}
                </p>
              </div>
            ) : null}
            <Button disabled={qrGenerating} onClick={generateQrChallenge}>
              <RefreshCw className="h-4 w-4" /> {qrData ? 'Rotate Now' : 'Generate Dynamic QR'}
            </Button>
          </div>
        </Card>
      ) : mode === 'excel' ? (
        <Card className="p-6">
          <div className="flex items-center gap-2">
            <FileSpreadsheet className="h-5 w-5 text-brand-600" />
            <h2 className="text-base font-semibold">Import Excel Attendance (.xlsx)</h2>
          </div>
          <p className="mt-1 text-xs text-slate-500">
            Columns: Roll Number or Email, Status (PRESENT / ABSENT / LATE / EXCUSED), Remarks. Existing PRESENT records remain protected.
          </p>
          <div className="mt-4 flex flex-wrap items-end gap-3">
            <Button variant="outline" onClick={downloadExcelTemplate}>Download roster template</Button>
            <label className="text-sm">Attendance workbook
              <input type="file" accept=".xlsx" disabled={excelBusy}
                onChange={(event) => { setExcelFile(event.target.files?.[0] ?? null); setExcelPreview(null); }}
                className="block rounded-lg border border-slate-200 p-2 text-xs dark:border-slate-700" />
            </label>
            <Button disabled={!excelFile || excelBusy} onClick={() => submitExcel(false)}>Preview workbook</Button>
          </div>
          {excelPreview && (
            <div className="mt-4 space-y-3">
              <p className="text-sm">{excelPreview.validCount} ready · {excelPreview.invalidCount} skipped or invalid</p>
              <ul className="max-h-64 space-y-1 overflow-y-auto text-sm">
                {excelPreview.rows.map((row) => (
                  <li key={row.rowNumber}>Row {row.rowNumber} · {row.studentName ?? row.identifier} · {row.error ?? row.status}</li>
                ))}
              </ul>
              {excelFile && <Button disabled={excelBusy || excelPreview.validCount === 0} onClick={() => submitExcel(true)}>Import valid rows</Button>}
            </div>
          )}
        </Card>
      ) : mode === 'photo' ? (
        <Card className="space-y-4 p-6">
          <h2 className="text-base font-semibold">Classroom Photo AI Recognition</h2>
          <p className="text-xs text-slate-500">
            Detects faces against the enrolled section roster only. Undetected students are never automatically marked absent.
          </p>
          <div className="flex flex-wrap items-center gap-3">
            <label className="text-sm">Classroom photo
              <input type="file" accept="image/jpeg,image/png" disabled={photoBusy} className="block text-xs"
                onChange={(event) => { const file = event.target.files?.[0]; if (file) void handlePhotoUpload(file, file.name); }} />
            </label>
            {camActive ? <>
              <Button onClick={capturePhoto}>Capture and review</Button>
              <Button variant="outline" onClick={stopCamera}>Stop camera</Button>
            </> : <Button variant="outline" disabled={photoBusy} onClick={startCamera}><Camera className="h-4 w-4" /> Open camera</Button>}
          </div>
          <video ref={videoRef} autoPlay playsInline muted className={camActive ? 'max-h-80 rounded-lg' : 'hidden'} />
          {photoBusy && <p role="status" className="text-sm">Processing classroom photo…</p>}
          {photoPreviewResult && (
            <div className="grid gap-6 lg:grid-cols-2">
              <canvas ref={canvasRef} aria-label="Classroom photo with detected face boundaries"
                className="max-h-96 w-full rounded-lg border border-slate-200 object-contain dark:border-slate-800" />
              <div className="space-y-3">
                <p className="text-sm">Detected {photoPreviewResult.totalFacesDetected} · Matched {photoPreviewResult.matchedCount} · Unknown {photoPreviewResult.unknownFacesCount}</p>
                <p className="text-xs text-slate-500">Similarity scores compare detected faces with enrolled samples. Confirm each identity before recording attendance.</p>
                <div className="max-h-64 space-y-1.5 overflow-y-auto">
                  {photoPreviewResult.detections.map((detection, index) => (
                    <label key={index} className="flex items-center justify-between gap-2 rounded-lg border border-slate-200 px-3 py-2 text-sm dark:border-slate-800">
                      <span>{detection.studentId === null ? 'Unmatched face' : `${detection.studentName} (${detection.rollNumber})`} · {(detection.confidence * 100).toFixed(0)}%</span>
                      {detection.matched && detection.studentId !== null && <input
                        type="checkbox" checked={selectedMatchedIds.includes(detection.studentId)}
                        onChange={(event) => {
                          const id = detection.studentId;
                          if (id === null) return;
                          setSelectedMatchedIds((previous) => event.target.checked ? [...previous, id] : previous.filter((value) => value !== id));
                        }} />}
                    </label>
                  ))}
                </div>
                <Button disabled={!selectedMatchedIds.length || photoBusy} onClick={confirmPhotoMatches}>
                  <CheckCircle2 className="h-4 w-4" /> Confirm {selectedMatchedIds.length} present
                </Button>
              </div>
            </div>
          )}
        </Card>
      ) : (
        <Card className="overflow-hidden">
          {correctionsQuery.isPending && <p className="p-4">Loading corrections…</p>}
          {correctionsQuery.isError && <p className="p-4 text-sm text-red-600" role="alert">{extractErrorMessage(correctionsQuery.error)}</p>}
          {correctionsQuery.isSuccess && correctionsQuery.data.length === 0 && <EmptyState title="No attendance corrections" description="Student requests for your sessions appear here." />}
          <div className="divide-y divide-slate-200 dark:divide-slate-800">
            {(correctionsQuery.data ?? []).map((c) => (
              <div key={c.id} className="flex flex-wrap items-center justify-between gap-3 p-4 text-sm">
                <div>
                  <p className="font-medium">{c.studentName} ({c.rollNumber}) · {c.subjectCode} ({c.sessionDate})</p>
                  <p className="text-xs text-slate-500">Requested: <strong>{c.requestedStatus}</strong> — {c.reason}</p>
                </div>
                <div className="flex items-center gap-2">
                  <StatusBadge status={c.status} />
                  {c.status === 'PENDING' && (
                    <>
                      <Input label="Decision reason" value={reviewReasons[c.id] ?? ''}
                        onChange={(event) => setReviewReasons((previous) => ({ ...previous, [c.id]: event.target.value }))} />
                      <Button size="sm" disabled={!reviewReasons[c.id]?.trim()} onClick={() => reviewCorrection(c.id, true)}>Approve</Button>
                      <Button size="sm" variant="danger" disabled={!reviewReasons[c.id]?.trim()} onClick={() => reviewCorrection(c.id, false)}>Reject</Button>
                    </>
                  )}
                </div>
              </div>
            ))}
          </div>
        </Card>
      )}
      {closeSession && activeSession && (
        <SessionStatusDialog transition={{ session: activeSession, status: 'CLOSED' }} onDismiss={() => setCloseSession(false)}
          onSuccess={() => {
            setCloseSession(false);
            addToast({ title: 'Session closed', variant: 'success' });
            qc.invalidateQueries({ queryKey: ['lecture-sessions'] });
            qc.invalidateQueries({ queryKey: ['attendance'] });
          }} />
      )}
    </div>
  );
}
