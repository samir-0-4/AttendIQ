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
  Pause,
} from 'lucide-react';
import { Link } from 'react-router-dom';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import { useAppStore } from '../../store/useAppStore';
import { Button, Card, EmptyState, PageHeader, Select, StatMetric, StatusBadge } from '../../components/ui/Primitives';
import type { AttendanceRecord, AttendanceStatus, CorrectionItem, LectureSession, PredictionResult } from '../../types/api';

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

  const todayStr = new Date().toISOString().slice(0, 10);
  const todaySessions = (sessionsQuery.data ?? []).filter((s) => s.sessionDate === todayStr);
  const openSessions = (sessionsQuery.data ?? []).filter((s) => s.status === 'OPEN');
  const pendingCorr = (correctionsQuery.data ?? []).filter((c) => c.status === 'PENDING');
  const atRisk = (riskQuery.data ?? []).filter((r) => r.riskScore >= 45);

  return (
    <div className="space-y-6">
      <PageHeader
        title="Faculty Teaching Console"
        description="Manage today's lectures, launch QR or AI attendance, and review student risk."
        actions={
          <Link to="/teacher/attendance">
            <Button>Take Attendance</Button>
          </Link>
        }
      />

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatMetric label="Today's Lectures" value={todaySessions.length} icon={<Users className="h-4 w-4" />} />
        <StatMetric label="Open Sessions" value={openSessions.length} tone="brand" icon={<Play className="h-4 w-4" />} />
        <StatMetric label="Pending Corrections" value={pendingCorr.length} tone={pendingCorr.length ? 'warning' : 'neutral'} />
        <StatMetric label="At-Risk Students" value={atRisk.length} tone={atRisk.length ? 'danger' : 'success'} />
      </div>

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
    bbox: number[];
    matched: boolean;
  }>;
}

