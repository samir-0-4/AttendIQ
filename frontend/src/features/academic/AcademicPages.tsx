import { useMutation, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, ArrowRight, CheckCircle2 } from 'lucide-react';
import { Link, useNavigate } from 'react-router-dom';
import { Button, Card, PageHeader } from '../../components/ui/Primitives';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import { useAppStore } from '../../store/useAppStore';
import { AcademicPanel } from './AcademicManager';
import { campusSetupKey, useCampusSetup, type SetupStatus } from './academicApi';
import { AttendancePoliciesCard, InstitutionProfileCard } from './InstitutionSettingsPages';

export { AcademicManagementPage } from './AcademicManager';
export { AttendancePoliciesPage, InstitutionProfilePage } from './InstitutionSettingsPages';

const STEPS = [
  { title: 'Institution Profile', description: 'Confirm your institution details and timezone.' },
  { title: 'Academic Year', description: 'Create the academic year and mark it active.' },
  { title: 'Attendance Policies', description: 'Review attendance credit, check-in windows, consent and retention.' },
  { title: 'Departments and Programs', description: 'Create departments and the programs they offer.' },
  { title: 'Semesters and Subjects', description: 'Define an academic term and add its subjects.' },
  { title: 'Classrooms and Sections', description: 'Add a room and define class cohorts for the current year.' },
  { title: 'Teachers and Students', description: 'Add accounts and assign teachers and students to their sections.', optional: true },
  { title: 'Timetable', description: 'Schedule the weekly timetable and generate lecture sessions.', optional: true },
  { title: 'Review and Launch', description: 'Review your institution setup and open your administrator dashboard.' },
];

export function CampusSetupPage() {
  const setup = useCampusSetup();
  const client = useQueryClient();
  const navigate = useNavigate();
  const toast = useAppStore(store => store.addToast);
  const move = useMutation({
    mutationFn: async (step: number) => unwrap<SetupStatus>(await api.put('/campus-setup/step', { step })),
    onSuccess: status => client.setQueryData(campusSetupKey, status),
  });
  const complete = useMutation({
    mutationFn: async () => unwrap<SetupStatus>(await api.post('/campus-setup/complete')),
    onSuccess: status => {
      client.setQueryData(campusSetupKey, status);
      toast({ title: 'Campus setup complete', variant: 'success' });
      navigate('/admin', { replace: true });
    },
  });
  if (setup.isError) {
    return <Card className="space-y-3 p-5">
      <p role="alert" className="text-red-600">{extractErrorMessage(setup.error)}</p>
      <Button variant="outline" onClick={() => setup.refetch()}>Retry Campus Setup</Button>
    </Card>;
  }
  if (!setup.data) return <p role="status">Loading campus setup…</p>;
  const { completed, step, requirements } = setup.data;
  if (completed) {
    return <Card className="space-y-3 p-5">
      <h1 className="text-lg font-semibold">Campus setup is complete</h1>
      <Link className="text-brand-600 underline" to="/admin">Open administration dashboard</Link>
    </Card>;
  }
  const stage = STEPS[step - 1];
  const onAdvance = () => move.mutate(step + 1);
  const stageReady = requirements.filter(item => item.step === step).every(item => item.met);
  const canLaunch = requirements.every(item => item.met);
  return (
    <section>
      <PageHeader title="Campus Setup" description={`Step ${step} of ${STEPS.length}`} />
      <div className="grid gap-6 xl:grid-cols-[17rem_minmax(0,1fr)]">
        <Card className="h-fit p-3">
          <ol className="grid gap-1 sm:grid-cols-3 xl:grid-cols-1">
            {STEPS.map((item, index) => (
              <li key={item.title}>
                <button
                  className={`w-full rounded-lg px-3 py-2 text-left text-sm focus-visible:outline focus-visible:outline-2 focus-visible:outline-brand-500 ${step === index + 1
                    ? 'bg-brand-50 font-medium text-brand-700 dark:bg-brand-950 dark:text-brand-200'
                    : 'hover:bg-slate-100 dark:hover:bg-slate-800'}`}
                  type="button"
                  aria-current={step === index + 1 ? 'step' : undefined}
                  disabled={move.isPending || complete.isPending}
                  onClick={() => move.mutate(index + 1)}
                >
                  <span className="mr-2 tabular-nums text-slate-500">{index + 1}.</span>{item.title}
                  {item.optional && <span className="ml-2 text-xs text-slate-500">Optional</span>}
                </button>
              </li>
            ))}
          </ol>
        </Card>
        <div className="min-w-0 space-y-5">
          <header>
            <h2 className="text-lg font-semibold">{stage.title}</h2>
            <p className="text-sm text-slate-500">{stage.description}</p>
          </header>
          <SetupStep key={step} step={step} requirements={requirements} onAdvance={onAdvance} />
          {(move.isError || complete.isError) && <p role="alert" className="text-sm text-red-600">
            {extractErrorMessage(move.error ?? complete.error)}
          </p>}
          <div className="flex flex-wrap justify-between gap-2">
            {step > 1 && <Button variant="outline" onClick={() => move.mutate(step - 1)} disabled={move.isPending || complete.isPending}>
              <ArrowLeft className="h-4 w-4" /> Back
            </Button>}
            {step === 9 && <Button onClick={() => complete.mutate()} disabled={!canLaunch || complete.isPending}>
              {complete.isPending ? 'Completing setup…' : 'Complete setup'}
            </Button>}
            {step > 1 && step < 9 && step !== 3 && <Button onClick={onAdvance} disabled={!stageReady || move.isPending}>
              {stage.optional ? 'Continue' : 'Next step'} <ArrowRight className="h-4 w-4" />
            </Button>}
          </div>
        </div>
      </div>
    </section>
  );
}

