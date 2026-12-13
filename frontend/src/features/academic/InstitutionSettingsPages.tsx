import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Button, Card, Input, PageHeader, Select } from '../../components/ui/Primitives';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import { useAppStore } from '../../store/useAppStore';

const PROFILE_KEY = ['institution-profile'];
const POLICY_KEY = ['settings'];

type Profile = {
  name: string;
  code: string;
  institutionType: string;
  address: string | null;
  contactEmail: string | null;
  contactPhone: string | null;
  timezone: string;
  logoUrl: string | null;
};

type Policies = {
  requiredAttendancePercentage: number;
  lateCountsAsPresent: boolean;
  lateWeight: number;
  excusedCountsAsPresent: boolean;
  lateWindowMinutes: number;
  earlyOpeningMinutes: number;
  autoCloseSessions: boolean;
  finalizeUnmarkedAsAbsent: boolean;
  teacherStudentOnboardingEnabled: boolean;
  automaticBiometricCheckInEnabled: boolean;
  qrRotationSeconds: number;
  maxBiometricAttemptsPerSession: number;
  biometricRetentionDays: number;
  documentRetentionDays: number;
  requireAdminMfa: boolean;
  allowParentExcuseView: boolean;
  smtpFromEmail: string | null;
};

const INSTITUTION_TYPES = [
  ['UNIVERSITY', 'University'],
  ['COLLEGE', 'College'],
  ['SCHOOL', 'School'],
  ['TRAINING_CENTER', 'Training center'],
  ['OTHER', 'Other'],
];

export function InstitutionProfilePage() {
  return <><PageHeader title="Institution Profile" description="Manage campus identity, contact information and timezone." /><InstitutionProfileCard /></>;
}

export function AttendancePoliciesPage() {
  return <><PageHeader title="Attendance Policies" description="Manage attendance calculation, check-in windows, permissions and retention." /><AttendancePoliciesCard /></>;
}

export function InstitutionProfileCard({ onSaved }: { onSaved?: () => void }) {
  const query = useQuery({ queryKey: PROFILE_KEY, queryFn: async () => unwrap<Profile>(await api.get('/campus-setup/profile')) });
  return (
    <Card className="p-5">
      {query.isLoading && <p role="status">Loading institution profile…</p>}
      {query.isError && <FormError error={query.error} onRetry={() => query.refetch()} />}
      {query.data && <ProfileForm profile={query.data} onSaved={onSaved} />}
    </Card>
  );
}

