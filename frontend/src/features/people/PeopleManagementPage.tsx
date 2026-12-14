import { useDeferredValue, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Button, Card, EmptyState, Input, PageHeader, Select, Skeleton } from '../../components/ui/Primitives';
import { useAuth } from '../../hooks/useAuth';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import { useAppStore } from '../../store/useAppStore';
import { GuardianLinks } from './GuardianLinks';
import { StudentImport } from './StudentImport';
import { formatStatus, listPeople } from './peopleApi';
import type { AccessAction, AcademicDepartment, AcademicSection, AccountStatus, ActivationMethod, Capabilities, Person, PersonRole, ProvisionedCredentials, ProvisioningResult } from './peopleApi';

export type PeopleKind = 'teachers' | 'students' | 'parents' | 'invitations';
const screens = {
  teachers: { role: 'TEACHER', name: 'Teachers', single: 'teacher', description: 'Manage teacher profiles, access and student onboarding permissions.' },
  students: { role: 'STUDENT', name: 'Students', single: 'student', description: 'Create accounts, review class placements and manage student access.' },
  parents: { role: 'PARENT', name: 'Parents and guardians', single: 'guardian', description: 'Manage guardian accounts and verify their relationships to students.' },
  invitations: { role: undefined, name: 'Account invitations', single: 'account', description: 'Review pending activations, temporary passwords and legacy membership.' },
} satisfies Record<PeopleKind, { role?: PersonRole; name: string; single: string; description: string }>;

type StatusFilter = AccountStatus | 'ALL' | 'REVIEW_REQUIRED';
const pageStatus: StatusFilter[] = ['ALL', 'ACTIVE', 'PENDING', 'TEMPORARY', 'DISABLED', 'ARCHIVED', 'REVIEW_REQUIRED'];

export function PeopleManagementPage({ kind }: { kind: PeopleKind }) {
  return <PeopleDirectory key={kind} kind={kind} />;
}

