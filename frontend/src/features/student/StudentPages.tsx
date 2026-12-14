import React, { useEffect, useRef, useState } from 'react';
import { keepPreviousData, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { BarChart, Bar, XAxis, YAxis, Tooltip, ResponsiveContainer, ReferenceLine } from 'recharts';
import jsQR from 'jsqr';
import { Camera, QrCode, ShieldCheck, Trash2, TrendingUp } from 'lucide-react';
import { api, extractErrorMessage, isServiceUnavailable, unwrap } from '../../services/api';
import { useAppStore } from '../../store/useAppStore';
import { Button, Card, EmptyState, Input, PageHeader, Select, StatMetric, StatusBadge } from '../../components/ui/Primitives';
import type { AttendanceRecord, ExcuseRequest, LectureSession, PredictionResult, StudentAttendanceSummary } from '../../types/api';

export function StudentDashboard() {
  const addToast = useAppStore((s) => s.addToast);
  const qc = useQueryClient();
  const [semesterId, setSemesterId] = useState<number | null>(null);
  const [guideDismissed, setGuideDismissed] = useState(() =>
    typeof window !== 'undefined' && window.localStorage.getItem('attendiq_student_guide_dismissed') === '1',
  );

  const summaryQuery = useQuery({
    queryKey: semesterId === null ? ['student', 'summary'] : ['student', 'summary', semesterId],
    queryFn: async () => unwrap<StudentAttendanceSummary>(await api.get('/attendance/my/summary', { params: { semesterId } })),
    placeholderData: keepPreviousData,
  });

  const historyQuery = useQuery({
    queryKey: ['student', 'history', semesterId],
    queryFn: async () => unwrap<AttendanceRecord[]>(await api.get('/attendance/my/history', { params: { semesterId } })),
  });

  const predictionQuery = useQuery({
    queryKey: ['student', 'prediction'],
    queryFn: async () => unwrap<PredictionResult>(await api.get('/predictions/my')),
  });

  const sessionsQuery = useQuery({
    queryKey: ['lecture-sessions', 'upcoming'],
    queryFn: async () => unwrap<LectureSession[]>(await api.get('/lecture-sessions', { params: { upcoming: true } })),
    refetchInterval: 30_000,
  });

  const excusesQuery = useQuery({
    queryKey: ['student', 'my-excuses-summary'],
    queryFn: async () => unwrap<ExcuseRequest[]>(await api.get('/excuses/my')),
  });

  const [corrSessionId, setCorrSessionId] = useState<number | null>(null);
  const [corrReason, setCorrReason] = useState('');

  const summary = summaryQuery.data;
  const placement = summary?.academicPlacement;
  const pred = predictionQuery.data;

  const submitCorrection = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!corrSessionId) return;
    try {
      await api.post('/attendance/corrections', {
        lectureSessionId: corrSessionId,
        requestedStatus: 'PRESENT',
        reason: corrReason,
      });
      addToast({ title: 'Correction request sent', variant: 'success' });
      setCorrSessionId(null);
      setCorrReason('');
      qc.invalidateQueries({ queryKey: ['corrections'] });
    } catch (err) {
      addToast({ title: 'Failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  return (
    <div className="space-y-6">
      <PageHeader
        title={summary?.studentName ?? 'Student attendance'}
        description={summary ? [summary.rollNumber, placement?.department, placement?.program,
          placement?.semester, placement?.section, placement?.academicYear].filter(Boolean).join(' · ') : undefined}
        actions={
          <div className="flex gap-2">
            <Link to="/student/checkin">
              <Button><QrCode className="h-4 w-4" /> Check In</Button>
            </Link>
            <Link to="/calculator">
              <Button variant="outline">Recovery Calculator</Button>
            </Link>
          </div>
        }
      />

      {summaryQuery.isError && <p role="alert" className="text-sm text-red-600">Your attendance could not be loaded.</p>}
      {!guideDismissed && summary && (
        <Card className="flex flex-wrap items-center justify-between gap-4 border-brand-200 bg-brand-50/60 p-4 text-xs dark:border-brand-900 dark:bg-brand-950/30">
          <div className="space-y-1">
            <p className="text-sm font-semibold text-slate-900 dark:text-white">First-Login &amp; Check-In Guide</p>
            <p className="text-slate-600 dark:text-slate-300">
              Your academic placement is managed by your institution. You can always check in with Dynamic QR or manual teacher marking; facial recognition is strictly opt-in.
              {(excusesQuery.data?.filter((e) => e.status === 'PENDING' || e.status === 'CLARIFICATION_REQUIRED').length ?? 0) > 0 &&
                ` · Open excuse requests: ${excusesQuery.data!.filter((e) => e.status === 'PENDING' || e.status === 'CLARIFICATION_REQUIRED').length}.`}
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <Link to="/alerts"><Button size="sm" variant="outline">Notification Preferences</Button></Link>
            <Link to="/student/biometrics"><Button size="sm" variant="outline">Privacy &amp; Guardian Access</Button></Link>
            <Button size="sm" variant="ghost" onClick={() => {
              window.localStorage.setItem('attendiq_student_guide_dismissed', '1');
              setGuideDismissed(true);
            }}>Dismiss</Button>
          </div>
        </Card>
      )}
      {!!summary?.semesterOptions.length && (
        <Select label="Attendance semester" value={semesterId ?? ''} className="max-w-xs"
          onChange={(event) => setSemesterId(event.target.value ? Number(event.target.value) : null)}>
          <option value="">All semesters</option>
          {summary.semesterOptions.map((option) => (
            <option key={option.id} value={option.id}>{option.name} · {option.academicYear}</option>
          ))}
        </Select>
      )}

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatMetric
          label="Overall Attendance"
          value={summary ? `${summary.overallPercentage.toFixed(1)}%` : '—'}
          subtext={summary ? `Target: ${summary.requiredPercentage}%` : undefined}
          tone={summary?.belowThreshold ? 'danger' : 'success'}
        />
        <StatMetric
          label="Attendance credit"
          value={summary?.weightedAttended ?? '—'}
          subtext={summary ? `Over ${summary.totalLectures} finalized lectures` : undefined}
        />
        <StatMetric
          label="Overall attendance forecast"
          value={pred ? `${pred.projectedPercentage.toFixed(1)}%` : '—'}
          subtext={pred?.methodology}
          tone="brand"
          icon={<TrendingUp className="h-4 w-4" />}
        />
        <StatMetric
          label="Risk Standing"
          value={pred?.riskLevel ?? '—'}
          subtext={pred ? `Score: ${pred.riskScore}/100` : undefined}
          tone={pred?.riskLevel === 'LOW' ? 'success' : 'warning'}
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

        <Card className="space-y-3 p-5 lg:col-span-5">
          <h2 className="text-sm font-semibold">Explainable Risk Forecast</h2>
          {pred && (
            <>
              <div className="flex items-center gap-2">
                <StatusBadge status={pred.riskLevel} />
                <span className="text-xs text-slate-500">Forecast score: {pred.riskScore}/100</span>
              </div>
              <ul className="list-disc space-y-1 pl-4 text-xs text-slate-600 dark:text-slate-300">
                {pred.riskFactors.map((f, i) => <li key={i}>{f}</li>)}
              </ul>
              <div className="rounded-lg border border-slate-200 bg-slate-50 p-3 text-xs dark:border-slate-800 dark:bg-slate-950">
                <p className="font-medium text-slate-900 dark:text-white">Recommended Next Step</p>
                <p className="mt-1 text-slate-600 dark:text-slate-400">{pred.recommendations[0]}</p>
              </div>
            </>
          )}
        </Card>
      </div>

      <div className="grid gap-6 lg:grid-cols-2">
        <Card className="p-5">
          <h2 className="mb-3 text-sm font-semibold">Today &amp; Upcoming Timetable</h2>
          {sessionsQuery.isLoading && <p role="status" className="text-sm text-slate-500">Loading lectures…</p>}
          {sessionsQuery.isError && <p role="alert" className="text-sm text-red-600">The lecture timetable could not be loaded.</p>}
          {sessionsQuery.isSuccess && !sessionsQuery.data.length && (
            <EmptyState title="No lectures scheduled" description="Upcoming lectures appear here once your institution schedules them." />
          )}
          <div className="space-y-2">
            {(sessionsQuery.data ?? []).slice(0, 5).map((s) => (
              <div key={s.id} className="flex items-center justify-between rounded-lg border border-slate-200 p-3 text-xs dark:border-slate-800">
                <div>
                  <p className="font-semibold">{s.subjectCode} · {s.subjectName}</p>
                  <p className="text-slate-500 tabular-nums">{s.sessionDate} · {s.startTime.slice(0, 5)}–{s.endTime.slice(0, 5)}</p>
                </div>
                <StatusBadge status={s.status} />
              </div>
            ))}
          </div>
        </Card>

        <Card className="p-5">
          <h2 className="mb-3 text-sm font-semibold">Recent Attendance History</h2>
          <div className="space-y-2">
            {(historyQuery.data ?? []).slice(0, 6).map((rec) => (
              <div key={rec.id} className="flex items-center justify-between rounded-lg border border-slate-200 p-3 text-xs dark:border-slate-800">
                <div>
                  <p className="font-medium">{rec.subjectCode} · {rec.subjectName}</p>
                  <p className="text-slate-500 tabular-nums">{rec.sessionDate} · {rec.method}</p>
                </div>
                <div className="flex items-center gap-2">
                  <StatusBadge status={rec.status} />
                  {rec.status === 'ABSENT' && (
                    <button
                      type="button"
                      onClick={() => setCorrSessionId(rec.lectureSessionId)}
                      className="text-brand-600 hover:underline"
                    >
                      Request Correction
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        </Card>
      </div>

      {corrSessionId && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4">
          <Card className="w-full max-w-md p-5">
            <h2 className="text-sm font-semibold">Submit Attendance Correction</h2>
            <form onSubmit={submitCorrection} className="mt-3 space-y-3">
              <Input label="Reason for correction" required value={corrReason} onChange={(e) => setCorrReason(e.target.value)} />
              <div className="flex justify-end gap-2">
                <Button type="button" variant="ghost" onClick={() => setCorrSessionId(null)}>Cancel</Button>
                <Button type="submit">Submit</Button>
              </div>
            </form>
          </Card>
        </div>
      )}
    </div>
  );
}

export function StudentCheckInPage() {
  const addToast = useAppStore((s) => s.addToast);
  const qc = useQueryClient();
  const demoMode = import.meta.env.VITE_DEMO_MODE === 'true';

  const [tab, setTab] = useState<'qr' | 'face'>('qr');
  const [qrToken, setQrToken] = useState('');
  const [scanningQr, setScanningQr] = useState(false);

  const [selectedSessionId, setSelectedSessionId] = useState<number | null>(null);
  const [challenge, setChallenge] = useState<{
    nonce: string;
    challengeType: string;
    instruction: string;
    expiresAt?: string;
    stream: MediaStream;
  } | null>(null);
  const [startingFaceChallenge, setStartingFaceChallenge] = useState(false);
  const [faceCameraReady, setFaceCameraReady] = useState(false);
  const [verifying, setVerifying] = useState(false);
  const [capturePhase, setCapturePhase] = useState<'idle' | 'ready' | 'baseline' | 'action' | 'submitting'>('idle');
  const [captureStep, setCaptureStep] = useState({ current: 0, total: 0 });
  const [lastFeedback, setLastFeedback] = useState<{ ok: boolean; message: string } | null>(null);

  const qrVideoRef = useRef<HTMLVideoElement | null>(null);
  const faceVideoRef = useRef<HTMLVideoElement | null>(null);
  const faceRequestRef = useRef<AbortController | null>(null);
  const captureRunningRef = useRef(false);

  const sessionsQuery = useQuery({
    queryKey: ['lecture-sessions', 'upcoming'],
    queryFn: async () => unwrap<LectureSession[]>(await api.get('/lecture-sessions', { params: { upcoming: true } })),
    refetchInterval: 15_000,
  });

  const consentQuery = useQuery({
    queryKey: ['recognition', 'consent'],
    queryFn: async () =>
      unwrap<{
        studentId: number;
        consented: boolean;
        faceEnrolled: boolean;
        modelVersion: string | null;
        automaticCheckInAllowed?: boolean;
      }>(await api.get('/recognition/consent')),
    enabled: !demoMode,
  });

  const openSessions = (sessionsQuery.data ?? []).filter((s) => s.checkInAvailable);
  const targetSessionId = openSessions.find((s) => s.id === selectedSessionId)?.id ?? openSessions[0]?.id ?? null;

  const redeemQr = async (tokenToRedeem: string) => {
    try {
      await api.post('/attendance/qr/redeem', { token: tokenToRedeem.trim() });
      addToast({ title: 'Attendance marked via QR!', variant: 'success' });
      setQrToken('');
      setScanningQr(false);
      qc.invalidateQueries({ queryKey: ['student'] });
    } catch (err) {
      addToast({ title: 'QR check-in failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  useEffect(() => {
    if (!scanningQr) return;
    let stream: MediaStream | null = null;
    let rafId = 0;
    let cancelled = false;

    navigator.mediaDevices
      .getUserMedia({ video: { facingMode: 'environment' } })
      .then((s) => {
        if (cancelled) {
          s.getTracks().forEach((track) => track.stop());
          return;
        }
        stream = s;
        if (qrVideoRef.current) qrVideoRef.current.srcObject = s;
        const canvas = document.createElement('canvas');
        const tick = () => {
          if (qrVideoRef.current && qrVideoRef.current.readyState === 4) {
            canvas.width = qrVideoRef.current.videoWidth;
            canvas.height = qrVideoRef.current.videoHeight;
            const ctx = canvas.getContext('2d');
            if (ctx) {
              ctx.drawImage(qrVideoRef.current, 0, 0);
              const imgData = ctx.getImageData(0, 0, canvas.width, canvas.height);
              const code = jsQR(imgData.data, imgData.width, imgData.height);
              if (code?.data) {
                redeemQr(code.data);
                return;
              }
            }
          }
          rafId = requestAnimationFrame(tick);
        };
        rafId = requestAnimationFrame(tick);
      })
      .catch(() => {
        if (cancelled) return;
        addToast({ title: 'Camera unavailable; paste QR token manually.', variant: 'info' });
        setScanningQr(false);
      });

    return () => {
      cancelled = true;
      cancelAnimationFrame(rafId);
      stream?.getTracks().forEach((t) => t.stop());
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [scanningQr]);

  useEffect(() => () => faceRequestRef.current?.abort(), []);

  useEffect(() => {
    if (challenge && faceVideoRef.current) faceVideoRef.current.srcObject = challenge.stream;
  }, [challenge]);

  const closeFaceCamera = () => {
    faceRequestRef.current?.abort();
    faceRequestRef.current = null;
    captureRunningRef.current = false;
    setStartingFaceChallenge(false);
    setFaceCameraReady(false);
    setCapturePhase('idle');
    setCaptureStep({ current: 0, total: 0 });
    setChallenge(null);
  };

  const startFaceChallenge = async () => {
    if (demoMode || !targetSessionId || faceRequestRef.current || verifying) return;
    if (consentQuery.data && (!consentQuery.data.consented || !consentQuery.data.faceEnrolled || consentQuery.data.automaticCheckInAllowed === false)) {
      return;
    }
    setLastFeedback(null);
    const request = new AbortController();
    faceRequestRef.current = request;
    setStartingFaceChallenge(true);
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'user' } });
      const stopCamera = () => stream.getTracks().forEach((track) => track.stop());
      if (request.signal.aborted) {
        stopCamera();
        return;
      }
      request.signal.addEventListener('abort', stopCamera, { once: true });
      const ch = unwrap<{ nonce: string; challengeType: string; instruction: string; expiresAt?: string }>(
        await api.post('/recognition/liveness/challenge', { lectureSessionId: targetSessionId }, { signal: request.signal }),
      );
      if (request.signal.aborted) return;
      setChallenge({ ...ch, stream });
      setCapturePhase('ready');
      setStartingFaceChallenge(false);
    } catch (err) {
      if (request.signal.aborted) return;
      const msg = extractErrorMessage(err);
      setLastFeedback({ ok: false, message: msg });
      addToast({ title: 'Cannot start verification', description: msg, variant: 'error' });
      closeFaceCamera();
    }
  };

  const captureAndVerifyFrames = async () => {
    const request = faceRequestRef.current;
    const video = faceVideoRef.current;
    if (!challenge || !request || !video?.videoWidth || !faceCameraReady || verifying || captureRunningRef.current) return;
    captureRunningRef.current = true;
    setVerifying(true);
    try {
      const totalFrames = challenge.challengeType === 'BLINK' || challenge.challengeType === 'BLINK_AND_TURN' ? 6 : 5;
      const intervalMs = challenge.challengeType === 'BLINK' || challenge.challengeType === 'BLINK_AND_TURN' ? 250 : 350;
      const frames: Blob[] = [];
      const canvas = document.createElement('canvas');
      canvas.width = 480;
      canvas.height = 360;
      const ctx = canvas.getContext('2d')!;

      setCapturePhase('baseline');
      setCaptureStep({ current: 1, total: totalFrames });
      ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
      const firstBlob = await new Promise<Blob | null>((res) => canvas.toBlob(res, 'image/jpeg', 0.9));
      if (!firstBlob) throw new Error('A camera frame could not be captured. Start a new challenge to try again.');
      frames.push(firstBlob);

      setCapturePhase('action');
      for (let i = 1; i < totalFrames; i++) {
        await new Promise((r) => setTimeout(r, intervalMs));
        if (request.signal.aborted) return;
        setCaptureStep({ current: i + 1, total: totalFrames });
        ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
        const blob = await new Promise<Blob | null>((res) => canvas.toBlob(res, 'image/jpeg', 0.9));
        if (!blob) throw new Error('A camera frame could not be captured. Start a new challenge to try again.');
        frames.push(blob);
      }
      if (request.signal.aborted) return;
      setCapturePhase('submitting');
      challenge.stream.getTracks().forEach((track) => track.stop());
      const fd = new FormData();
      fd.append('nonce', challenge.nonce);
      frames.forEach((b, idx) => fd.append('frames', b, `frame_${idx}.jpg`));
      const res = unwrap<{ verified: boolean; message: string }>(await api.post('/recognition/live-verify', fd));
      if (request.signal.aborted) return;
      setLastFeedback({ ok: res.verified, message: res.message });
      if (res.verified) {
        addToast({ title: 'Verified!', description: res.message, variant: 'success' });
        qc.invalidateQueries({ queryKey: ['student'] });
      } else {
        addToast({ title: 'Verification failed', description: res.message, variant: 'error' });
      }
    } catch (err) {
      if (request.signal.aborted) return;
      const description = isServiceUnavailable(err)
        ? 'The result could not be confirmed. Check your attendance before starting a new challenge.'
        : extractErrorMessage(err);
      setLastFeedback({ ok: false, message: description });
      addToast({ title: 'Verification error', description, variant: 'error' });
    } finally {
      if (!request.signal.aborted) {
        closeFaceCamera();
        setVerifying(false);
      }
    }
  };

  useEffect(() => {
    if (!challenge || !faceCameraReady || verifying || captureRunningRef.current) return;
    const autoStart = window.setTimeout(() => {
      void captureAndVerifyFrames();
    }, 900);
    return () => window.clearTimeout(autoStart);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [challenge?.nonce, faceCameraReady]);

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <PageHeader
        title="Lecture Check-In"
        description="Verify attendance via rotating QR code or opt-in challenge-response face verification."
      />

      <div className="flex gap-2">
        <Button variant={tab === 'qr' ? 'primary' : 'outline'} disabled={verifying} onClick={() => {
          closeFaceCamera();
          setTab('qr');
        }}>
          <QrCode className="h-4 w-4" /> Dynamic QR Check-In
        </Button>
        <Button variant={tab === 'face' ? 'primary' : 'outline'} onClick={() => {
          setScanningQr(false);
          setTab('face');
        }}>
          <Camera className="h-4 w-4" /> Live Face Verification
        </Button>
      </div>

      {tab === 'qr' ? (
        <Card className="space-y-4 p-6">
          <div className="flex items-center justify-between">
            <h2 className="text-sm font-semibold">Scan or Paste Session QR Token</h2>
            <Button size="sm" variant="outline" onClick={() => setScanningQr((v) => !v)}>
              {scanningQr ? 'Stop Camera' : 'Open QR Scanner'}
            </Button>
          </div>
          {scanningQr && <video ref={qrVideoRef} autoPlay playsInline muted className="aspect-video w-full rounded-lg bg-slate-950" />}
          <form
            onSubmit={(e) => {
              e.preventDefault();
              redeemQr(qrToken);
            }}
            className="flex gap-2"
          >
            <Input
              placeholder="Paste QR token displayed by your teacher..."
              value={qrToken}
              onChange={(e) => setQrToken(e.target.value)}
            />
            <Button type="submit" disabled={!qrToken.trim()}>Verify QR</Button>
          </form>
        </Card>
      ) : (
        <Card className="space-y-4 p-6">
          <Select
            label="Open Lecture Session"
            value={targetSessionId ?? ''}
            onChange={(e) => setSelectedSessionId(Number(e.target.value))}
            disabled={startingFaceChallenge || !!challenge}
          >
            {openSessions.length === 0 && <option value="">No open sessions currently</option>}
            {openSessions.map((s) => (
              <option key={s.id} value={s.id}>
                {s.subjectCode} · {s.subjectName} ({s.startTime.slice(0, 5)})
              </option>
            ))}
          </Select>

          {lastFeedback && !challenge && (
            <div
              role="status"
              className={`rounded-lg border p-3 text-xs font-medium ${
                lastFeedback.ok
                  ? 'border-emerald-200 bg-emerald-50 text-emerald-900 dark:border-emerald-900 dark:bg-emerald-950/30 dark:text-emerald-200'
                  : 'border-red-200 bg-red-50 text-red-900 dark:border-red-900 dark:bg-red-950/30 dark:text-red-200'
              }`}
            >
              {lastFeedback.message}
            </div>
          )}

          {challenge ? (
            <div className="space-y-3">
              <div className="rounded-lg border border-brand-200 bg-brand-50 p-3 text-xs font-medium text-brand-900 dark:border-brand-900 dark:bg-brand-950/30 dark:text-brand-200">
                <p className="font-semibold">
                  Challenge ({challenge.challengeType}): {challenge.instruction}
                </p>
                {faceCameraReady && (
                  <p className="mt-1">
                    {capturePhase === 'ready' && 'Camera ready — keep your face centered looking straight ahead (auto-starting in 1s)…'}
                    {capturePhase === 'baseline' && `Step 1 of 2: Look straight ahead inside the oval guide (${captureStep.current}/${captureStep.total})`}
                    {capturePhase === 'action' && (
                      <>
                        {challenge.challengeType === 'HEAD_RIGHT' && `Step 2 of 2: Turn your head slightly RIGHT → (${captureStep.current}/${captureStep.total})`}
                        {challenge.challengeType === 'HEAD_LEFT' && `Step 2 of 2: ← Turn your head slightly LEFT (${captureStep.current}/${captureStep.total})`}
                        {challenge.challengeType === 'BLINK' && `Step 2 of 2: Blink naturally 1–2 times now (${captureStep.current}/${captureStep.total})`}
                        {challenge.challengeType === 'BLINK_AND_TURN' && `Step 2 of 2: Blink once and turn slightly (${captureStep.current}/${captureStep.total})`}
                      </>
                    )}
                    {capturePhase === 'submitting' && 'Analyzing identity and liveness sequence…'}
                  </p>
                )}
              </div>
              <div className="relative overflow-hidden rounded-lg bg-slate-950">
                <video
                  ref={faceVideoRef}
                  autoPlay
                  playsInline
                  muted
                  onCanPlay={() => setFaceCameraReady(true)}
                  className="aspect-video w-full -scale-x-100 rounded-lg bg-slate-950 object-cover"
                />
                <div className="pointer-events-none absolute inset-0 flex items-center justify-center">
                  <div className="h-44 w-36 rounded-full border-2 border-dashed border-white/75 shadow-[0_0_0_9999px_rgba(15,23,42,0.22)]" />
                </div>
              </div>
              {!faceCameraReady && <p role="status" className="text-sm">Waiting for the camera preview…</p>}
              <div className="flex flex-wrap gap-2">
                <Button onClick={captureAndVerifyFrames} disabled={!faceCameraReady || verifying}>
                  {verifying ? 'Capturing & Verifying...' : 'Complete Challenge & Mark Present'}
                </Button>
                <Button variant="outline" onClick={closeFaceCamera} disabled={verifying}>Cancel Challenge</Button>
              </div>
            </div>
          ) : startingFaceChallenge ? (
            <div className="flex items-center gap-3">
              <p role="status" className="text-sm">Starting the camera and requesting a challenge…</p>
              <Button variant="outline" onClick={closeFaceCamera}>Cancel</Button>
            </div>
          ) : demoMode ? (
            <p className="text-sm text-slate-600 dark:text-slate-400">Face check-in is available in the production portal. The public demo uses sample attendance.</p>
          ) : consentQuery.isPending ? (
            <p role="status" className="text-sm text-slate-500">Checking biometric consent and enrollment status…</p>
          ) : consentQuery.isError ? (
            <p role="alert" className="text-sm text-red-600">
              Could not load biometric consent status. <button type="button" className="underline" onClick={() => consentQuery.refetch()}>Retry</button> or use Dynamic QR.
            </p>
          ) : consentQuery.data && consentQuery.data.automaticCheckInAllowed === false ? (
            <div className="space-y-3 rounded-lg border border-amber-200 bg-amber-50 p-4 text-xs text-amber-900 dark:border-amber-900 dark:bg-amber-950/30 dark:text-amber-200">
              <p className="font-semibold">Automatic 2D webcam check-in is restricted by institution policy</p>
              <p>Standard 2D webcams cannot reliably stop clean pre-recorded video replays. Please check in using Dynamic QR or manual/teacher-confirmed classroom attendance.</p>
              <Button size="sm" variant="outline" onClick={() => setTab('qr')}>Switch to Dynamic QR</Button>
            </div>
          ) : consentQuery.data && !consentQuery.data.consented ? (
            <div className="space-y-3 rounded-lg border border-slate-200 bg-slate-50 p-4 text-xs dark:border-slate-800 dark:bg-slate-950">
              <p className="font-semibold">Biometric consent is required before live face verification</p>
              <p className="text-slate-600 dark:text-slate-400">Explicit opt-in consent and face enrollment are managed on Biometrics &amp; Privacy. Non-biometric Dynamic QR check-in is always available.</p>
              <div className="flex flex-wrap gap-2">
                <Link to="/student/biometrics"><Button size="sm">Open Biometrics &amp; Privacy</Button></Link>
                <Button size="sm" variant="outline" onClick={() => setTab('qr')}>Use Dynamic QR Instead</Button>
              </div>
            </div>
          ) : consentQuery.data && !consentQuery.data.faceEnrolled ? (
            <div className="space-y-3 rounded-lg border border-slate-200 bg-slate-50 p-4 text-xs dark:border-slate-800 dark:bg-slate-950">
              <p className="font-semibold">Face enrollment needed</p>
              <p className="text-slate-600 dark:text-slate-400">Your biometric consent is active, but no face samples are enrolled yet.</p>
              <Link to="/student/biometrics"><Button size="sm">Enroll Face Samples</Button></Link>
            </div>
          ) : (
            <Button disabled={!targetSessionId} onClick={startFaceChallenge}>
              Start Liveness Challenge
            </Button>
          )}
        </Card>
      )}
    </div>
  );
}

export function StudentBiometricsPage() {
  const addToast = useAppStore((s) => s.addToast);
  const qc = useQueryClient();
  const [files, setFiles] = useState<File[]>([]);
  const [webcamActive, setWebcamActive] = useState(false);
  const [capturing, setCapturing] = useState(false);
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);

  const consentQuery = useQuery({
    queryKey: ['recognition', 'consent'],
    queryFn: async () =>
      unwrap<{
        studentId: number;
        consented: boolean;
        faceEnrolled: boolean;
        modelVersion: string | null;
      }>(await api.get('/recognition/consent')),
  });

  const guardianLinksQuery = useQuery({
    queryKey: ['student', 'guardian-consent'],
    queryFn: async () =>
      unwrap<Array<{ id: number; parentName: string; parentEmail: string; relationship: string; authorized: boolean; studentConsent: boolean }>>(
        await api.get('/parents/my-consent'),
      ),
  });

  const updateGuardianConsent = async (linkId: number, consent: boolean) => {
    try {
      await api.put(`/parents/my-consent/${linkId}`, null, { params: { consent } });
      addToast({ title: consent ? 'Guardian sharing enabled' : 'Guardian sharing withdrawn', variant: 'info' });
      qc.invalidateQueries({ queryKey: ['student', 'guardian-consent'] });
    } catch (err) {
      addToast({ title: 'Update failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  useEffect(() => () => {
    streamRef.current?.getTracks().forEach((t) => t.stop());
  }, []);

  const startWebcam = async () => {
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'user' } });
      streamRef.current = stream;
      if (videoRef.current) videoRef.current.srcObject = stream;
      setWebcamActive(true);
    } catch {
      addToast({ title: 'Webcam unavailable', description: 'Allow camera permission or upload photos below.', variant: 'error' });
    }
  };

  const stopWebcam = () => {
    streamRef.current?.getTracks().forEach((t) => t.stop());
    streamRef.current = null;
    setWebcamActive(false);
  };

  const captureFromWebcam = async () => {
    const video = videoRef.current;
    if (!video || !video.videoWidth) return;
    setCapturing(true);
    try {
      const canvas = document.createElement('canvas');
      canvas.width = video.videoWidth;
      canvas.height = video.videoHeight;
      const ctx = canvas.getContext('2d');
      const captured: File[] = [];
      for (let i = 0; i < 3; i++) {
        ctx?.drawImage(video, 0, 0);
        const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.9));
        if (blob) captured.push(new File([blob], `webcam-sample-${i + 1}.jpg`, { type: 'image/jpeg' }));
        if (i < 2) await new Promise((r) => setTimeout(r, 250));
      }
      if (captured.length) {
        const fd = new FormData();
        captured.forEach((f) => fd.append('images', f));
        await api.post('/recognition/enroll', fd);
        addToast({ title: 'Face samples captured and enrolled', variant: 'success' });
        stopWebcam();
        qc.invalidateQueries({ queryKey: ['recognition', 'consent'] });
      }
    } catch (err) {
      addToast({ title: 'Webcam enrollment failed', description: extractErrorMessage(err), variant: 'error' });
    } finally {
      setCapturing(false);
    }
  };

  const updateConsent = async (consented: boolean) => {
    try {
      await api.post('/recognition/consent', { consented });
      addToast({ title: consented ? 'Biometric consent granted' : 'Consent revoked & biometrics deleted', variant: 'info' });
      qc.invalidateQueries({ queryKey: ['recognition', 'consent'] });
    } catch (err) {
      addToast({ title: 'Update failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleEnroll = async (e: React.FormEvent) => {
    e.preventDefault();
    if (files.length === 0) return;
    try {
      const fd = new FormData();
      files.forEach((f) => fd.append('images', f));
      await api.post('/recognition/enroll', fd);
      addToast({ title: 'Face enrolled successfully', variant: 'success' });
      setFiles([]);
      qc.invalidateQueries({ queryKey: ['recognition', 'consent'] });
    } catch (err) {
      addToast({ title: 'Enrollment failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const deleteBiometrics = async () => {
    await api.delete('/recognition/biometrics');
    addToast({ title: 'Stored face embeddings deleted', variant: 'info' });
    qc.invalidateQueries({ queryKey: ['recognition', 'consent'] });
  };

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <PageHeader
        title="Biometric Enrollment & Privacy"
        description="Face recognition is strictly opt-in. Non-biometric Dynamic QR check-in is always available."
      />

      <Card className="space-y-4 p-6">
        <div className="flex items-start justify-between gap-4">
          <div className="flex items-start gap-3">
            <ShieldCheck className="mt-0.5 h-5 w-5 text-brand-600" />
            <div>
              <h2 className="text-sm font-semibold">Biometric Processing Consent</h2>
              <p className="mt-1 text-xs text-slate-600 dark:text-slate-400">
                Embeddings are AES-256-GCM encrypted at rest and never shared with external LLM services. You may revoke consent and delete stored data anytime.
              </p>
            </div>
          </div>
          <Button
            variant={consentQuery.data?.consented ? 'danger' : 'primary'}
            size="sm"
            onClick={() => updateConsent(!consentQuery.data?.consented)}
          >
            {consentQuery.data?.consented ? 'Revoke Consent' : 'Grant Consent'}
          </Button>
        </div>

        <div className="rounded-lg border border-slate-200 bg-slate-50 p-3 text-xs dark:border-slate-800 dark:bg-slate-950">
          Status: <strong>{consentQuery.data?.faceEnrolled ? `Enrolled (${consentQuery.data.modelVersion})` : 'Not enrolled'}</strong>
        </div>

        {consentQuery.data?.consented && (
          <div className="space-y-4 border-t border-slate-200 pt-4 dark:border-slate-800">
            <div className="space-y-2">
              <div className="flex flex-wrap gap-2">
                {webcamActive ? (
                  <>
                    <Button type="button" size="sm" disabled={capturing} onClick={captureFromWebcam}>
                      <Camera className="h-3.5 w-3.5" /> {capturing ? 'Capturing...' : 'Capture 3 Samples & Enroll'}
                    </Button>
                    <Button type="button" size="sm" variant="outline" onClick={stopWebcam}>Close Camera</Button>
                  </>
                ) : (
                  <Button type="button" size="sm" variant="outline" onClick={startWebcam}>
                    <Camera className="h-3.5 w-3.5" /> Capture with Webcam
                  </Button>
                )}
              </div>
              <video ref={videoRef} autoPlay playsInline muted className={webcamActive ? 'max-h-64 -scale-x-100 rounded-lg border border-slate-200 dark:border-slate-800' : 'hidden'} />
            </div>

            <form onSubmit={handleEnroll} className="space-y-3 border-t border-slate-100 pt-3 dark:border-slate-800/70">
              <label className="block text-xs font-medium">
                Or upload 1–3 clear frontal face photos (well-lit, single face)
              </label>
              <input
                type="file"
                accept="image/jpeg,image/png"
                multiple
                onChange={(e) => setFiles(Array.from(e.target.files ?? []))}
                className="text-xs"
              />
              <div className="flex flex-wrap gap-2">
                <Button type="submit" disabled={files.length === 0}>Enroll Uploaded Samples</Button>
                {consentQuery.data?.faceEnrolled && (
                  <Button type="button" variant="outline" onClick={deleteBiometrics}>
                    <Trash2 className="h-3.5 w-3.5" /> Delete Biometric Data
                  </Button>
                )}
              </div>
            </form>
          </div>
        )}
      </Card>

      <Card className="space-y-3 p-6">
        <h2 className="text-sm font-semibold">Guardian Attendance Access</h2>
        <p className="text-xs text-slate-600 dark:text-slate-400">
          Authorized parents or guardians linked by your institution can view your attendance summaries only when your consent is enabled. Medical documents and private chats are never shared.
        </p>
        {guardianLinksQuery.data && guardianLinksQuery.data.length > 0 ? (
          <div className="divide-y divide-slate-200 dark:divide-slate-800">
            {guardianLinksQuery.data.map((link) => (
              <div key={link.id} className="flex flex-wrap items-center justify-between gap-3 py-3 text-xs">
                <div>
                  <p className="font-medium text-slate-900 dark:text-white">
                    {link.parentName} <span className="text-slate-500">({link.relationship})</span>
                  </p>
                  <p className="text-slate-500">{link.parentEmail}</p>
                </div>
                <Button
                  size="sm"
                  variant={link.studentConsent ? 'danger' : 'primary'}
                  onClick={() => updateGuardianConsent(link.id, !link.studentConsent)}
                >
                  {link.studentConsent ? 'Withdraw Access' : 'Allow Viewing'}
                </Button>
              </div>
            ))}
          </div>
        ) : (
          <p className="text-xs text-slate-500">No authorized parent or guardian links are currently configured for your account.</p>
        )}
      </Card>
    </div>
  );
}
