import { useState } from 'react';
import { Button, Card, Input, Select } from '../../components/ui/Primitives';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import type { AcademicSection, ActivationMethod, ImportResult, PreviewRow, ProvisionedCredentials } from './peopleApi';

export function StudentImport({ sections, emailAvailable, onClose, onImported }: {
  sections: AcademicSection[];
  emailAvailable: boolean;
  onClose: () => void;
  onImported: (credentials: ProvisionedCredentials[]) => void;
}) {
  const [file, setFile] = useState<File | null>(null);
  const [section, setSection] = useState('');
  const [method, setMethod] = useState<ActivationMethod>(emailAvailable ? 'EMAIL_INVITATION' : 'TEMPORARY_PASSWORD');
  const [rows, setRows] = useState<PreviewRow[]>([]);
  const [result, setResult] = useState<ImportResult | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const valid = rows.filter((row) => !row.error).length;

  function refreshPreview() {
    setRows([]);
    setResult(null);
    setError('');
  }

  async function run(operation: 'preview' | 'confirm') {
    if (!file || !section) return;
    const multipart = new FormData();
    multipart.set('file', file);
    multipart.set('sectionId', section);
    multipart.set('activationMethod', method);
    setBusy(true);
    setError('');
    try {
      const response = await api.post(`/people/student-import/${operation}`, multipart);
      if (operation === 'preview') setRows(unwrap<PreviewRow[]>(response));
      else {
        const imported = unwrap<ImportResult>(response);
        setResult(imported);
        setRows(imported.failed);
        onImported(imported.created.flatMap((item) => item.credentials ? [item.credentials] : []));
      }
    } catch (failure) {
      setError(extractErrorMessage(failure));
    } finally {
      setBusy(false);
    }
  }

  async function template(excel: boolean) {
    try {
      const response = await api.get('/people/student-import/template', { params: { excel }, responseType: 'blob' });
      const url = URL.createObjectURL(response.data);
      const link = document.createElement('a');
      link.href = url;
      link.download = `attendiq-student-import.${excel ? 'xlsx' : 'csv'}`;
      link.click();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (failure) {
      setError(extractErrorMessage(failure));
    }
  }

  return <Card className="space-y-4 p-4 sm:p-5">
    <div className="flex flex-wrap items-start justify-between gap-3">
      <div><h2 className="text-lg font-semibold">Import students</h2><p className="text-sm text-slate-500">Use the template for up to 50 students in one section. Enter admission dates as YYYY-MM-DD.</p></div>
      <Button variant="ghost" onClick={onClose} disabled={busy}>Close</Button>
    </div>
    <div className="flex flex-wrap gap-2"><Button variant="outline" size="sm" onClick={() => void template(false)}>CSV template</Button><Button variant="outline" size="sm" onClick={() => void template(true)}>Excel template</Button></div>
    <form className="grid items-end gap-3 lg:grid-cols-3" onSubmit={(event) => { event.preventDefault(); void run('preview'); }}>
      <Select label="Class section" required disabled={busy} value={section} onChange={(event) => { setSection(event.target.value); refreshPreview(); }}>
        <option value="">Choose section</option>{sections.map((item) => <option value={item.id} key={item.id}>{item.name} · {item.departmentName}</option>)}
      </Select>
      <Select label="Activation method" disabled={busy} value={method} onChange={(event) => { setMethod(event.target.value as ActivationMethod); refreshPreview(); }}>
        <option value="TEMPORARY_PASSWORD">Temporary password</option>{emailAvailable && <option value="EMAIL_INVITATION">Email invitation</option>}
      </Select>
      <Input label="Student file" type="file" accept=".csv,.xlsx" required disabled={busy} onChange={(event) => { setFile(event.target.files?.[0] ?? null); refreshPreview(); }} />
      <div><Button type="submit" variant="outline" disabled={busy || !file || !section}>{busy ? 'Processing…' : 'Preview import'}</Button></div>
    </form>
    {error && <p role="alert" className="text-sm text-red-600">{error}</p>}
    {result && <p role="status" className="text-sm">{result.created.length} created. {result.failed.length} failed.</p>}
    {!!rows.length && <div className="overflow-x-auto">
      <table className="w-full text-left text-sm">
        <thead><tr className="border-b border-slate-200 dark:border-slate-700"><th scope="col" className="p-2">Row</th><th scope="col" className="p-2">Student</th><th scope="col" className="p-2">Validation</th></tr></thead>
        <tbody>{rows.map((row) => <tr key={row.row} className="border-b border-slate-100 dark:border-slate-800">
          <td className="p-2">{row.row}</td><td className="p-2">{row.fullName}<span className="block text-xs text-slate-500">{row.email} · {row.rollNumber}</span></td>
          <td className={`p-2 ${row.error ? 'text-red-600' : ''}`}>{row.error || 'Ready to import'}</td>
        </tr>)}</tbody>
      </table>
    </div>}
    {!result && valid > 0 && <div className="flex flex-wrap items-center gap-3"><Button disabled={busy} onClick={() => void run('confirm')}>Import {valid} valid {valid === 1 ? 'row' : 'rows'}</Button>
      <span className="text-sm text-slate-500">{rows.length - valid} invalid rows will be skipped.</span></div>}
  </Card>;
}
