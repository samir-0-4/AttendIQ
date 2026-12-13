import { useEffect, useRef, useState } from 'react';
import { useMutation, useQueries, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useParams } from 'react-router-dom';
import { Plus } from 'lucide-react';
import { Button, Card, EmptyState, Input, PageHeader, Select } from '../../components/ui/Primitives';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import { useAppStore } from '../../store/useAppStore';
import { academicKey, academicPath, campusSetupKey, fetchDirectory, type AcademicRow, type ModuleId } from './academicApi';
import { academicModules, type Field, type FieldSource } from './academicModules';
import type { TimetableSlot } from '../../types/api';

const PAGE_SIZE = 15;
const WEEKDAYS = ['', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];
type FormValue = string | string[];
type Editor = { row?: AcademicRow; values: Record<string, FormValue> };

function getModule(module: ModuleId) {
  const definition = academicModules[module];
  return {
    ...definition,
    related: 'related' in definition ? definition.related : undefined,
    archiveLabel: 'archiveLabel' in definition ? definition.archiveLabel : 'Archive',
  };
}

function labelForStatus(row: AcademicRow, module: ModuleId) {
  if (row.status) return String(row.status).toLowerCase();
  if (row.archived || row.active === false) return 'archived';
  if (module === 'academic-years' || module === 'semesters') return row.current ? 'active' : 'inactive';
  return 'active';
}

function formatValue(value: AcademicRow[string]) {
  if (value === true) return 'Yes';
  if (value === false) return 'No';
  return value == null || value === '' ? '—' : String(value);
}

async function sourceRows(source: FieldSource) {
  if (source === 'teachers' || source === 'students') return fetchDirectory(source);
  return unwrap<AcademicRow[]>(await api.get(academicPath(source)));
}

function sourceOptions(source: FieldSource, data: AcademicRow[]) {
  return data
    .filter(row => !row.archived && row.employmentStatus !== 'FORMER'
      && (row.enrollmentStatus == null || row.enrollmentStatus === 'ACTIVE'))
    .map(row => {
      const name = row.name || row.fullName || row.roomCode;
      const context = source === 'class-sections' ? [row.courseName, row.semesterName]
        : source === 'semesters' ? [row.courseName, row.academicYearName] : [row.code || row.rollNumber || row.employeeCode];
      return { value: String(row.id), label: [name, ...context].filter(Boolean).join(' · ') };
    });
}

function initialValues(fields: Field[], row?: AcademicRow): Editor {
  return {
    row,
    values: Object.fromEntries(fields.map(field => {
      const value = row ? row[field.key] : field.initial;
      return [field.key, field.type === 'multiselect' ? [] : value == null ? '' : String(value)];
    })),
  };
}

function makePayload(fields: Field[], values: Editor['values']) {
  return Object.fromEntries(fields.map(field => {
    const value = values[field.key];
    if (field.type === 'boolean') return [field.key, value === 'true'];
    if (Array.isArray(value)) return [field.key, value.map(Number)];
    if (!value) return [field.key, null];
    const numeric = field.type === 'number' || (field.type === 'select' && field.source);
    return [field.key, numeric ? Number(value) : value.trim()];
  }));
}

export function AcademicManagementPage() {
  const { module } = useParams();
  if (!module || !Object.hasOwn(academicModules, module)) {
    return <EmptyState title="Academic page not found" description="Choose an academic management page from the sidebar." />;
  }
  return <AcademicPanel key={module} module={module as ModuleId} />;
}

