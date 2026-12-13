import { lazy, Suspense, useEffect } from 'react';
import { BrowserRouter, Navigate, Route, Routes, useLocation } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MotionConfig } from 'framer-motion';
import { AppLayout } from './components/layouts/AppLayout';
import { ToastContainer } from './components/ui/ToastContainer';
import { ProtectedRoute, ServiceReadyRoute } from './routes/ProtectedRoute';
import { useAppStore } from './store/useAppStore';
import { LandingPage } from './features/auth/LandingPage';
import {
  ActivateAccountPage,
  ForgotPasswordPage,
  LoginPage,
  PublicPolicyPage,
  RegisterPage,
  ResetPasswordPage,
  SecuritySettingsPage,
  TemporaryPasswordPage,
  VerifyEmailPage,
} from './features/auth/AuthPages';

const AdminDashboard = lazy(() =>
  import('./features/admin/AdminPages').then((m) => ({ default: m.AdminDashboard })),
);
const AdminSettingsPage = lazy(() =>
  import('./features/admin/AdminPages').then((m) => ({ default: m.AdminSettingsPage })),
);
const CampusSetupPage = lazy(() =>
  import('./features/academic/AcademicPages').then((m) => ({ default: m.CampusSetupPage })),
);
const AcademicManagementPage = lazy(() =>
  import('./features/academic/AcademicPages').then((m) => ({ default: m.AcademicManagementPage })),
);
const PeopleManagementPage = lazy(() =>
  import('./features/people/PeopleManagementPage').then((m) => ({ default: m.PeopleManagementPage })),
);
const TeacherDashboard = lazy(() =>
  import('./features/teacher/TeacherPages').then((m) => ({ default: m.TeacherDashboard })),
);
const TeacherAttendancePage = lazy(() =>
  import('./features/teacher/TeacherPages').then((m) => ({ default: m.TeacherAttendancePage })),
);
const StudentDashboard = lazy(() =>
  import('./features/student/StudentPages').then((m) => ({ default: m.StudentDashboard })),
);
const StudentCheckInPage = lazy(() =>
  import('./features/student/StudentPages').then((m) => ({ default: m.StudentCheckInPage })),
);
const StudentBiometricsPage = lazy(() =>
  import('./features/student/StudentPages').then((m) => ({ default: m.StudentBiometricsPage })),
);
const ParentDashboard = lazy(() =>
  import('./features/parent/ParentDashboard').then((m) => ({ default: m.ParentDashboard })),
);
const TimetablePage = lazy(() =>
  import('./features/timetable/TimetablePage').then((m) => ({ default: m.TimetablePage })),
);
const ExcusesPage = lazy(() =>
  import('./features/excuses/ExcusesPage').then((m) => ({ default: m.ExcusesPage })),
);
const CalculatorPage = lazy(() =>
  import('./features/attendance/CalculatorPage').then((m) => ({ default: m.CalculatorPage })),
);
const AssistantPage = lazy(() =>
  import('./features/assistant/AssistantPage').then((m) => ({ default: m.AssistantPage })),
);
const ReportsPage = lazy(() =>
  import('./features/analytics/ReportsPage').then((m) => ({ default: m.ReportsPage })),
);
const AlertsAndCalendarPage = lazy(() =>
  import('./features/notifications/AlertsAndCalendarPage').then((m) => ({
    default: m.AlertsAndCalendarPage,
  })),
);

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      refetchOnWindowFocus: false,
    },
  },
});

function PageLoader() {
  return (
    <div className="flex items-center justify-center py-16">
      <div className="h-5 w-5 animate-spin rounded-full border-2 border-brand-600 border-t-transparent" />
    </div>
  );
}

const pageTitles: Record<string, string> = {
  '/login': 'Sign in', '/register': 'Register an institution', '/verify-email': 'Verify email',
  '/activate-account': 'Activate account', '/change-temporary-password': 'Change temporary password',
  '/privacy': 'Privacy policy', '/terms': 'Terms of use', '/forgot-password': 'Forgot password',
  '/reset-password': 'Reset password', '/calculator-public': 'Attendance calculator',
  '/admin': 'Admin dashboard', '/admin/setup': 'Campus setup', '/admin/teachers': 'Teachers',
  '/admin/students': 'Students', '/admin/parents': 'Parents', '/admin/invitations': 'Invitations',
  '/admin/settings': 'Institution settings', '/teacher': 'Teacher dashboard',
  '/teacher/attendance': 'Attendance sessions', '/teacher/student-management': 'Student management',
  '/student': 'Student dashboard', '/student/checkin': 'Attendance check-in',
  '/student/biometrics': 'Biometric consent', '/parent': 'Parent dashboard', '/timetable': 'Timetable',
  '/excuses': 'Attendance excuses', '/calculator': 'Attendance calculator', '/assistant': 'Attendance assistant',
  '/reports': 'Reports', '/alerts': 'Alerts and calendar', '/security': 'Account security',
};

function PageTitle() {
  const { pathname } = useLocation();
  useEffect(() => {
    const path = pathname.replace(/\/+$/, '') || '/';
    const title = pageTitles[path] ?? (path.startsWith('/admin/academic/') ? 'Academic management' : undefined);
    const site = import.meta.env.VITE_DEMO_MODE === 'true' ? 'AttendIQ Demo' : 'AttendIQ';
    document.title = title ? `${title} | ${site}` : `${site} — Smart Campus and Attendance`;
  }, [pathname]);
  return null;
}