function SetupStep({ step, requirements, onAdvance }: {
  step: number;
  requirements: SetupStatus['requirements'];
  onAdvance: () => void;
}) {
  switch (step) {
    case 1: return <InstitutionProfileCard onSaved={onAdvance} />;
    case 2: return <AcademicPanel module="academic-years" embedded />;
    case 3: return <AttendancePoliciesCard onSaved={onAdvance} />;
    case 4: return <><AcademicPanel module="departments" embedded /><AcademicPanel module="courses" embedded /></>;
    case 5: return <><AcademicPanel module="semesters" embedded /><AcademicPanel module="subjects" embedded /></>;
    case 6: return <><AcademicPanel module="classrooms" embedded /><AcademicPanel module="class-sections" embedded /></>;
    case 7: return <SetupLinks links={[
      ['Add or edit teachers', '/admin/teachers'],
      ['Add or import students', '/admin/students'],
      ['Assign teachers to sections and subjects', '/admin/academic/teacher-assignments'],
      ['Enroll students in sections', '/admin/academic/student-enrollments'],
    ]} />;
    case 8: return <SetupLinks links={[[ 'Create timetable slots and generate lectures', '/timetable' ]]} />;
    default:
      return <Card className="p-5">
        <ul className="space-y-3">
          {requirements.map(requirement => <li key={requirement.label} className="flex items-center gap-3 text-sm">
            {requirement.met ? <CheckCircle2 aria-label="Complete" className="h-5 w-5 text-emerald-600" />
              : <span className="font-medium text-amber-700 dark:text-amber-300">Required</span>}
            {requirement.label}
          </li>)}
        </ul>
      </Card>;
  }
}

function SetupLinks({ links }: { links: Array<[string, string]> }) {
  return <Card className="p-5">
    <ul className="space-y-3">
      {links.map(([text, href]) => <li key={href}>
        <Link to={href} className="text-sm font-medium text-brand-600 hover:underline dark:text-brand-400">{text}</Link>
      </li>)}
    </ul>
  </Card>;
}
