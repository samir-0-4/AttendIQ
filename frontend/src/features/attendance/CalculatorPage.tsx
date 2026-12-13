import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { BarChart, Bar, XAxis, YAxis, Tooltip, ResponsiveContainer, ReferenceLine } from 'recharts';
import { Calculator } from 'lucide-react';
import { Button, Card, Input, PageHeader, StatMetric } from '../../components/ui/Primitives';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import type { CalculatorResult, StudentAttendanceSummary, UserProfile } from '../../types/api';

type CalculatorInputs = Pick<CalculatorResult,
  'totalConducted' | 'totalAttended' | 'requiredPercentage' | 'remainingScheduled'>;

const initialInputs: CalculatorInputs = {
  totalConducted: 0,
  totalAttended: 0,
  requiredPercentage: 75,
  remainingScheduled: 0,
};

function percentage(attended: number, conducted: number) {
  return conducted === 0 ? 0 : Math.round(attended * 10_000 / conducted) / 100;
}

function calculatePublic(inputs: CalculatorInputs): CalculatorResult {
  const { totalConducted, totalAttended, requiredPercentage, remainingScheduled } = inputs;
  const credit = Math.round(totalAttended * 100);
  const threshold = Math.round(requiredPercentage * 100);
  const gap = threshold * totalConducted - credit * 100;
  const targetMet = totalConducted > 0 && gap <= 0;
  const consecutive = gap <= 0 ? 0 : threshold === 10_000 ? -1
    : Math.min(2147483647, Math.ceil(gap / (10_000 - threshold)));
  const missable = targetMet ? Math.min(remainingScheduled, Math.floor(-gap / threshold)) : 0;
  const finalCount = totalConducted + remainingScheduled;
  const achievable = finalCount > 0 && (credit + remainingScheduled * 100) * 100 >= threshold * finalCount;

  let summaryMessage = 'Enter conducted and scheduled lectures to plan your attendance.';
  if (totalConducted > 0) {
    if (targetMet) summaryMessage = `You can miss up to ${missable} upcoming lecture(s) and keep your current target.`;
    else if (!achievable) summaryMessage = 'The target is out of reach with the remaining scheduled lectures.';
    else summaryMessage = `Attend the next ${consecutive} lecture(s) to meet the target.`;
  }

  return {
    ...inputs,
    currentPercentage: percentage(totalAttended, totalConducted),
    consecutiveRequiredToReachTarget: consecutive,
    maxCanMissWhileStayingAboveTarget: missable,
    maxAchievablePercentage: percentage(totalAttended + remainingScheduled, finalCount),
    targetMet,
    achievable,
    summaryMessage,
  };
}

