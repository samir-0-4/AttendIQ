import { useMemo, useState } from 'react';
import { BarChart, Bar, XAxis, YAxis, Tooltip, ResponsiveContainer, ReferenceLine } from 'recharts';
import { Calculator } from 'lucide-react';
import { Card, Input, PageHeader, StatMetric } from '../../components/ui/Primitives';

export function CalculatorPage({ publicMode = false }: { publicMode?: boolean }) {
  const [totalConducted, setTotalConducted] = useState(28);
  const [totalAttended, setTotalAttended] = useState(19);
  const [requiredPct, setRequiredPct] = useState(75);
  const [remainingScheduled, setRemainingScheduled] = useState(18);

  const result = useMemo(() => {
    const conducted = Math.max(0, totalConducted);
    const attended = Math.max(0, Math.min(totalAttended, conducted));
    const rem = Math.max(0, remainingScheduled);
    const req = Math.min(100, Math.max(1, requiredPct));
    const target = req / 100;

    const currentPct = conducted === 0 ? 100 : Math.round((attended * 10000) / conducted) / 100;
    const maxAchievable =
      conducted + rem === 0 ? 100 : Math.round(((attended + rem) * 10000) / (conducted + rem)) / 100;

    let consecutiveRequired = 0;
    if (target >= 1) {
      consecutiveRequired = attended === conducted ? 0 : -1;
    } else {
      consecutiveRequired = Math.max(0, Math.ceil((target * conducted - attended) / (1 - target)));
    }

    const targetMet = conducted > 0 && currentPct >= req;
    let maxCanMiss = 0;
    if (targetMet && target > 0) {
      maxCanMiss = Math.max(0, Math.floor((attended - target * conducted) / target));
      if (rem > 0) maxCanMiss = Math.min(maxCanMiss, rem);
    }

    const achievable =
      target >= 1
        ? attended === conducted
        : rem === 0 && conducted > 0
          ? currentPct >= req
          : maxAchievable >= req;

    const scenarios = [0, 3, 6, 9, 12].map((extra) => {
      const att = Math.min(rem, extra);
      const tot = conducted + rem;
      const pct = tot === 0 ? 100 : Math.round(((attended + att) * 10000) / tot) / 100;
      return { label: `+${att} attended`, percentage: pct };
    });

    return {
      conducted,
      attended,
      currentPct,
      maxAchievable,
      consecutiveRequired,
      maxCanMiss,
      targetMet,
      achievable,
      req,
      scenarios,
    };
  }, [totalConducted, totalAttended, requiredPct, remainingScheduled]);

  return (
    <div className={publicMode ? 'mx-auto max-w-5xl px-4 py-10' : ''}>
      <PageHeader
        title="Smart Attendance Calculator"
        description="Deterministic recovery planner and what-if simulator. Works instantaneously offline."
      />

      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="p-5 lg:col-span-5">
          <div className="mb-4 flex items-center gap-2">
            <Calculator className="h-4 w-4 text-brand-600" />
            <h2 className="text-sm font-semibold">Lecture Inputs</h2>
          </div>
          <div className="space-y-4">
            <Input
              label="Total Conducted Lectures"
              type="number"
              min={0}
              value={totalConducted}
              onChange={(e) => setTotalConducted(Number(e.target.value) || 0)}
            />
            <Input
              label="Total Attended Lectures"
              type="number"
              min={0}
              max={totalConducted}
              value={totalAttended}
              onChange={(e) => setTotalAttended(Number(e.target.value) || 0)}
            />
            <Input
              label="Required Attendance Target (%)"
              type="number"
              min={1}
              max={100}
              value={requiredPct}
              onChange={(e) => setRequiredPct(Number(e.target.value) || 75)}
            />
            <Input
              label="Remaining Scheduled Lectures"
              type="number"
              min={0}
              value={remainingScheduled}
              onChange={(e) => setRemainingScheduled(Number(e.target.value) || 0)}
            />
          </div>
        </Card>

        <div className="space-y-6 lg:col-span-7">
          <div className="grid gap-4 sm:grid-cols-2">
            <StatMetric
              label="Current Attendance"
              value={`${result.currentPct.toFixed(2)}%`}
              subtext={`${result.attended} of ${result.conducted} lectures`}
              tone={result.targetMet ? 'success' : 'warning'}
            />
            <StatMetric
              label={result.targetMet ? 'Safe Miss Buffer' : 'Consecutive Classes Needed'}
              value={
                result.targetMet
                  ? `${result.maxCanMiss} classes`
                  : result.consecutiveRequired === -1
                    ? 'Not reachable'
                    : `${result.consecutiveRequired} classes`
              }
              subtext={`Max achievable: ${result.maxAchievable.toFixed(2)}%`}
              tone={result.achievable ? 'brand' : 'danger'}
            />
          </div>

          <Card className="p-5">
            <h3 className="text-sm font-semibold">Recommendation</h3>
            <p className="mt-1.5 text-sm text-slate-600 dark:text-slate-300">
              {result.conducted === 0
                ? 'No conducted lectures yet. Attending upcoming classes will keep you at 100%.'
                : result.consecutiveRequired === -1
                  ? 'A 100% target cannot be recovered mathematically once a lecture is missed.'
                  : result.targetMet
                    ? `Target met (${result.currentPct}%). You can miss up to ${result.maxCanMiss} upcoming lecture(s) while staying at or above ${result.req}%.`
                    : !result.achievable
                      ? `Target (${result.req}%) cannot be reached with ${remainingScheduled} remaining lectures (max achievable: ${result.maxAchievable}%).`
                      : `Attend ${result.consecutiveRequired} consecutive lecture(s) without absence to reach ${result.req}%.`}
            </p>

            <div className="mt-5 h-56">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={result.scenarios}>
                  <XAxis dataKey="label" tick={{ fontSize: 11 }} />
                  <YAxis domain={[0, 100]} tick={{ fontSize: 11 }} />
                  <Tooltip />
                  <ReferenceLine y={result.req} stroke="#4F46E5" strokeDasharray="3 3" />
                  <Bar dataKey="percentage" fill="#4F46E5" radius={[6, 6, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            </div>
          </Card>
        </div>
      </div>
    </div>
  );
}