function PeopleDirectory({ kind }: { kind: PeopleKind }) {
  const screen = screens[kind];
  const { user } = useAuth();
  const cache = useQueryClient();
  const toast = useAppStore((state) => state.addToast);
  const admin = user?.role === 'ADMIN';
  const [search, setSearch] = useState('');
  const [status, setStatus] = useState<StatusFilter>(kind === 'invitations' ? 'PENDING' : 'ALL');
  const [departmentId, setDepartmentId] = useState('');
  const [sectionId, setSectionId] = useState('');
  const [sort, setSort] = useState('name');
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState<Person | 'new' | null>(null);
  const [selected, setSelected] = useState<Person | null>(null);
  const [importOpen, setImportOpen] = useState(false);
  const [credentials, setCredentials] = useState<ProvisionedCredentials[]>([]);
  const [message, setMessage] = useState('');
  const [actionBusy, setActionBusy] = useState(false);
  const [resetMethod, setResetMethod] = useState<ActivationMethod>('TEMPORARY_PASSWORD');
  const query = useDeferredValue(search.trim());

  const capabilities = useQuery({
    queryKey: ['people-capabilities', user?.id],
    queryFn: async () => unwrap<Capabilities>(await api.get('/people/capabilities')),
    enabled: !!user,
  });
  const teacherScope = !admin && !!capabilities.data?.canManageStudents;
  const allowed = !!user && (admin || teacherScope);
  const departments = useQuery({
    queryKey: ['people-departments', user?.institutionId],
    queryFn: async () => unwrap<AcademicDepartment[]>(await api.get('/departments')),
    enabled: allowed && admin && (kind === 'teachers' || kind === 'students'),
  });
  const sections = useQuery({
    queryKey: ['people-sections', user?.id],
    queryFn: async () => unwrap<AcademicSection[]>(await api.get('/class-sections')),
    enabled: allowed && kind === 'students',
  });
  const people = useQuery({
    queryKey: ['people', user?.id, kind, query, page, status, departmentId, sectionId, sort],
    queryFn: () => listPeople({
      role: screen.role,
      status,
      query,
      departmentId: departmentId ? Number(departmentId) : undefined,
      sectionId: sectionId ? Number(sectionId) : undefined,
      page,
      newestFirst: sort === 'recent',
    }),
    enabled: allowed,
  });

  async function action(task: AccessAction, person: Person) {
    const confirmations: Partial<Record<AccessAction, string>> = {
      RESET_ACCESS: 'Reset credentials and end all active sessions for this account?',
      REVOKE_SESSIONS: 'End all active sessions for this account?',
      DISABLE: 'Deactivate this account and end its active sessions?',
      ARCHIVE: 'Archive this account? Its academic and attendance records will be retained.',
      VERIFY_MEMBERSHIP: 'Confirm that you verified this person’s identity, role, and institutional membership?',
    };
    const confirmation = confirmations[task];
    if (confirmation && !window.confirm(confirmation)) return;
    setMessage('');
    setActionBusy(true);
    try {
      const result = unwrap<ProvisioningResult>(await api.post(`/people/${person.id}/actions`, {
        action: task,
        activationMethod: task === 'RESET_ACCESS' ? resetMethod : undefined,
      }));
      setSelected(result.account);
      if (result.credentials) setCredentials([result.credentials]);
      toast({ title: task === 'RESEND_INVITATION' ? 'Invitation submitted to email service' : 'Account updated', variant: 'success' });
      void cache.invalidateQueries({ queryKey: ['people'] });
    } catch (error) {
      setMessage(extractErrorMessage(error));
    } finally {
      setActionBusy(false);
    }
  }

  if (capabilities.isPending && !admin) return <Skeleton className="h-24" />;
  if (capabilities.isError && !admin) return <p role="alert">{extractErrorMessage(capabilities.error)}</p>;
  if (!allowed) return <EmptyState title="Student onboarding is restricted" description="An administrator can enable teacher onboarding in Attendance Policies and grant you permission from Teachers." />;

  const activeDepartments = (departments.data || []).filter((department) => !department.archived);
  const activeSections = (sections.data || []).filter((section) => !section.archived);
  const lookupError = departments.error || sections.error;

  return (
    <div className="space-y-5">
      <PageHeader title={screen.name} description={screen.description} actions={screen.role && <>
        {kind === 'students' && admin && <Button variant="outline" onClick={() => { setImportOpen(!importOpen); setEditing(null); }}>Import students</Button>}
        <Button onClick={() => { setEditing('new'); setImportOpen(false); setSelected(null); }}>Add {screen.single}</Button>
      </>} />
      {lookupError && <p role="alert" className="text-sm text-red-600">{extractErrorMessage(lookupError)}</p>}
      {credentials.length > 0 && <CredentialsPanel credentials={credentials} onDismiss={() => setCredentials([])} />}
      {editing && screen.role && <PersonForm key={editing === 'new' ? 'new' : editing.id} role={screen.role}
        person={editing === 'new' ? undefined : editing} departments={activeDepartments} sections={activeSections}
        emailAvailable={capabilities.data?.mailConfigured ?? false} onCancel={() => setEditing(null)}
        onSave={(saved, issued) => {
          setEditing(null);
          setSelected(saved);
          if (issued) setCredentials([issued]);
          toast({ title: issued ? 'Temporary access created' : 'Profile saved', variant: 'success' });
          void cache.invalidateQueries({ queryKey: ['people'] });
        }} />}
      {importOpen && <StudentImport sections={activeSections} emailAvailable={capabilities.data?.mailConfigured ?? false}
        onClose={() => setImportOpen(false)} onImported={(issued) => {
          setCredentials(issued);
          void cache.invalidateQueries({ queryKey: ['people'] });
        }} />}
      <Card className="space-y-4 p-4">
        <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-4">
          <Input label="Search" value={search} placeholder="Name, email, or ID" onChange={(event) => { setSearch(event.target.value); setPage(0); }} />
          <Select label="Account status" value={status} onChange={(event) => { setStatus(event.target.value as StatusFilter); setPage(0); }}>
            {pageStatus.map((value) => <option key={value} value={value}>{value === 'REVIEW_REQUIRED' ? 'Membership review required' : formatStatus(value)}</option>)}
          </Select>
          {activeDepartments.length > 0 && <Select label="Department" value={departmentId} onChange={(event) => { setDepartmentId(event.target.value); setPage(0); }}>
            <option value="">All departments</option>{activeDepartments.map((department) => <option value={department.id} key={department.id}>{department.name}</option>)}
          </Select>}
          {activeSections.length > 0 && <Select label="Class section" value={sectionId} onChange={(event) => { setSectionId(event.target.value); setPage(0); }}>
            <option value="">All sections</option>{activeSections.map((section) => <option value={section.id} key={section.id}>{section.name}</option>)}
          </Select>}
          <Select label="Sort by" value={sort} onChange={(event) => { setSort(event.target.value); setPage(0); }}>
            <option value="name">Name</option><option value="recent">Newest first</option>
          </Select>
        </div>
        {people.isPending && <Skeleton className="h-28" />}
        {people.isError && <p role="alert" className="text-sm text-red-600">{extractErrorMessage(people.error)}</p>}
        {people.data && (people.data.content.length ? <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead><tr className="border-b border-slate-200 dark:border-slate-700">
              <th scope="col" className="p-2 font-medium">Name and login</th>
              <th scope="col" className="p-2 font-medium">{kind === 'invitations' ? 'Role' : 'Identifier'}</th>
              <th scope="col" className="p-2 font-medium">Status</th><th scope="col" className="p-2"><span className="sr-only">Actions</span></th>
            </tr></thead>
            <tbody>{people.data.content.map((person) => <tr key={person.id} className="border-b border-slate-100 dark:border-slate-800">
              <th scope="row" className="p-2 font-medium">{person.fullName}<span className="block text-xs font-normal text-slate-500">{person.email}</span></th>
              <td className="p-2">{kind === 'invitations' ? formatStatus(person.role) : (person.identifier ?? '—')}</td>
              <td className="p-2">{formatStatus(person.status)}{person.locked && <span className="block text-xs text-amber-700">Locked</span>}</td>
              <td className="p-2 text-right"><Button size="sm" variant="outline" aria-label={`View details for ${person.fullName}`} onClick={() => { setSelected(person); setEditing(null); setMessage(''); }}>Details</Button></td>
            </tr>)}</tbody>
          </table>
        </div> : <EmptyState title={`No ${kind === 'invitations' ? 'accounts' : screen.name.toLowerCase()} match these filters`}
          description={kind === 'teachers' ? 'Add your first teacher to assign subjects and build the timetable.' : 'Change your filters or return to the full directory.'} />)}
        {!!people.data?.totalPages && <div className="flex flex-wrap items-center justify-between gap-3 text-sm">
          <span>Page {page + 1} of {people.data.totalPages} · {people.data.totalElements} accounts</span>
          <div className="flex gap-2"><Button size="sm" variant="outline" onClick={() => setPage((value) => value - 1)} disabled={page === 0}>Previous</Button>
            <Button size="sm" variant="outline" onClick={() => setPage((value) => value + 1)} disabled={people.data.last}>Next</Button></div>
        </div>}
      </Card>
      {selected && !editing && <Card className="space-y-4 p-4 sm:p-5">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div><h2 className="text-lg font-semibold">{selected.fullName}</h2><p className="text-sm text-slate-500">{selected.email}</p></div>
          <Button variant="ghost" onClick={() => setSelected(null)}>Close details</Button>
        </div>
        <dl className="grid gap-3 text-sm sm:grid-cols-2 lg:grid-cols-3">
          <Detail name="Access" value={formatStatus(selected.status)} />
          <Detail name="Membership" value={selected.membershipReviewStatus === 'VERIFIED' ? 'Verified' : 'Needs administrator review'} />
          <Detail name="Phone" value={selected.phone} /><Detail name="Department" value={selected.departmentName} />
          {selected.role === 'TEACHER' && <><Detail name="Designation" value={selected.designation} /><Detail name="Employment" value={selected.employmentStatus && formatStatus(selected.employmentStatus)} />
            <Detail name="Student onboarding" value={selected.studentManagementAllowed ? 'Permission granted' : 'Permission withheld'} /></>}
          {selected.role === 'STUDENT' && <><Detail name="Admission number" value={selected.admissionNumber} /><Detail name="Admission date" value={selected.admissionDate} />
            <Detail name="Enrollment" value={selected.enrollmentStatus && formatStatus(selected.enrollmentStatus)} />
            <Detail name="Class placement" value={selected.sections.map((section) => [section.name, section.course, section.semester, section.academicYear].filter(Boolean).join(' · ')).join(', ')} /></>}
          {selected.role === 'PARENT' && <Detail name="Occupation" value={selected.occupation} />}
        </dl>
        {message && <p role="alert" className="text-sm text-red-600">{message}</p>}
        {admin && selected.status !== 'ARCHIVED' && <div className="space-y-3">
          <div className="flex flex-wrap gap-2">
            {kind !== 'invitations' && <Button size="sm" variant="outline" onClick={() => setEditing(selected)}>Edit profile</Button>}
            {selected.role === 'TEACHER' && <Link className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium dark:border-slate-700" to="/admin/academic/teacher-assignments">Teacher assignments</Link>}
            {selected.role === 'STUDENT' && <Link className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium dark:border-slate-700" to="/admin/academic/student-enrollments">Student enrollments</Link>}
            {selected.membershipReviewStatus === 'REVIEW_REQUIRED' && <Button size="sm" variant="outline" disabled={actionBusy} onClick={() => void action('VERIFY_MEMBERSHIP', selected)}>Verify membership</Button>}
            {selected.status === 'PENDING' && capabilities.data?.mailConfigured && <Button size="sm" variant="outline" disabled={actionBusy} onClick={() => void action('RESEND_INVITATION', selected)}>Resend invitation</Button>}
            {selected.locked && <Button size="sm" variant="outline" disabled={actionBusy} onClick={() => void action('UNLOCK', selected)}>Unlock</Button>}
            <Button size="sm" variant="outline" disabled={actionBusy} onClick={() => void action('REVOKE_SESSIONS', selected)}>Revoke sessions</Button>
            {selected.status === 'DISABLED' ? <Button size="sm" variant="outline" disabled={actionBusy} onClick={() => void action('ENABLE', selected)}>Enable sign-in</Button> :
              <Button size="sm" variant="outline" disabled={actionBusy} onClick={() => void action('DISABLE', selected)}>Deactivate</Button>}
            <Button size="sm" variant="danger" disabled={actionBusy} onClick={() => void action('ARCHIVE', selected)}>Archive</Button>
          </div>
          <div className="flex flex-wrap items-end gap-2">
            <Select label="Reset access method" value={resetMethod} onChange={(event) => setResetMethod(event.target.value as ActivationMethod)}>
              <option value="TEMPORARY_PASSWORD">Temporary password</option>
              {capabilities.data?.mailConfigured && <option value="EMAIL_INVITATION">Email invitation</option>}
            </Select>
            <Button variant="outline" disabled={actionBusy} onClick={() => void action('RESET_ACCESS', selected)}>Reset access</Button>
          </div>
        </div>}
        {admin && selected.role === 'PARENT' && selected.profileId && selected.status !== 'ARCHIVED' && <GuardianLinks key={selected.profileId} parentId={selected.profileId} />}
      </Card>}
    </div>
  );
}

function Detail({ name, value }: { name: string; value?: string | null }) {
  return <div><dt className="text-xs text-slate-500">{name}</dt><dd>{value || '—'}</dd></div>;
}

function PersonForm({ role, person, departments, sections, emailAvailable, onCancel, onSave }: {
  role: PersonRole;
  person?: Person;
  departments: AcademicDepartment[];
  sections: AcademicSection[];
  emailAvailable: boolean;
  onCancel: () => void;
  onSave: (person: Person, credentials?: ProvisionedCredentials) => void;
}) {
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState('');
  const [selectedSection, setSelectedSection] = useState('');
  const section = sections.find((item) => item.id === Number(selectedSection));
  const hasConfiguration = !!person || role === 'PARENT' || (role === 'STUDENT' ? sections.length > 0 : departments.length > 0);

  async function save(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const text = (name: string) => String(data.get(name) ?? '').trim();
    const number = (name: string) => text(name) ? Number(text(name)) : undefined;
    const payload = {
      fullName: text('fullName'), email: text('email'), phone: text('phone'), identifier: text('identifier'),
      departmentId: number('departmentId'), designation: text('designation'),
      employmentStatus: text('employmentStatus') || undefined, studentManagementAllowed: data.has('studentManagementAllowed'),
      sectionId: number('sectionId'), admissionNumber: text('admissionNumber'), admissionDate: text('admissionDate') || undefined,
      enrollmentStatus: text('enrollmentStatus') || undefined, occupation: text('occupation'), activationMethod: text('activationMethod') || undefined,
    };
    if (payload.employmentStatus === 'FORMER' && !window.confirm('Archive this former teacher and end their access?')) return;
    if (payload.enrollmentStatus && payload.enrollmentStatus !== 'ACTIVE' && payload.enrollmentStatus !== person?.enrollmentStatus
      && !window.confirm('End the active enrollment and deactivate this account? Attendance history will be retained.')) return;
    setMessage('');
    setSaving(true);
    try {
      if (person) onSave(unwrap<Person>(await api.put(`/people/${person.id}`, payload)));
      else {
        const result = unwrap<ProvisioningResult>(await api.post(`/people/${role}`, payload));
        onSave(result.account, result.credentials ?? undefined);
      }
    } catch (error) {
      setMessage(extractErrorMessage(error));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Card className="p-4 sm:p-5">
      <h2 className="mb-4 text-lg font-semibold">{person ? 'Edit profile' : `Add ${role === 'PARENT' ? 'guardian' : role.toLowerCase()}`}</h2>
      {!hasConfiguration && <p role="status" className="mb-4 text-sm">{role === 'STUDENT' ? 'Create or assign an active class section before adding students.' : 'Create an active department before adding teachers.'}</p>}
      <form className="grid gap-4 sm:grid-cols-2" onSubmit={save}>
        <Input name="fullName" label="Full name" required minLength={2} maxLength={150} defaultValue={person?.fullName} />
        <Input name="email" label="Login email" type="email" required maxLength={200} readOnly={!!person} defaultValue={person?.email} />
        <Input name="phone" label="Phone (optional)" type="tel" maxLength={32} defaultValue={person?.phone ?? ''} />
        {role === 'TEACHER' && <>
          <Input name="identifier" label="Employee ID" required maxLength={64} defaultValue={person?.identifier ?? ''} />
          <Select name="departmentId" label="Department" required defaultValue={person?.departmentId ?? ''}>
            <option value="">Choose department</option>{departments.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
          </Select>
          <Input name="designation" label="Designation" required maxLength={100} defaultValue={person?.designation ?? ''} />
          <Select name="employmentStatus" label="Employment status" defaultValue={person?.employmentStatus ?? 'ACTIVE'}>
            <option value="ACTIVE">Active</option><option value="ON_LEAVE">On leave</option>{person && <option value="FORMER">Former</option>}
          </Select>
          <label className="flex items-center gap-2 text-sm"><input type="checkbox" name="studentManagementAllowed" defaultChecked={person?.studentManagementAllowed} /> Allow onboarding in assigned sections when enabled in Attendance Policies</label>
        </>}
        {role === 'STUDENT' && <>
          <Input name="identifier" label="Roll number" required maxLength={64} defaultValue={person?.identifier ?? ''} />
          <Input name="admissionNumber" label="Admission number" required maxLength={64} defaultValue={person?.admissionNumber ?? ''} />
          <Input name="admissionDate" label="Admission date" type="date" required defaultValue={person?.admissionDate ?? ''} />
          {person ? <Select name="enrollmentStatus" label="Enrollment status" defaultValue={person.enrollmentStatus ?? 'ACTIVE'}>
            <option value="ACTIVE">Active</option><option value="INACTIVE">Inactive</option><option value="GRADUATED">Graduated</option>
          </Select> : <Select name="sectionId" label="Class section" required value={selectedSection} onChange={(event) => setSelectedSection(event.target.value)}>
            <option value="">Choose section</option>{sections.map((item) => <option key={item.id} value={item.id}>{item.name} · {item.departmentName}</option>)}
          </Select>}
          {section && <p className="self-end text-sm text-slate-600 dark:text-slate-400">{[section.courseName, section.semesterName, section.academicYearName].filter(Boolean).join(' · ')}</p>}
        </>}
        {role === 'PARENT' && <Input name="occupation" label="Occupation (optional)" maxLength={100} defaultValue={person?.occupation ?? ''} />}
        {!person && <Select name="activationMethod" label="Activation method" defaultValue={emailAvailable ? 'EMAIL_INVITATION' : 'TEMPORARY_PASSWORD'}>
          {emailAvailable && <option value="EMAIL_INVITATION">Email invitation</option>}<option value="TEMPORARY_PASSWORD">Temporary password</option>
        </Select>}
        {message && <p role="alert" className="text-sm text-red-600 sm:col-span-2">{message}</p>}
        <div className="flex flex-wrap gap-2 sm:col-span-2">
          <Button type="submit" disabled={saving || !hasConfiguration}>{saving ? 'Saving…' : person ? 'Save changes' : 'Create account'}</Button>
          <Button type="button" variant="outline" onClick={onCancel} disabled={saving}>Cancel</Button>
        </div>
      </form>
    </Card>
  );
}

function CredentialsPanel({ credentials, onDismiss }: { credentials: ProvisionedCredentials[]; onDismiss: () => void }) {
  const [copyStatus, setCopyStatus] = useState('');
  const summary = credentials.map((item) => [
    `Institution: ${item.institution}`, `Role: ${formatStatus(item.role)}`, `Login email: ${item.loginEmail}`,
    `Temporary password: ${item.temporaryPassword}`, `Login URL: ${item.loginUrl}`,
  ].join('\n')).join('\n\n');
  return <Card className="space-y-3 border-amber-300 p-4 dark:border-amber-800">
    <h2 className="font-semibold">One-time credentials</h2>
    <p className="text-sm">Copy these credentials and share them privately with each account holder. They are available until you dismiss this panel.</p>
    <textarea aria-label="One-time credential summary" readOnly value={summary} rows={Math.min(12, credentials.length * 6)} className="w-full rounded-md border border-slate-300 bg-transparent p-3 font-mono text-sm dark:border-slate-700" />
    <div className="flex flex-wrap items-center gap-2">
      <Button variant="outline" onClick={async () => {
        try { await navigator.clipboard.writeText(summary); setCopyStatus('Copied'); }
        catch { setCopyStatus('Select and copy the credentials from the text area.'); }
      }}>Copy credentials</Button>
      <Button variant="ghost" onClick={onDismiss}>Dismiss credentials</Button>
      <span role="status" className="text-sm">{copyStatus}</span>
    </div>
  </Card>;
}