export function CalculatorPage({ publicMode = false }: { publicMode?: boolean }) {
  const queryClient = useQueryClient();
  const canLoadAttendance = !publicMode
    && queryClient.getQueryData<UserProfile>(['auth', 'me'])?.role === 'STUDENT';
  const [inputs, setInputs] = useState(initialInputs);
  const calculation = useMutation({
    mutationFn: async (values: CalculatorInputs) => publicMode
      ? calculatePublic(values)
      : unwrap<CalculatorResult>(await api.post('/calculator/attendance', values)),
  });
  const attendance = useQuery({
    queryKey: ['student', 'summary'],
    queryFn: async () => unwrap<StudentAttendanceSummary>(await api.get('/attendance/my/summary')),
    enabled: canLoadAttendance,
  });
  const result = calculation.data;
  const scenarios = result
    ? [...new Set([0, 0.25, 0.5, 0.75, 1].map((share) => Math.round(share * result.remainingScheduled)))]
      .map((extra) => ({
        label: `+${extra} attended`,
        percentage: percentage(result.totalAttended + extra, result.totalConducted + result.remainingScheduled),
      }))
    : [];

  function changeInput(field: keyof CalculatorInputs, value: string) {
    setInputs((previous) => ({ ...previous, [field]: Number(value) }));
    calculation.reset();
  }

  function loadAttendance() {
    if (!attendance.data) return;
    const data = attendance.data;
    const values = {
      totalConducted: data.totalLectures,
      totalAttended: data.weightedAttended,
      requiredPercentage: data.requiredPercentage,
      remainingScheduled: data.remainingLectures,
    };
    setInputs(values);
    calculation.mutate(values);
  }

  function calculate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    calculation.mutate(inputs);
  }

  return (
    <div className={publicMode ? 'mx-auto max-w-5xl px-4 py-10' : ''}>
      <PageHeader
        title="Attendance Calculator"
        description="Calculate how many scheduled lectures you need to attend to meet your target."
      />

      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-5">
          <form className="space-y-4" onSubmit={calculate}>
            <div className="flex items-center gap-2">
              <Calculator className="h-4 w-4 text-brand-600" />
              <h2 className="text-sm font-semibold">Lecture inputs</h2>
            </div>
            {canLoadAttendance && (
              <div className="space-y-2">
                <Button type="button" variant="outline" onClick={loadAttendance} disabled={!attendance.data}>
                  Use my attendance
                </Button>
                {attendance.isError && <p role="status" className="text-sm text-red-600">Your attendance could not be loaded.</p>}
              </div>
            )}
            <Input label="Finalized lectures with attendance" type="number" min={0} max={2147483647} step={1}
              value={inputs.totalConducted} onChange={(e) => changeInput('totalConducted', e.target.value)} required />
            <Input label="Attendance credit" type="number" min={0} max={inputs.totalConducted} step={0.01}
              value={inputs.totalAttended} onChange={(e) => changeInput('totalAttended', e.target.value)} required />
            <Input label="Required attendance (%)" type="number" min={1} max={100} step={0.01}
              value={inputs.requiredPercentage} onChange={(e) => changeInput('requiredPercentage', e.target.value)} required />
            <Input label="Remaining scheduled lectures" type="number" min={0} max={2147483647} step={1}
              value={inputs.remainingScheduled} onChange={(e) => changeInput('remainingScheduled', e.target.value)} required />
            <Button type="submit" disabled={calculation.isPending}>{calculation.isPending ? 'Calculating…' : 'Calculate'}</Button>
            {calculation.isError && <p role="alert" className="text-sm text-red-600">{extractErrorMessage(calculation.error)}</p>}
          </form>
        </Card>

        {result && (
          <div className="space-y-6 lg:col-span-7" aria-live="polite">
            <div className="grid gap-4 sm:grid-cols-2">
              <StatMetric
                label="Current attendance"
                value={`${result.currentPercentage.toFixed(2)}%`}
                subtext={`${result.totalAttended} attendance credit over ${result.totalConducted} lectures`}
                tone={result.targetMet ? 'success' : 'warning'}
              />
              <StatMetric
                label={result.targetMet ? 'Lectures you can miss' : 'Consecutive lectures needed'}
                value={result.targetMet ? result.maxCanMissWhileStayingAboveTarget
                  : result.consecutiveRequiredToReachTarget < 0 ? 'Unreachable' : result.consecutiveRequiredToReachTarget}
                subtext={`Maximum achievable: ${result.maxAchievablePercentage.toFixed(2)}%`}
                tone={result.achievable ? 'brand' : 'danger'}
              />
            </div>

            <Card className="p-5">
              <p className="text-sm text-slate-600 dark:text-slate-300">{result.summaryMessage}</p>
              {result.remainingScheduled > 0 && (
                <div className="mt-5 h-56">
                  <ResponsiveContainer width="100%" height="100%">
                    <BarChart data={scenarios}>
                      <XAxis dataKey="label" tick={{ fontSize: 11 }} />
                      <YAxis domain={[0, 100]} tick={{ fontSize: 11 }} />
                      <Tooltip />
                      <ReferenceLine y={result.requiredPercentage} stroke="#4F46E5" strokeDasharray="3 3" />
                      <Bar dataKey="percentage" fill="#4F46E5" radius={[6, 6, 0, 0]} />
                    </BarChart>
                  </ResponsiveContainer>
                </div>
              )}
            </Card>
          </div>
        )}
      </div>
    </div>
  );
}