function ProfileForm({ profile, onSaved }: { profile: Profile; onSaved?: () => void }) {
  const [draft, setDraft] = useState<Profile>(profile);
  const client = useQueryClient();
  const toast = useAppStore(store => store.addToast);
  const update = (key: keyof Profile, value: string) => setDraft(current => ({ ...current, [key]: value }));
  const save = useMutation({
    mutationFn: async () => unwrap<Profile>(await api.put('/campus-setup/profile', draft)),
    onSuccess: saved => {
      setDraft(saved);
      client.setQueryData(PROFILE_KEY, saved);
      void client.invalidateQueries({ queryKey: ['auth', 'me'] });
      toast({ title: 'Institution profile saved', variant: 'success' });
      onSaved?.();
    },
  });
  return (
    <form className="grid gap-4 md:grid-cols-2" onSubmit={event => { event.preventDefault(); save.mutate(); }}>
      <Input label="Institution name" required maxLength={200} value={draft.name} onChange={e => update('name', e.target.value)} />
      <Input label="Institution code" value={draft.code} readOnly />
      <Select label="Institution type" required value={draft.institutionType} onChange={e => update('institutionType', e.target.value)}>
        {INSTITUTION_TYPES.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
      </Select>
      <Input label="Timezone" required maxLength={64} placeholder="Asia/Kolkata" value={draft.timezone} onChange={e => update('timezone', e.target.value)} />
      <Input label="Institution address" maxLength={300} value={draft.address ?? ''} onChange={e => update('address', e.target.value)} />
      <Input label="Contact email" type="email" maxLength={200} value={draft.contactEmail ?? ''} onChange={e => update('contactEmail', e.target.value)} />
      <Input label="Contact phone" type="tel" maxLength={32} value={draft.contactPhone ?? ''} onChange={e => update('contactPhone', e.target.value)} />
      <Input label="Logo URL (HTTPS)" type="url" maxLength={500} value={draft.logoUrl ?? ''} onChange={e => update('logoUrl', e.target.value)} />
      {profile.logoUrl && <a className="text-sm text-brand-600 underline md:col-span-2" href={profile.logoUrl}
        target="_blank" rel="noopener noreferrer">Open saved institution logo</a>}
      {save.isError && <div className="md:col-span-2"><FormError error={save.error} /></div>}
      <div className="md:col-span-2">
        <Button type="submit" disabled={save.isPending}>{save.isPending ? 'Saving…' : onSaved ? 'Save profile and continue' : 'Save profile'}</Button>
      </div>
    </form>
  );
}

export function AttendancePoliciesCard({ onSaved }: { onSaved?: () => void }) {
  const query = useQuery({ queryKey: POLICY_KEY, queryFn: async () => unwrap<Policies>(await api.get('/settings')) });
  return (
    <Card className="p-5">
      {query.isLoading && <p role="status">Loading attendance policies…</p>}
      {query.isError && <FormError error={query.error} onRetry={() => query.refetch()} />}
      {query.data && <PoliciesForm policies={query.data} onSaved={onSaved} />}
    </Card>
  );
}

const POLICY_NUMBERS = [
  ['requiredAttendancePercentage', 'Required attendance percentage', 10, 100, 0.01],
  ['lateWindowMinutes', 'On-time check-in window (minutes)', 0, 120, 1],
  ['earlyOpeningMinutes', 'Early opening window (minutes)', 0, 120, 1],
  ['lateWeight', 'Late attendance weight', 0, 1, 0.01],
  ['qrRotationSeconds', 'QR rotation (seconds)', 10, 300, 1],
  ['maxBiometricAttemptsPerSession', 'Biometric attempts per session', 1, 10, 1],
  ['biometricRetentionDays', 'Biometric retention (days)', 7, 3650, 1],
  ['documentRetentionDays', 'Document retention (days)', 7, 3650, 1],
] as const;

const POLICY_TOGGLES = [
  ['lateCountsAsPresent', 'Give late attendance credit'],
  ['excusedCountsAsPresent', 'Give excused attendance credit'],
  ['autoCloseSessions', 'Automatically close sessions'],
  ['finalizeUnmarkedAsAbsent', 'Finalize unmarked attendance as absent'],
  ['teacherStudentOnboardingEnabled', 'Allow authorized teachers to manage students'],
  ['automaticBiometricCheckInEnabled', 'Allow 2D webcam automatic face check-in (use only in supervised classrooms; 2D RGB cameras cannot prevent clean HD video replay)'],
] as const;

function PoliciesForm({ policies, onSaved }: { policies: Policies; onSaved?: () => void }) {
  const [draft, setDraft] = useState(policies);
  const [emptyNumbers, setEmptyNumbers] = useState<Partial<Record<(typeof POLICY_NUMBERS)[number][0], boolean>>>({});
  const client = useQueryClient();
  const toast = useAppStore(store => store.addToast);
  const save = useMutation({
    mutationFn: async () => unwrap<Policies>(await api.put('/settings', draft)),
    onSuccess: result => {
      setDraft(result);
      client.setQueryData(POLICY_KEY, result);
      toast({ title: 'Attendance policies saved', variant: 'success' });
      onSaved?.();
    },
  });
  return (
    <form className="grid gap-4 sm:grid-cols-2" onSubmit={event => { event.preventDefault(); save.mutate(); }}>
      {POLICY_NUMBERS.map(([key, label, min, max, step]) => (
        <Input key={key} label={label} type="number" min={min} max={max} step={step} required
          value={emptyNumbers[key] ? '' : draft[key]}
          onChange={event => {
            const value = event.target.value;
            setEmptyNumbers(current => ({ ...current, [key]: value === '' }));
            if (value !== '') setDraft(current => ({ ...current, [key]: Number(value) }));
          }}
        />
      ))}
      {POLICY_TOGGLES.map(([key, label]) => (
        <label className="flex items-center gap-2 text-sm" key={key}>
          <input type="checkbox" checked={draft[key]}
            onChange={event => setDraft(current => ({ ...current, [key]: event.target.checked }))} /> {label}
        </label>
      ))}
      <p className="text-sm text-slate-500 sm:col-span-2">Individual biometric enrollment requires student consent. Students can use other available check-in methods.</p>
      {save.isError && <div className="sm:col-span-2"><FormError error={save.error} /></div>}
      <div className="sm:col-span-2">
        <Button type="submit" disabled={save.isPending}>{save.isPending ? 'Saving…' : onSaved ? 'Save policies and continue' : 'Save policies'}</Button>
      </div>
    </form>
  );
}

function FormError({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  return <div className="flex flex-wrap items-center gap-3 text-sm text-red-600" role="alert">
    {extractErrorMessage(error)}
    {onRetry && <Button variant="outline" onClick={onRetry}>Retry</Button>}
  </div>;
}