export function AcademicPanel({ module, embedded = false }: { module: ModuleId; embedded?: boolean }) {
  const definition = getModule(module);
  const client = useQueryClient();
  const toast = useAppStore(s => s.addToast);
  const [query, setQuery] = useState('');
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [editor, setEditor] = useState<Editor>();
  const [details, setDetails] = useState<number>();
  const [archive, setArchive] = useState<AcademicRow>();
  const [actionError, setActionError] = useState('');
  const editorHeading = useRef<HTMLHeadingElement>(null);
  const archiveHeading = useRef<HTMLHeadingElement>(null);

  const results = useQuery({ queryKey: academicKey(module), queryFn: () => sourceRows(module) });
  const fields: Field[] = definition.fields;
  const sources = [...new Set(fields.flatMap(field => field.source ? [field.source] : []))];
  const choices = useQueries({
    queries: sources.map(source => ({
      queryKey: source === 'teachers' || source === 'students' ? ['academic-options', source] : academicKey(source),
      queryFn: () => sourceRows(source),
      enabled: editor != null,
    })),
  });
  const options = Object.fromEntries(sources.map((source, index) => [
    source, sourceOptions(source, choices[index]?.data ?? []),
  ]));

  const openedEditor = editor !== undefined;
  useEffect(() => { if (openedEditor) editorHeading.current?.focus(); }, [openedEditor]);
  useEffect(() => { if (archive) archiveHeading.current?.focus(); }, [archive]);

  const refresh = async () => {
    await Promise.all([
      client.invalidateQueries({ queryKey: ['academic'] }),
      client.invalidateQueries({ queryKey: campusSetupKey }),
      client.invalidateQueries({ queryKey: [module] }),
      client.invalidateQueries({ queryKey: ['students'] }),
      client.invalidateQueries({ queryKey: ['teacher-assignments'] }),
    ]);
  };

  const save = useMutation({
    mutationFn: async (current: Editor) => {
      const payload = makePayload(fields, current.values);
      if (current.row) await api.put(`${academicPath(module)}/${current.row.id}`, payload);
      else await api.post(academicPath(module), payload);
    },
    onSuccess: async () => {
      setEditor(undefined);
      toast({ title: `${definition.singular} saved`, variant: 'success' });
      await refresh();
    },
    onError: (error) => setActionError(extractErrorMessage(error)),
  });
  const archiveMutation = useMutation({
    mutationFn: async (row: AcademicRow) => { await api.delete(`${academicPath(module)}/${row.id}`); },
    onSuccess: async () => {
      setArchive(undefined);
      toast({ title: `${definition.singular} updated`, variant: 'success' });
      await refresh();
    },
    onError: (error) => setActionError(extractErrorMessage(error)),
  });

  const rows = results.data ?? [];
  const search = query.trim().toLowerCase();
  const filtered = rows.filter(row => (!status || labelForStatus(row, module) === status)
    && (!search || definition.columns.some(([key]) => formatValue(row[key]).toLowerCase().includes(search))));
  const pageCount = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE));
  const currentPage = Math.min(page, pageCount - 1);
  const currentRows = filtered.slice(currentPage * PAGE_SIZE, (currentPage + 1) * PAGE_SIZE);
  const selected = rows.find(row => row.id === details);
  const add = () => {
    setEditor(initialValues(fields));
    setActionError('');
    setArchive(undefined);
  };
  const openEditor = (row: AcademicRow) => {
    setEditor(initialValues(fields, row));
    setActionError('');
    setArchive(undefined);
  };
  const actions = <Button onClick={add}><Plus className="h-4 w-4" />{module === 'student-enrollments' ? 'Manage Enrollment' : `Add ${definition.singular}`}</Button>;

  return (
    <section className="space-y-4">
      {embedded
        ? <div className="flex flex-wrap items-center justify-between gap-3">
            <h3 className="text-base font-semibold">{definition.title}</h3>{actions}
          </div>
        : <PageHeader title={definition.title} description={definition.description} actions={actions} />}
      {editor && (
        <Card className="p-5">
          <h3 ref={editorHeading} tabIndex={-1} className="mb-3 font-semibold">{editor.row ? 'Edit' : 'New'} {definition.singular}</h3>
          <form className="grid gap-4 md:grid-cols-2" onSubmit={(event) => {
            event.preventDefault();
            setActionError('');
            save.mutate(editor);
          }}>
            {fields.map(field => <EditorField
              key={field.key}
              field={field}
              choices={field.source ? options[field.source] : field.options}
              value={editor.values[field.key]}
              setValue={value => setEditor({ ...editor, values: { ...editor.values, [field.key]: value } })}
            />)}
            {choices.some(choice => choice.isLoading) && <p role="status">Loading available records…</p>}
            {choices.some(choice => choice.isError) && <p role="alert" className="text-red-600">Some choices could not be loaded.</p>}
            {actionError && <p role="alert" className="text-sm text-red-600 md:col-span-2">{actionError}</p>}
            <div className="flex flex-wrap gap-2 md:col-span-2">
              <Button type="submit" disabled={save.isPending || choices.some(choice => choice.isLoading)}>
                {save.isPending ? 'Saving…' : 'Save'}
              </Button>
              <Button type="button" variant="outline" onClick={() => setEditor(undefined)} disabled={save.isPending}>Cancel</Button>
            </div>
          </form>
        </Card>
      )}
      {archive && (
        <Card className="p-5">
          <h3 ref={archiveHeading} tabIndex={-1} className="font-semibold">{definition.archiveLabel} {formatValue(archive[definition.nameKey])}?</h3>
          <p className="mb-3 text-sm text-slate-500">The record will stay in historical reports.</p>
          {actionError && <p role="alert" className="mb-3 text-sm text-red-600">{actionError}</p>}
          <div className="flex flex-wrap gap-2">
            <Button variant="danger" onClick={() => archiveMutation.mutate(archive)} disabled={archiveMutation.isPending}>{definition.archiveLabel}</Button>
            <Button variant="outline" onClick={() => setArchive(undefined)} disabled={archiveMutation.isPending}>Cancel</Button>
          </div>
        </Card>
      )}
      <Card className="p-4">
        <div className="mb-4 flex flex-wrap items-end gap-3">
          <Input label="Search" type="search" value={query} onChange={event => { setQuery(event.target.value); setPage(0); }} />
          <Select label="Status" value={status} onChange={event => { setStatus(event.target.value); setPage(0); }}>
            <option value="">All statuses</option>
            {[...new Set(rows.map(row => labelForStatus(row, module)))].sort().map(value =>
              <option key={value} value={value}>{value[0].toUpperCase()}{value.slice(1)}</option>)}
          </Select>
        </div>
        {results.isLoading && <p role="status" className="p-4 text-sm">Loading {definition.title.toLowerCase()}…</p>}
        {results.isError && <div role="alert" className="flex flex-wrap items-center gap-3 p-4 text-sm text-red-600">
          {extractErrorMessage(results.error)} <Button variant="outline" onClick={() => results.refetch()}>Retry</Button>
        </div>}
        {!results.isPending && !results.isError && !currentRows.length && <EmptyState title="No matching records"
          description={rows.length ? 'Change your search or status filter.' : `Add the first ${definition.singular.toLowerCase()} to get started.`} />}
        {!!currentRows.length && (
          <div className="overflow-x-auto" tabIndex={0} role="region" aria-label={definition.title}>
            <table className="w-full min-w-max text-left text-sm">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs font-medium text-slate-600 dark:border-slate-800 dark:bg-slate-950 dark:text-slate-300">
                <tr>
                  {definition.columns.map(([key, title]) => <th scope="col" className="px-3 py-2" key={key}>{title}</th>)}
                  <th scope="col" className="px-3 py-2">Status</th>
                  <th scope="col" className="px-3 py-2">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200 dark:divide-slate-800">
                {currentRows.map(row => (
                  <tr key={row.id}>
                    {definition.columns.map(([key]) => <td className="px-3 py-2.5" key={key}>{formatValue(row[key])}</td>)}
                    <td className="px-3 py-2.5 capitalize">{labelForStatus(row, module)}</td>
                    <td className="space-x-1 whitespace-nowrap px-3 py-2.5">
                      <Button size="sm" variant="outline" onClick={() => setDetails(row.id)}>Details</Button>
                      {module !== 'student-enrollments' && !row.archived && row.active !== false && <>
                        <Button size="sm" variant="outline" onClick={() => openEditor(row)}>Edit</Button>
                        <Button size="sm" variant="ghost" onClick={() => {
                          setArchive(row); setEditor(undefined); setActionError('');
                        }}>{definition.archiveLabel}</Button>
                      </>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {pageCount > 1 && <div className="mt-4 flex items-center justify-between gap-2 text-sm">
          <Button variant="outline" size="sm" disabled={currentPage === 0} onClick={() => setPage(currentPage - 1)}>Previous</Button>
          <span>Page {currentPage + 1} of {pageCount}</span>
          <Button variant="outline" size="sm" disabled={currentPage + 1 >= pageCount} onClick={() => setPage(currentPage + 1)}>Next</Button>
        </div>}
      </Card>
      {selected && <AcademicDetails key={selected.id} module={module} row={selected} onClose={() => setDetails(undefined)} />}
    </section>
  );
}

function EditorField({ field, choices, value, setValue }: {
  field: Field;
  choices?: Array<{ value: string; label: string }>;
  value: FormValue;
  setValue: (value: FormValue) => void;
}) {
  if (field.type === 'boolean') {
    return <label className="flex items-center gap-2 self-end py-2 text-sm font-medium">
      <input type="checkbox" checked={value === 'true'} onChange={event => setValue(String(event.target.checked))} /> {field.label}
    </label>;
  }
  if (field.type === 'multiselect') {
    return <Select label={field.label} value={value} multiple size={7} required={field.required}
      onChange={event => setValue(Array.from(event.target.selectedOptions, option => option.value))}>
      {choices?.map(choice => <option key={choice.value} value={choice.value}>{choice.label}</option>)}
    </Select>;
  }
  if (field.type === 'select') {
    return <Select label={field.label} value={value} required={field.required} onChange={event => setValue(event.target.value)}>
      <option value="">{field.required ? 'Choose an option' : 'None'}</option>
      {choices?.map(choice => <option key={choice.value} value={choice.value}>{choice.label}</option>)}
    </Select>;
  }
  return <Input label={field.label} type={field.type ?? 'text'} value={String(value)} required={field.required}
    min={field.min} max={field.max} maxLength={field.maxLength} step={field.step} onChange={event => setValue(event.target.value)} />;
}

function AcademicDetails({ module, row, onClose }: { module: ModuleId; row: AcademicRow; onClose: () => void }) {
  const definition = getModule(module);
  const heading = useRef<HTMLHeadingElement>(null);
  useEffect(() => { heading.current?.focus(); }, []);
  const visibleKeys = new Set([...definition.columns.map(([key]) => key), ...definition.fields.filter(field => !field.source).map(field => field.key)]);
  if (row.academicYearName) visibleKeys.add('academicYearName');
  if (row.programName) visibleKeys.add('programName');
  if (row.enrolledAt) visibleKeys.add('enrolledAt');
  if (row.endedAt) visibleKeys.add('endedAt');
  const titles = new Map([
    ...definition.columns, ...definition.fields.map(field => [field.key, field.label] as const),
    ['academicYearName', 'Academic year'], ['programName', 'Program'],
    ['enrolledAt', 'Recorded at'], ['endedAt', 'Enrollment ended at'],
  ]);
  return (
    <Card className="space-y-4 p-5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 ref={heading} tabIndex={-1} className="font-semibold">{formatValue(row[definition.nameKey])}</h3>
        <Button variant="outline" size="sm" onClick={onClose}>Close details</Button>
      </div>
      <dl className="grid grid-cols-2 gap-3 text-sm sm:grid-cols-3">
        {Array.from(visibleKeys, key => <div key={key}>
          <dt className="text-slate-500">{titles.get(key)}</dt>
          <dd>{formatValue(row[key])}</dd>
        </div>)}
      </dl>
      {definition.related && <RelatedRecords module={module} kind={definition.related} row={row} />}
    </Card>
  );
}

function RelatedRecords({ module, kind, row }: {
  module: ModuleId;
  kind: NonNullable<ReturnType<typeof getModule>['related']>;
  row: AcademicRow;
}) {
  const related = useQuery({
    queryKey: ['academic', 'related', kind, row.id],
    queryFn: async () => {
      switch (kind) {
        case 'sections': {
          const sections = await sourceRows('class-sections');
          return sections.filter(section => module === 'courses' ? section.courseId === row.id : section.semesterId === row.id)
            .map(section => formatValue(section.name));
        }
        case 'room': {
          const slots = unwrap<TimetableSlot[]>(await api.get('/timetable'));
          return slots.filter(slot => slot.classroomId === row.id)
            .map(slot => `${WEEKDAYS[slot.dayOfWeek]} ${slot.startTime.slice(0, 5)}–${slot.endTime.slice(0, 5)} · ${slot.classSectionName} · ${slot.subjectCode}`);
        }
        case 'roster': {
          const students = unwrap<AcademicRow[]>(await api.get(`/students/section/${row.id}`));
          return students.map(student => `${student.fullName} · ${student.rollNumber}`);
        }
        case 'department': {
          const [teachers, students] = await Promise.all([fetchDirectory('teachers'), fetchDirectory('students')]);
          return [...teachers.filter(person => person.departmentName === row.name).map(person => `${person.fullName} · Teacher`),
            ...students.filter(person => person.departmentName === row.name).map(person => `${person.fullName} · Student`)];
        }
        case 'workload': {
          const [assignments, slots] = await Promise.all([
            sourceRows('teacher-assignments'), api.get('/timetable').then(unwrap<TimetableSlot[]>),
          ]);
          const teacherSlots = slots.filter(slot => slot.teacherId === row.teacherId).length;
          return [`${teacherSlots} weekly timetable slot${teacherSlots === 1 ? '' : 's'}`,
            ...assignments.filter(assignment => assignment.teacherId === row.teacherId && assignment.active)
              .map(assignment => `${assignment.subjectName} · ${assignment.classSectionName}`)];
        }
      }
    },
  });
  const headings = { sections: 'Associated sections', room: 'Room timetable', roster: 'Class roster', department: 'Department members', workload: 'Assigned workload' };
  return (
    <div className="border-t border-slate-200 pt-4 text-sm dark:border-slate-800">
      <h4 className="font-medium">{headings[kind]}</h4>
      {related.isLoading && <p role="status">Loading…</p>}
      {related.isError && <p role="alert" className="text-red-600">{extractErrorMessage(related.error)}</p>}
      {related.data?.length === 0 && <p className="text-slate-500">No related records.</p>}
      {!!related.data?.length && <ul className="mt-2 list-inside list-disc space-y-1">
        {related.data.map((value, index) => <li key={`${value}-${index}`}>{value}</li>)}
      </ul>}
      {kind === 'roster' && <Link to="/admin/academic/student-enrollments" className="mt-3 inline-block text-brand-600">Manage enrollments</Link>}
      {kind === 'room' && <Link to="/timetable" className="mt-3 inline-block text-brand-600">View timetable</Link>}
    </div>
  );
}