export function App() {
  return (
    <MotionConfig reducedMotion="user">
      <QueryClientProvider client={queryClient}>
        <BrowserRouter>
          <PageTitle />
          <Suspense fallback={<PageLoader />}>
            <Routes>
              <Route path="/" element={<LandingPage />} />
              <Route path="/login" element={<LoginPage />} />
              <Route path="/register" element={<ServiceReadyRoute><RegisterPage /></ServiceReadyRoute>} />
              <Route path="/verify-email" element={<VerifyEmailPage />} />
              <Route path="/activate-account" element={<ActivateAccountPage />} />
              <Route path="/change-temporary-password" element={<TemporaryPasswordPage />} />
              <Route path="/privacy" element={<PublicPolicyPage kind="privacy" />} />
              <Route path="/terms" element={<PublicPolicyPage kind="terms" />} />
              <Route path="/forgot-password" element={<ForgotPasswordPage />} />
              <Route path="/reset-password" element={<ResetPasswordPage />} />
              <Route path="/calculator-public" element={<CalculatorPage publicMode />} />

              <Route
                element={
                  <ServiceReadyRoute>
                    <ProtectedRoute>
                      <AppLayout />
                    </ProtectedRoute>
                  </ServiceReadyRoute>
                }
              >
                <Route
                  path="/admin"
                  element={
                    <ProtectedRoute allowedRoles={['ADMIN']}>
                      <AdminDashboard />
                    </ProtectedRoute>
                  }
                />
                <Route
                  path="/admin/setup"
                  element={
                    <ProtectedRoute allowedRoles={['ADMIN']}>
                      <CampusSetupPage />
                    </ProtectedRoute>
                  }
                />
                <Route
                  path="/admin/academic/:module"
                  element={
                    <ProtectedRoute allowedRoles={['ADMIN']}>
                      <AcademicManagementPage />
                    </ProtectedRoute>
                  }
                />
                <Route
                  path="/admin/teachers"
                  element={
                    <ProtectedRoute allowedRoles={['ADMIN']}>
                      <PeopleManagementPage kind="teachers" />
                    </ProtectedRoute>
                  }
                />
                <Route
                  path="/admin/students"
                  element={
                    <ProtectedRoute allowedRoles={['ADMIN']}>
                      <PeopleManagementPage kind="students" />
                    </ProtectedRoute>
                  }
                />
                <Route
                  path="/admin/parents"
                  element={
                    <ProtectedRoute allowedRoles={['ADMIN']}>
                      <PeopleManagementPage kind="parents" />
                    </ProtectedRoute>
                  }
                />
                <Route
                  path="/admin/invitations"
                  element={
                    <ProtectedRoute allowedRoles={['ADMIN']}>
                      <PeopleManagementPage kind="invitations" />
                    </ProtectedRoute>
                  }
                />
                <Route path="/admin/manage" element={<Navigate to="/admin/teachers" replace />} />
                <Route
                  path="/admin/settings"
                  element={
                    <ProtectedRoute allowedRoles={['ADMIN']}>
                      <AdminSettingsPage />
                    </ProtectedRoute>
                  }
                />
                <Route
                  path="/teacher"
                  element={
                    <ProtectedRoute allowedRoles={['TEACHER']}>
                      <TeacherDashboard />
                    </ProtectedRoute>
                  }
                />
                <Route
                  path="/teacher/attendance"
                  element={
                    <ProtectedRoute allowedRoles={['TEACHER', 'ADMIN']}>
                      <TeacherAttendancePage />
                    </ProtectedRoute>
                  }
                />
                <Route
                  path="/teacher/student-management"
                  element={
                    <ProtectedRoute allowedRoles={['TEACHER', 'ADMIN']}>
                      <PeopleManagementPage kind="students" />
                    </ProtectedRoute>
                  }
                />
                <Route
                  path="/student"
                  element={
                    <ProtectedRoute allowedRoles={['STUDENT']}>
                      <StudentDashboard />
                    </ProtectedRoute>
                  }
                />
                <Route
                  path="/student/checkin"
                  element={
                    <ProtectedRoute allowedRoles={['STUDENT']}>
                      <StudentCheckInPage />
                    </ProtectedRoute>
                  }
                />
                <Route
                  path="/student/biometrics"
                  element={
                    <ProtectedRoute allowedRoles={['STUDENT']}>
                      <StudentBiometricsPage />
                    </ProtectedRoute>
                  }
                />
                <Route
                  path="/parent"
                  element={
                    <ProtectedRoute allowedRoles={['PARENT']}>
                      <ParentDashboard />
                    </ProtectedRoute>
                  }
                />
                <Route path="/timetable" element={<TimetablePage />} />
                <Route path="/excuses" element={<ExcusesPage />} />
                <Route path="/calculator" element={<CalculatorPage />} />
                <Route path="/assistant" element={<AssistantPage />} />
                <Route path="/reports" element={<ReportsPage />} />
                <Route path="/alerts" element={<AlertsAndCalendarPage />} />
                <Route path="/security" element={<SecuritySettingsPage />} />
              </Route>

              <Route path="*" element={<Navigate to="/" replace />} />
            </Routes>
          </Suspense>
          <ToastContainer />
          <ColdStartBanner />
        </BrowserRouter>
      </QueryClientProvider>
    </MotionConfig>
  );
}

function ColdStartBanner() {
  const wakingBackend = useAppStore((s) => s.wakingBackend);
  if (!wakingBackend) return null;
  return (
    <div
      role="status"
      aria-live="polite"
      className="fixed bottom-4 left-4 z-50 max-w-sm rounded-lg border border-amber-300 bg-amber-50 px-4 py-2.5 text-xs text-amber-900 shadow-lg dark:border-amber-800 dark:bg-amber-950/90 dark:text-amber-100"
    >
      Waiting for AttendIQ to respond…
    </div>
  );
}

export default App;
