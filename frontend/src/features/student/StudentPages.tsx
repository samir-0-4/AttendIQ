import React, { useEffect, useRef, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { BarChart, Bar, XAxis, YAxis, Tooltip, ResponsiveContainer, ReferenceLine } from 'recharts';
import jsQR from 'jsqr';
import { Camera, QrCode, ShieldCheck, Trash2, TrendingUp } from 'lucide-react';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import { useAppStore } from '../../store/useAppStore';
import { Button, Card, Input, PageHeader, Select, StatMetric, StatusBadge } from '../../components/ui/Primitives';
import type { AttendanceRecord, LectureSession, PredictionResult, StudentAttendanceSummary } from '../../types/api';

export function StudentDashboard() {
  const addToast = useAppStore((s) => s.addToast);
  const qc = useQueryClient();

  const summaryQuery = useQuery({
    queryKey: ['student', 'summary'],
    queryFn: async () => unwrap<StudentAttendanceSummary>(await api.get('/attendance/my/summary')),
  });

  const historyQuery = useQuery({
    queryKey: ['student', 'history'],
    queryFn: async () => unwrap<AttendanceRecord[]>(await api.get('/attendance/my/history')),
  });

  const predictionQuery = useQuery({
    queryKey: ['student', 'prediction'],
    queryFn: async () => unwrap<PredictionResult>(await api.get('/predictions/my')),
  });

  const sessionsQuery = useQuery({
    queryKey: ['lecture-sessions'],
    queryFn: async () => unwrap<LectureSession[]>(await api.get('/lecture-sessions')),
  });

  const [corrSessionId, setCorrSessionId] = useState<number | null>(null);
  const [corrReason, setCorrReason] = useState('');

  const summary = summaryQuery.data;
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
        title="Student Attendance Hub"
        description="Track subject-wise attendance, verify live sessions, and monitor risk forecasts."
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

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatMetric
          label="Overall Attendance"
          value={summary ? `${summary.overallPercentage.toFixed(1)}%` : '—'}
          subtext={summary ? `Target: ${summary.requiredPercentage}%` : undefined}
          tone={summary?.belowThreshold ? 'danger' : 'success'}
        />
        <StatMetric
          label="Attended Lectures"
          value={summary ? summary.presentCount + summary.lateCount + summary.excusedCount : 0}
          subtext={summary ? `Out of ${summary.totalLectures} conducted` : undefined}
        />
        <StatMetric
          label="Projected Semester %"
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

  const [tab, setTab] = useState<'qr' | 'face'>('qr');
  const [qrToken, setQrToken] = useState('');
  const [scanningQr, setScanningQr] = useState(false);

  const [selectedSessionId, setSelectedSessionId] = useState<number | null>(null);
  const [challenge, setChallenge] = useState<{ nonce: string; challengeType: string; instruction: string } | null>(null);
  const [verifying, setVerifying] = useState(false);

  const qrVideoRef = useRef<HTMLVideoElement | null>(null);
  const faceVideoRef = useRef<HTMLVideoElement | null>(null);

  const sessionsQuery = useQuery({
    queryKey: ['lecture-sessions'],
    queryFn: async () => unwrap<LectureSession[]>(await api.get('/lecture-sessions')),
  });

  const openSessions = (sessionsQuery.data ?? []).filter((s) => s.status === 'OPEN');
  const targetSessionId = selectedSessionId ?? openSessions[0]?.id ?? null;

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

    navigator.mediaDevices
      .getUserMedia({ video: { facingMode: 'environment' } })
      .then((s) => {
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
        addToast({ title: 'Camera unavailable; paste QR token manually.', variant: 'info' });
        setScanningQr(false);
      });

    return () => {
      cancelAnimationFrame(rafId);
      stream?.getTracks().forEach((t) => t.stop());
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [scanningQr]);

  const startFaceChallenge = async () => {
    if (!targetSessionId) return;
    try {
      const ch = unwrap<{ nonce: string; challengeType: string; instruction: string }>(
        await api.post('/recognition/liveness/challenge', { lectureSessionId: targetSessionId }),
      );
      setChallenge(ch);
      const stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'user' } });
      if (faceVideoRef.current) faceVideoRef.current.srcObject = stream;
    } catch (err) {
      addToast({ title: 'Cannot start verification', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const captureAndVerifyFrames = async () => {
    if (!challenge || !faceVideoRef.current) return;
    setVerifying(true);
    try {
      const frames: Blob[] = [];
      const canvas = document.createElement('canvas');
      canvas.width = 480;
      canvas.height = 360;
      const ctx = canvas.getContext('2d')!;
      for (let i = 0; i < 3; i++) {
        ctx.drawImage(faceVideoRef.current, 0, 0, canvas.width, canvas.height);
        const blob = await new Promise<Blob | null>((res) => canvas.toBlob(res, 'image/jpeg', 0.9));
        if (blob) frames.push(blob);
        await new Promise((r) => setTimeout(r, 450));
      }
      const fd = new FormData();
      fd.append('nonce', challenge.nonce);
      frames.forEach((b, idx) => fd.append('frames', b, `frame_${idx}.jpg`));
      const res = unwrap<{ verified: boolean; message: string }>(await api.post('/recognition/live-verify', fd));
      if (res.verified) {
        addToast({ title: 'Verified!', description: res.message, variant: 'success' });
        setChallenge(null);
        qc.invalidateQueries({ queryKey: ['student'] });
      } else {
        addToast({ title: 'Verification failed', description: res.message, variant: 'error' });
      }
    } catch (err) {
      addToast({ title: 'Verification error', description: extractErrorMessage(err), variant: 'error' });
    } finally {
      setVerifying(false);
    }
  };

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <PageHeader
        title="Lecture Check-In"
        description="Verify attendance via rotating QR code or opt-in challenge-response face verification."
      />

      <div className="flex gap-2">
        <Button variant={tab === 'qr' ? 'primary' : 'outline'} onClick={() => setTab('qr')}>
          <QrCode className="h-4 w-4" /> Dynamic QR Check-In
        </Button>
        <Button variant={tab === 'face' ? 'primary' : 'outline'} onClick={() => setTab('face')}>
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
          >
            {openSessions.length === 0 && <option value="">No open sessions currently</option>}
            {openSessions.map((s) => (
              <option key={s.id} value={s.id}>
                {s.subjectCode} · {s.subjectName} ({s.startTime.slice(0, 5)})
              </option>
            ))}
          </Select>

          {challenge ? (
            <div className="space-y-3">
              <div className="rounded-lg border border-brand-200 bg-brand-50 p-3 text-xs font-medium text-brand-900 dark:border-brand-900 dark:bg-brand-950/30 dark:text-brand-200">
                Challenge ({challenge.challengeType}): {challenge.instruction}
              </div>
              <video ref={faceVideoRef} autoPlay playsInline muted className="aspect-video w-full rounded-lg bg-slate-950" />
              <Button onClick={captureAndVerifyFrames} disabled={verifying}>
                {verifying ? 'Capturing & Verifying...' : 'Complete Challenge & Mark Present'}
              </Button>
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
          <form onSubmit={handleEnroll} className="space-y-3 border-t border-slate-200 pt-4 dark:border-slate-800">
            <label className="block text-xs font-medium">
              Upload 1–3 clear frontal face photos (well-lit, single face)
            </label>
            <input
              type="file"
              accept="image/jpeg,image/png"
              multiple
              onChange={(e) => setFiles(Array.from(e.target.files ?? []))}
              className="text-xs"
            />
            <div className="flex flex-wrap gap-2">
              <Button type="submit" disabled={files.length === 0}>Enroll Face Samples</Button>
              {consentQuery.data?.faceEnrolled && (
                <Button type="button" variant="outline" onClick={deleteBiometrics}>
                  <Trash2 className="h-3.5 w-3.5" /> Delete Biometric Data
                </Button>
              )}
            </div>
          </form>
        )}
      </Card>
    </div>
  );
}