export function TeacherAttendancePage() {
  const addToast = useAppStore((s) => s.addToast);
  const { offlineDrafts, queueOfflineDraft, removeOfflineDraft } = useAppStore();
  const qc = useQueryClient();

  const [selectedSessionId, setSelectedSessionId] = useState<number | null>(null);
  const [mode, setMode] = useState<'manual' | 'qr' | 'excel' | 'photo' | 'realtime' | 'corrections'>('manual');
  const [draftStatuses, setDraftStatuses] = useState<Record<number, AttendanceStatus>>({});

  // QR state
  const [qrData, setQrData] = useState<{ token: string; expiresAt: string; rotationSeconds: number } | null>(null);
  const [qrCountdown, setQrCountdown] = useState(0);

  // Excel state
  const [excelFile, setExcelFile] = useState<File | null>(null);

  // Classroom Photo AI state
  const [photoPreviewUrl, setPhotoPreviewUrl] = useState<string | null>(null);
  const [photoPreviewResult, setPhotoPreviewResult] = useState<ClassroomDetectionPreview | null>(null);
  const [selectedMatchedIds, setSelectedMatchedIds] = useState<number[]>([]);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  // Real-time camera state
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const [camActive, setCamActive] = useState(false);
  const [camPaused, setCamPaused] = useState(false);
  const [realtimeMatched, setRealtimeMatched] = useState<Map<number, { name: string; roll: string }>>(new Map());
  const streamRef = useRef<MediaStream | null>(null);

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

  // Sync roster statuses into local editor state
  useEffect(() => {
    if (rosterQuery.data) {
      const next: Record<number, AttendanceStatus> = {};
      rosterQuery.data.forEach((r) => {
        next[r.studentId] = r.status === 'NOT_MARKED' ? 'PRESENT' : r.status;
      });
      setDraftStatuses(next);
    }
  }, [rosterQuery.data]);

  // Dynamic QR countdown & auto-rotate
  useEffect(() => {
    if (!qrData) return;
    const timer = setInterval(() => {
      const secs = Math.max(0, Math.round((new Date(qrData.expiresAt).getTime() - Date.now()) / 1000));
      setQrCountdown(secs);
      if (secs === 0 && activeSession?.status === 'OPEN' && mode === 'qr') {
        generateQrChallenge();
      }
    }, 1000);
    return () => clearInterval(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [qrData, mode, activeSession?.id]);

  // Draw bounding boxes when photoPreviewResult updates
  useEffect(() => {
    if (!photoPreviewUrl || !photoPreviewResult || !canvasRef.current) return;
    const img = new Image();
    img.onload = () => {
      const canvas = canvasRef.current!;
      canvas.width = img.width;
      canvas.height = img.height;
      const ctx = canvas.getContext('2d');
      if (!ctx) return;
      ctx.drawImage(img, 0, 0);
      photoPreviewResult.detections.forEach((det) => {
        if (det.bbox.length !== 4) return;
        const [x, y, w, h] = det.bbox;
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

  const toggleSessionState = async (status: 'OPEN' | 'CLOSED') => {
    if (!activeSession) return;
    try {
      await api.patch(`/lecture-sessions/${activeSession.id}/status`, { status });
      addToast({ title: `Session ${status}`, variant: 'success' });
      qc.invalidateQueries({ queryKey: ['lecture-sessions'] });
    } catch (err) {
      addToast({ title: 'Status update failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleBulkSave = async () => {
    if (!activeSession || !rosterQuery.data) return;
    const items = rosterQuery.data.map((r) => ({
      studentId: r.studentId,
      status: draftStatuses[r.studentId] || 'PRESENT',
      remarks: 'Teacher roster submission',
    }));

    if (!navigator.onLine) {
      queueOfflineDraft({ sessionId: activeSession.id, items: items as any });
      addToast({
        title: 'Saved to Offline Draft Queue',
        description: 'Will sync when network connection returns.',
        variant: 'info',
      });
      return;
    }

    try {
      await api.post('/attendance/bulk', {
        lectureSessionId: activeSession.id,
        items,
        allowOverridePresent: true,
      });
      addToast({ title: 'Attendance saved', variant: 'success' });
      qc.invalidateQueries({ queryKey: ['attendance', 'session', activeSession.id] });
    } catch (err) {
      addToast({ title: 'Save failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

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
    if (!activeSession) return;
    try {
      const res = unwrap<{ token: string; expiresAt: string; rotationSeconds: number }>(
        await api.post(`/attendance/qr/generate/${activeSession.id}`),
      );
      setQrData(res);
      setQrCountdown(res.rotationSeconds);
    } catch (err) {
      addToast({ title: 'QR generation failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleExcelUpload = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!activeSession || !excelFile) return;
    try {
      const fd = new FormData();
      fd.append('file', excelFile);
      const res = unwrap<{ processed: number; skipped: number }>(
        await api.post(`/attendance/session/${activeSession.id}/import-excel`, fd),
      );
      addToast({ title: 'Excel imported', description: `Processed ${res.processed}, skipped ${res.skipped}`, variant: 'success' });
      setExcelFile(null);
      qc.invalidateQueries({ queryKey: ['attendance', 'session', activeSession.id] });
    } catch (err) {
      addToast({ title: 'Upload failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handlePhotoUpload = async (file: File) => {
    if (!activeSession) return;
    setPhotoPreviewUrl(URL.createObjectURL(file));
    try {
      const fd = new FormData();
      fd.append('lectureSessionId', String(activeSession.id));
      fd.append('image', file);
      const res = unwrap<ClassroomDetectionPreview>(await api.post('/recognition/classroom-photo', fd));
      setPhotoPreviewResult(res);
      setSelectedMatchedIds(res.detections.filter((d) => d.matched && d.studentId).map((d) => d.studentId!));
    } catch (err) {
      addToast({ title: 'Classroom AI error', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const confirmPhotoMatches = async (method: 'FACE_CLASSROOM_PHOTO' | 'FACE_REALTIME', ids: number[]) => {
    if (!activeSession || ids.length === 0) return;
    try {
      await api.post('/recognition/classroom-confirm', {
        lectureSessionId: activeSession.id,
        presentStudentIds: ids,
        method,
      });
      addToast({ title: `Confirmed ${ids.length} student(s) as PRESENT`, variant: 'success' });
      setPhotoPreviewResult(null);
      setRealtimeMatched(new Map());
      qc.invalidateQueries({ queryKey: ['attendance', 'session', activeSession.id] });
    } catch (err) {
      addToast({ title: 'Confirmation failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const startRealtimeCam = async () => {
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } });
      streamRef.current = stream;
      if (videoRef.current) videoRef.current.srcObject = stream;
      setCamActive(true);
      setCamPaused(false);
    } catch {
      addToast({ title: 'Camera access denied', variant: 'error' });
    }
  };

  const stopRealtimeCam = () => {
    streamRef.current?.getTracks().forEach((t) => t.stop());
    streamRef.current = null;
    setCamActive(false);
  };

  useEffect(() => {
    if (!camActive || camPaused || !activeSession) return;
    const id = setInterval(async () => {
      if (!videoRef.current) return;
      const c = document.createElement('canvas');
      c.width = 640;
      c.height = 480;
      const ctx = c.getContext('2d');
      ctx?.drawImage(videoRef.current, 0, 0, c.width, c.height);
      c.toBlob(async (blob) => {
        if (!blob) return;
        const fd = new FormData();
        fd.append('lectureSessionId', String(activeSession.id));
        fd.append('image', blob, 'frame.jpg');
        try {
          const res = unwrap<ClassroomDetectionPreview>(await api.post('/recognition/classroom-photo', fd));
          setRealtimeMatched((prev) => {
            const next = new Map(prev);
            res.detections.forEach((d) => {
              if (d.matched && d.studentId) {
                next.set(d.studentId, { name: d.studentName, roll: d.rollNumber || '' });
              }
            });
            return next;
          });
        } catch {
          // ignore transient frame errors
        }
      }, 'image/jpeg');
    }, 2500);
    return () => clearInterval(id);
  }, [camActive, camPaused, activeSession]);

  return (
    <div className="space-y-6">
      <PageHeader
        title="Classroom Attendance Workspace"
        description="Mark session attendance manually, via rotating QR, Excel upload, or teacher-confirmed AI."
        actions={
          activeSession && (
            <div className="flex items-center gap-2">
              <StatusBadge status={activeSession.status} />
              {activeSession.status !== 'OPEN' ? (
                <Button size="sm" onClick={() => toggleSessionState('OPEN')}>
                  <Play className="h-3.5 w-3.5" /> Open Session
                </Button>
              ) : (
                <Button size="sm" variant="secondary" onClick={() => toggleSessionState('CLOSED')}>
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
          {[
            ['manual', 'Manual Roster'],
            ['qr', 'Dynamic QR'],
            ['photo', 'Classroom Photo AI'],
            ['realtime', 'Live Camera AI'],
            ['excel', 'Excel Upload'],
            ['corrections', 'Corrections'],
          ].map(([k, label]) => (
            <Button key={k} size="sm" variant={mode === k ? 'primary' : 'outline'} onClick={() => setMode(k as any)}>
              {label}
            </Button>
          ))}
        </div>
      </div>

      {!activeSession ? (
        <EmptyState title="No lecture session selected" description="Create or generate lecture sessions first." />
      ) : mode === 'manual' ? (
        <Card className="overflow-hidden">
          <div className="flex items-center justify-between border-b border-slate-200 px-5 py-3 dark:border-slate-800">
            <span className="text-sm font-semibold">Class Roster — {activeSession.classSectionName}</span>
            <Button size="sm" onClick={handleBulkSave}>Save All Attendance</Button>
          </div>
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
                {(rosterQuery.data ?? []).map((r) => (
                  <tr key={r.studentId}>
                    <td className="px-4 py-2.5 font-mono text-xs">{r.rollNumber}</td>
                    <td className="px-4 py-2.5 font-medium">{r.studentName}</td>
                    <td className="px-4 py-2.5"><StatusBadge status={r.status} /></td>
                    <td className="px-4 py-2.5">
                      <div className="flex flex-wrap gap-1.5">
                        {(['PRESENT', 'LATE', 'ABSENT', 'EXCUSED'] as AttendanceStatus[]).map((st) => (
                          <button
                            key={st}
                            type="button"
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
            {qrData ? (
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
            <Button onClick={generateQrChallenge}>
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
          <form onSubmit={handleExcelUpload} className="mt-4 flex flex-wrap gap-3">
            <input
              type="file"
              accept=".xlsx"
              required
              onChange={(e) => setExcelFile(e.target.files?.[0] || null)}
              className="rounded-lg border border-slate-200 px-3 py-2 text-xs dark:border-slate-700"
            />
            <Button type="submit" disabled={!excelFile}>Upload Workbook</Button>
          </form>
        </Card>
      ) : mode === 'photo' ? (
        <Card className="space-y-4 p-6">
          <h2 className="text-base font-semibold">Classroom Photo AI Recognition</h2>
          <p className="text-xs text-slate-500">
            Detects faces against the enrolled section roster only. Undetected students are never automatically marked absent.
          </p>
          <input
            type="file"
            accept="image/*"
            onChange={(e) => e.target.files?.[0] && handlePhotoUpload(e.target.files[0])}
            className="text-xs"
          />
          {photoPreviewUrl && (
            <div className="grid gap-6 lg:grid-cols-12">
              <div className="lg:col-span-7">
                <canvas ref={canvasRef} className="max-h-96 w-full rounded-lg border border-slate-200 object-contain dark:border-slate-800" />
              </div>
              <div className="space-y-3 lg:col-span-5">
                {photoPreviewResult && (
                  <>
                    <p className="text-xs text-slate-600 dark:text-slate-300">
                      Detected: <strong>{photoPreviewResult.totalFacesDetected}</strong> · Matched:{' '}
                      <strong>{photoPreviewResult.matchedCount}</strong> · Unknown:{' '}
                      <strong>{photoPreviewResult.unknownFacesCount}</strong>
                    </p>
                    <div className="max-h-60 space-y-1.5 overflow-y-auto">
                      {photoPreviewResult.detections
                        .filter((d) => d.matched && d.studentId)
                        .map((d) => (
                          <label key={d.studentId} className="flex items-center justify-between rounded-lg border border-slate-200 px-3 py-2 text-xs dark:border-slate-800">
                            <span>{d.studentName} ({d.rollNumber})</span>
                            <input
                              type="checkbox"
                              checked={selectedMatchedIds.includes(d.studentId!)}
                              onChange={(e) =>
                                setSelectedMatchedIds((prev) =>
                                  e.target.checked ? [...prev, d.studentId!] : prev.filter((id) => id !== d.studentId),
                                )
                              }
                            />
                          </label>
                        ))}
                    </div>
                    <Button onClick={() => confirmPhotoMatches('FACE_CLASSROOM_PHOTO', selectedMatchedIds)}>
                      <CheckCircle2 className="h-4 w-4" /> Confirm {selectedMatchedIds.length} Present
                    </Button>
                  </>
                )}
              </div>
            </div>
          )}
        </Card>
      ) : mode === 'realtime' ? (
        <Card className="space-y-4 p-6">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="text-base font-semibold">Live Classroom Camera Recognition</h2>
              <p className="text-xs text-slate-500">Teacher-controlled session scanning. Unknown faces are processed transiently and not retained.</p>
            </div>
            <div className="flex gap-2">
              {!camActive ? (
                <Button onClick={startRealtimeCam}><Camera className="h-4 w-4" /> Start Camera</Button>
              ) : (
                <>
                  <Button variant="outline" onClick={() => setCamPaused((p) => !p)}>
                    <Pause className="h-4 w-4" /> {camPaused ? 'Resume' : 'Pause'}
                  </Button>
                  <Button variant="danger" onClick={stopRealtimeCam}>Stop</Button>
                </>
              )}
            </div>
          </div>
          <div className="grid gap-6 lg:grid-cols-12">
            <video ref={videoRef} autoPlay playsInline muted className="aspect-video w-full rounded-lg bg-slate-950 lg:col-span-7" />
            <div className="space-y-3 lg:col-span-5">
              <p className="text-xs font-semibold uppercase text-slate-500">
                Matched in Session ({realtimeMatched.size})
              </p>
              <div className="max-h-60 space-y-1.5 overflow-y-auto">
                {Array.from(realtimeMatched.entries()).map(([sid, info]) => (
                  <div key={sid} className="rounded-lg border border-emerald-200 bg-emerald-50/50 px-3 py-2 text-xs dark:border-emerald-900 dark:bg-emerald-950/20">
                    {info.name} ({info.roll})
                  </div>
                ))}
              </div>
              <Button
                disabled={realtimeMatched.size === 0}
                onClick={() => confirmPhotoMatches('FACE_REALTIME', Array.from(realtimeMatched.keys()))}
              >
                Confirm Matched Students
              </Button>
            </div>
          </div>
        </Card>
      ) : (
        <Card className="overflow-hidden">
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
                      <Button
                        size="sm"
                        onClick={async () => {
                          await api.post(`/attendance/corrections/${c.id}/review`, { approve: true, reviewComment: 'Approved by teacher' });
                          qc.invalidateQueries({ queryKey: ['corrections'] });
                          addToast({ title: 'Correction approved', variant: 'success' });
                        }}
                      >
                        Approve
                      </Button>
                      <Button
                        size="sm"
                        variant="danger"
                        onClick={async () => {
                          await api.post(`/attendance/corrections/${c.id}/review`, { approve: false, reviewComment: 'Declined by teacher' });
                          qc.invalidateQueries({ queryKey: ['corrections'] });
                        }}
                      >
                        Reject
                      </Button>
                    </>
                  )}
                </div>
              </div>
            ))}
          </div>
        </Card>
      )}
    </div>
  );
}
