import { useDeferredValue, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Button, Card, EmptyState, Input, PageHeader, Select, Skeleton } from '../../components/ui/Primitives';
import { useAuth } from '../../hooks/useAuth';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import { useAppStore } from '../../store/useAppStore';
import { listPeople } from './peopleApi';

interface GuardianLink {
  id: number;
  parentId: number;
  parentName: string;
  parentEmail: string;
  studentId: number;
  studentName: string;
  rollNumber: string;
  relationship: string;
  authorized: boolean;
  studentConsent: boolean;
}

const relationshipOptions = ['Parent', 'Mother', 'Father', 'Legal guardian', 'Other guardian'];

export function GuardianLinks({ parentId }: { parentId: number }) {
  const cache = useQueryClient();
  const toast = useAppStore((state) => state.addToast);
  const [search, setSearch] = useState('');
  const [studentId, setStudentId] = useState('');
  const [relationship, setRelationship] = useState(relationshipOptions[0]);
  const [verified, setVerified] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const query = useDeferredValue(search.trim());
  const students = useQuery({
    queryKey: ['guardian-students', query],
    queryFn: () => listPeople({ role: 'STUDENT', query, size: 25 }),
    enabled: query.length > 0,
  });
  const links = useQuery({
    queryKey: ['guardian-links', parentId],
    queryFn: async () => unwrap<GuardianLink[]>(await api.get('/parents/links', { params: { parentId } })),
  });

  async function update(student: number, relation: string, authorized: boolean) {
    setBusy(true);
    setError('');
    try {
      await api.post('/parents/links', { parentId, studentId: student, relationship: relation, authorized });
      toast({ title: authorized ? 'Relationship verified. Student consent is required.' : 'Guardian access revoked', variant: 'success' });
      void cache.invalidateQueries({ queryKey: ['guardian-links', parentId] });
      setStudentId('');
      setSearch('');
      setVerified(false);
    } catch (failure) {
      setError(extractErrorMessage(failure));
    } finally {
      setBusy(false);
    }
  }

  return <section className="space-y-4 border-t border-slate-200 pt-4 dark:border-slate-800">
    <h3 className="font-semibold">Linked students</h3>
    <p className="text-sm text-slate-600 dark:text-slate-400">Confirm each relationship. The student then chooses whether to share attendance from Guardian Access.</p>
    {links.isPending && <Skeleton className="h-12" />}
    {links.isError && <p role="alert" className="text-sm text-red-600">{extractErrorMessage(links.error)}</p>}
    {!!links.data?.length && <ul className="divide-y divide-slate-200 dark:divide-slate-800">
      {links.data.map((link) => <li key={link.id} className="flex flex-wrap items-center justify-between gap-2 py-3 text-sm">
        <div><p className="font-medium">{link.studentName} · {link.rollNumber}</p>
          <p className="text-xs text-slate-500">{link.relationship} · {link.authorized ? link.studentConsent ? 'Consent granted' : 'Pending student consent' : 'Access revoked'}</p></div>
        {link.authorized && <Button variant="outline" size="sm" disabled={busy} onClick={() => {
          if (window.confirm(`Revoke guardian access to ${link.studentName}’s attendance?`)) void update(link.studentId, link.relationship, false);
        }}>Revoke link</Button>}
      </li>)}
    </ul>}
    <form className="grid items-end gap-3 md:grid-cols-2" onSubmit={(event) => { event.preventDefault(); void update(Number(studentId), relationship, true); }}>
      <Input label="Find a student by name, email, or roll number" value={search} onChange={(event) => { setSearch(event.target.value); setStudentId(''); }} />
      <Select label="Student" required value={studentId} onChange={(event) => setStudentId(event.target.value)}>
        <option value="">{students.isFetching ? 'Searching…' : 'Choose student'}</option>
        {students.data?.content.filter((person) => !!person.profileId).map((person) => <option key={person.id} value={person.profileId ?? ''}>{person.fullName} · {person.identifier}</option>)}
      </Select>
      <Select label="Relationship" value={relationship} onChange={(event) => setRelationship(event.target.value)}>
        {relationshipOptions.map((item) => <option key={item}>{item}</option>)}
      </Select>
      <label className="flex items-center gap-2 self-center text-sm"><input type="checkbox" required checked={verified} onChange={(event) => setVerified(event.target.checked)} /> I have verified this guardian’s relationship.</label>
      <div><Button type="submit" disabled={!studentId || !verified || busy}>{busy ? 'Saving…' : 'Verify relationship'}</Button></div>
      {(error || students.isError) && <p role="alert" className="text-sm text-red-600">{error || extractErrorMessage(students.error)}</p>}
    </form>
  </section>;
}

export function StudentGuardianAccessPage() {
  const { user } = useAuth();
  const cache = useQueryClient();
  const toast = useAppStore((state) => state.addToast);
  const [busyId, setBusyId] = useState<number | null>(null);
  const [error, setError] = useState('');
  const key = ['student-guardian-access', user?.id];
  const links = useQuery({
    queryKey: key,
    queryFn: async () => unwrap<GuardianLink[]>(await api.get('/parents/my-consent')),
  });

  async function consent(link: GuardianLink) {
    const grant = !link.studentConsent;
    if (grant && !window.confirm(`Share your attendance records with ${link.parentName}?`)) return;
    setBusyId(link.id);
    setError('');
    try {
      await api.put(`/parents/my-consent/${link.id}`, null, { params: { consent: grant } });
      await cache.invalidateQueries({ queryKey: key });
      toast({ title: grant ? 'Attendance sharing approved' : 'Attendance sharing withdrawn', variant: 'success' });
    } catch (failure) {
      setError(extractErrorMessage(failure));
    } finally {
      setBusyId(null);
    }
  }

  return <div className="space-y-4">
    <PageHeader title="Guardian access" description="Choose which institution-verified guardians can view your attendance." />
    {links.isPending && <Skeleton className="h-24" />}
    {(error || links.isError) && <p role="alert" className="text-sm text-red-600">{error || extractErrorMessage(links.error)}</p>}
    {links.data?.length === 0 && <EmptyState title="No guardian links" description="Your institution can verify and add a relationship for you to review here." />}
    {links.data?.map((link) => <Card key={link.id} className="flex flex-wrap items-center justify-between gap-3 p-4">
      <div><h2 className="font-semibold">{link.parentName}</h2><p className="text-sm text-slate-500">{link.parentEmail} · {link.relationship}</p>
        <p className="mt-1 text-sm">{link.studentConsent ? 'Attendance sharing active' : 'Attendance sharing inactive'}</p></div>
      <Button variant={link.studentConsent ? 'outline' : 'primary'} disabled={busyId !== null} onClick={() => void consent(link)}>
        {busyId === link.id ? 'Saving…' : link.studentConsent ? 'Withdraw access' : 'Grant access'}
      </Button>
    </Card>)}
  </div>;
}
