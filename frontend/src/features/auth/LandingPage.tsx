import { Link } from 'react-router-dom';
import {
  ArrowRight,
  CalendarCheck,
  QrCode,
  FileSearch,
  TrendingUp,
  Shield,
  Lock,
  CheckCircle2,
  Sun,
  Moon,
} from 'lucide-react';
import { useAppStore } from '../../store/useAppStore';

export function LandingPage() {
  const { darkMode, toggleDarkMode } = useAppStore();

  return (
    <div className="min-h-screen bg-slate-50 text-slate-900 dark:bg-slate-950 dark:text-slate-100">
      {/* Navbar */}
      <header className="sticky top-0 z-20 border-b border-slate-200/80 bg-white/90 backdrop-blur dark:border-slate-800 dark:bg-slate-950/90">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-4 sm:px-6">
          <Link to="/" className="flex items-center gap-2.5 font-semibold tracking-tight">
            <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-brand-600 text-xs font-bold text-white">
              AQ
            </span>
            <span className="text-base">AttendIQ</span>
          </Link>
          <nav className="hidden items-center gap-6 text-sm text-slate-600 dark:text-slate-300 md:flex">
            <a href="#features" className="hover:text-slate-900 dark:hover:text-white">
              Capabilities
            </a>
            <a href="#workflow" className="hover:text-slate-900 dark:hover:text-white">
              How it works
            </a>
            <a href="#security" className="hover:text-slate-900 dark:hover:text-white">
              Privacy &amp; Security
            </a>
            <Link to="/calculator-public" className="hover:text-slate-900 dark:hover:text-white">
              Calculator
            </Link>
          </nav>
          <div className="flex items-center gap-2.5">
            <button
              type="button"
              onClick={toggleDarkMode}
              className="rounded-lg p-2 text-slate-500 hover:bg-slate-100 dark:text-slate-400 dark:hover:bg-slate-800"
              aria-label="Toggle theme"
            >
              {darkMode ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
            </button>
            <Link
              to="/login"
              className="rounded-lg px-3.5 py-2 text-sm font-medium text-slate-700 hover:bg-slate-100 dark:text-slate-200 dark:hover:bg-slate-800"
            >
              Sign in
            </Link>
            <Link
              to="/register"
              className="inline-flex items-center gap-1.5 rounded-lg bg-brand-600 px-4 py-2 text-sm font-medium text-white shadow-sm hover:bg-brand-700"
            >
              Get started <ArrowRight className="h-4 w-4" />
            </Link>
          </div>
        </div>
      </header>

      {/* Hero */}
      <section className="mx-auto max-w-6xl px-4 pb-14 pt-16 sm:px-6 lg:pt-20">
        <div className="mx-auto max-w-3xl text-center">
          <p className="text-xs font-semibold uppercase tracking-widest text-brand-600 dark:text-brand-400">
            Intelligent Attendance. Smarter Education.
          </p>
          <h1 className="mt-3 text-3xl font-semibold tracking-tight text-slate-900 dark:text-white sm:text-5xl">
            Lecture-level attendance intelligence built for modern campuses.
          </h1>
          <p className="mt-4 text-base text-slate-600 dark:text-slate-400 sm:text-lg">
            Unify timetable scheduling, rotating QR &amp; consent-based face verification, OCR excuse
            workflows, and transparent attendance risk forecasting in one role-secured platform.
          </p>
          <div className="mt-7 flex flex-wrap items-center justify-center gap-3">
            <Link
              to="/login"
              className="inline-flex items-center gap-2 rounded-lg bg-brand-600 px-5 py-2.5 text-sm font-medium text-white shadow-sm hover:bg-brand-700"
            >
              Open Campus Portal <ArrowRight className="h-4 w-4" />
            </Link>
            <Link
              to="/calculator-public"
              className="inline-flex items-center gap-2 rounded-lg border border-slate-200 bg-white px-5 py-2.5 text-sm font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200"
            >
              Try Attendance Calculator
            </Link>
            {(import.meta.env.DEV || import.meta.env.VITE_DEMO_MODE === 'true' || Boolean(import.meta.env.VITE_DEMO_URL)) && (
              import.meta.env.VITE_DEMO_URL ? (
                <a
                  href={`${import.meta.env.VITE_DEMO_URL.replace(/\/+$/, '')}/login`}
                  className="inline-flex items-center gap-2 rounded-lg border border-brand-200 bg-brand-50 px-5 py-2.5 text-sm font-medium text-brand-700 hover:bg-brand-100 dark:border-brand-800 dark:bg-brand-950/60 dark:text-brand-300"
                >
                  Explore Demo
                </a>
              ) : (
                <Link
                  to="/login"
                  className="inline-flex items-center gap-2 rounded-lg border border-brand-200 bg-brand-50 px-5 py-2.5 text-sm font-medium text-brand-700 hover:bg-brand-100 dark:border-brand-800 dark:bg-brand-950/60 dark:text-brand-300"
                >
                  Explore Demo
                </Link>
              )
            )}
          </div>
        </div>

        {/* Clean Real-Layout Dashboard Preview */}
        <div className="mt-12 overflow-hidden rounded-xl border border-slate-200 bg-white shadow-sm dark:border-slate-800 dark:bg-slate-900">
          <div className="flex items-center justify-between border-b border-slate-200 bg-slate-50/70 px-4 py-2.5 dark:border-slate-800 dark:bg-slate-950/60">
            <div className="flex items-center gap-2 text-xs font-medium text-slate-500">
              <span className="h-2.5 w-2.5 rounded-full bg-slate-300 dark:bg-slate-700" />
              <span>Faculty Session Console — CS301 Data Structures</span>
            </div>
            <span className="rounded border border-emerald-200 bg-emerald-50 px-2 py-0.5 text-[11px] font-medium text-emerald-700 dark:border-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-300">
              SESSION OPEN
            </span>
          </div>
          <div className="grid gap-4 p-5 md:grid-cols-4">
            <div className="rounded-lg border border-slate-200 p-4 dark:border-slate-800">
              <p className="text-xs text-slate-500">Session Attendance</p>
              <p className="mt-1 text-2xl font-semibold tabular-nums text-slate-900 dark:text-white">
                54 / 58
              </p>
              <p className="mt-1 text-xs text-emerald-600">93.1% confirmed</p>
            </div>
            <div className="rounded-lg border border-slate-200 p-4 dark:border-slate-800">
              <p className="text-xs text-slate-500">Check-in Methods</p>
              <p className="mt-1 text-sm font-medium text-slate-900 dark:text-white">
                Dynamic QR · Live Face · Manual
              </p>
              <p className="mt-1 text-xs text-slate-500">Idempotent &amp; audit-logged</p>
            </div>
            <div className="rounded-lg border border-slate-200 p-4 dark:border-slate-800">
              <p className="text-xs text-slate-500">Excuse Queue</p>
              <p className="mt-1 text-2xl font-semibold tabular-nums text-amber-600">2 Pending</p>
              <p className="mt-1 text-xs text-slate-500">OCR summary &amp; date check ready</p>
            </div>
            <div className="rounded-lg border border-slate-200 p-4 dark:border-slate-800">
              <p className="text-xs text-slate-500">Early Risk Radar</p>
              <p className="mt-1 text-2xl font-semibold tabular-nums text-brand-600">3 Flagged</p>
              <p className="mt-1 text-xs text-slate-500">Explainable attendance forecast</p>
            </div>
          </div>
        </div>
      </section>

      {/* Core Features */}
      <section id="features" className="border-t border-slate-200 bg-white py-14 dark:border-slate-800 dark:bg-slate-900">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="max-w-2xl">
            <h2 className="text-2xl font-semibold tracking-tight">Built for operational accuracy</h2>
            <p className="mt-2 text-sm text-slate-600 dark:text-slate-400">
              Every attendance event is tied to a scheduled lecture session, protected against duplicate submissions and accidental overwrites.
            </p>
          </div>
          <div className="mt-8 grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
            {[
              {
                icon: <CalendarCheck className="h-5 w-5 text-brand-600" />,
                title: 'Timetable & Sessions',
                desc: 'Conflict-checked weekly timetables with automatic lecture generation and holiday exclusions.',
              },
              {
                icon: <QrCode className="h-5 w-5 text-brand-600" />,
                title: 'Biometric & Dynamic QR',
                desc: 'Consent-gated face verification with challenge-response liveness alongside rotating signed QR codes.',
              },
              {
                icon: <FileSearch className="h-5 w-5 text-brand-600" />,
                title: 'OCR Excuse Workflow',
                desc: 'Tesseract & PDF text extraction with duplicate-hash checks and teacher approval workflows.',
              },
              {
                icon: <TrendingUp className="h-5 w-5 text-brand-600" />,
                title: 'Risk Forecast & Assistant',
                desc: 'Deterministic forecasting, exact recovery math, and role-scoped academic assistant insights.',
              },
            ].map((f) => (
              <div key={f.title} className="rounded-xl border border-slate-200 p-5 dark:border-slate-800">
                <div className="mb-3 inline-flex rounded-lg bg-brand-50 p-2 dark:bg-brand-950/50">{f.icon}</div>
                <h3 className="text-sm font-semibold text-slate-900 dark:text-white">{f.title}</h3>
                <p className="mt-1.5 text-xs leading-relaxed text-slate-600 dark:text-slate-400">{f.desc}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* How It Works */}
      <section id="workflow" className="mx-auto max-w-6xl px-4 py-14 sm:px-6">
        <h2 className="text-2xl font-semibold tracking-tight">How AttendIQ works</h2>
        <div className="mt-8 grid gap-6 md:grid-cols-3">
          {[
            {
              step: '01',
              title: 'Configure campus & timetables',
              body: 'Admins define departments, subjects, sections, and conflict-free weekly schedules with institution thresholds.',
            },
            {
              step: '02',
              title: 'Open lecture & capture attendance',
              body: 'Teachers open a session and collect attendance via manual roster, Excel import, rotating QR, or teacher-confirmed photo AI.',
            },
            {
              step: '03',
              title: 'Track, explain, and act early',
              body: 'Students, faculty, and authorized parents monitor live percentages, excuse status, and explainable risk indicators.',
            },
          ].map((item) => (
            <div key={item.step} className="rounded-xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900">
              <span className="text-xs font-semibold text-brand-600">{item.step}</span>
              <h3 className="mt-2 text-sm font-semibold">{item.title}</h3>
              <p className="mt-1.5 text-xs leading-relaxed text-slate-600 dark:text-slate-400">{item.body}</p>
            </div>
          ))}
        </div>
      </section>

      {/* Security & Privacy */}
      <section id="security" className="border-t border-slate-200 bg-white py-14 dark:border-slate-800 dark:bg-slate-900">
        <div className="mx-auto grid max-w-6xl gap-8 px-4 sm:px-6 md:grid-cols-2 md:items-center">
          <div>
            <h2 className="text-2xl font-semibold tracking-tight">Privacy-first campus architecture</h2>
            <p className="mt-2 text-sm text-slate-600 dark:text-slate-400">
              Biometric enrollment is strictly opt-in, AES-256-GCM encrypted at rest, and revocable by the student at any time, with non-biometric QR and manual alternatives always available.
            </p>
            <ul className="mt-5 space-y-2.5 text-xs text-slate-700 dark:text-slate-300">
              <li className="flex items-center gap-2">
                <CheckCircle2 className="h-4 w-4 text-emerald-600" />
                HttpOnly cookie JWT authentication with refresh token rotation &amp; reuse detection
              </li>
              <li className="flex items-center gap-2">
                <Lock className="h-4 w-4 text-emerald-600" />
                Private attachment storage with magic-byte verification and strict role ownership
              </li>
              <li className="flex items-center gap-2">
                <Shield className="h-4 w-4 text-emerald-600" />
                Multi-institution tenant isolation and immutable audit trails
              </li>
            </ul>
          </div>
          <div className="rounded-xl border border-slate-200 bg-slate-50 p-6 dark:border-slate-800 dark:bg-slate-950">
            <h3 className="text-sm font-semibold">Ready to modernize attendance operations?</h3>
            <p className="mt-1.5 text-xs text-slate-600 dark:text-slate-400">
              Create a workspace for your institution or sign in with the account your institution issued.
            </p>
            <div className="mt-5 flex flex-wrap gap-3">
              <Link
                to="/register"
                className="rounded-lg bg-brand-600 px-4 py-2 text-sm font-medium text-white hover:bg-brand-700"
              >
                Create Institution
              </Link>
              <Link
                to="/login"
                className="rounded-lg border border-slate-200 bg-white px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200"
              >
                Sign In
              </Link>
            </div>
          </div>
        </div>
      </section>

      <footer className="border-t border-slate-200 py-8 text-center text-xs text-slate-500 dark:border-slate-800">
        <div className="mx-auto flex max-w-6xl flex-col items-center justify-between gap-2 px-4 sm:flex-row sm:px-6">
          <span>AttendIQ — Intelligent Attendance. Smarter Education.</span>
          <span>MIT License · Open-Source Campus Platform</span>
        </div>
      </footer>
    </div>
  );
}
