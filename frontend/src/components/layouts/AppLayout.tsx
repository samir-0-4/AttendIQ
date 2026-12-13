import React, { useEffect, useMemo, useState } from 'react';
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { AnimatePresence, motion } from 'framer-motion';
import {
  LayoutDashboard,
  CalendarDays,
  CheckSquare,
  QrCode,
  Camera,
  FileText,
  Calculator,
  Bot,
  BarChart3,
  Bell,
  ShieldCheck,
  Users,
  BookOpen,
  ClipboardList,
  Mail,
  Settings,
  LogOut,
  Menu,
  X,
  Search,
  Sun,
  Moon,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  WifiOff,
  Check,
} from 'lucide-react';
import { useAuth } from '../../hooks/useAuth';
import { useAppStore } from '../../store/useAppStore';
import { api, unwrap } from '../../services/api';
import type { NotificationItem, PageResponse, Role } from '../../types/api';

interface NavItem {
  label: string;
  to: string;
  icon: React.ReactNode;
  roles: Role[];
  group?: string;
}

const academicItems = [
  ['Academic Years', 'academic-years'],
  ['Departments', 'departments'],
  ['Programs & Courses', 'courses'],
  ['Semesters', 'semesters'],
  ['Subjects', 'subjects'],
  ['Classrooms', 'classrooms'],
  ['Class Sections', 'class-sections'],
];

const NAV_ITEMS: NavItem[] = [
  { label: 'Dashboard', to: '/admin', icon: <LayoutDashboard className="h-4 w-4" />, roles: ['ADMIN'], group: 'Overview' },
  { label: 'Dashboard', to: '/teacher', icon: <LayoutDashboard className="h-4 w-4" />, roles: ['TEACHER'] },
  { label: 'Dashboard', to: '/student', icon: <LayoutDashboard className="h-4 w-4" />, roles: ['STUDENT'] },
  { label: 'Dashboard', to: '/parent', icon: <LayoutDashboard className="h-4 w-4" />, roles: ['PARENT'] },
  ...academicItems.map(([label, key]): NavItem => ({
    label, to: `/admin/academic/${key}`, icon: <BookOpen className="h-4 w-4" />, roles: ['ADMIN'], group: 'Academic management',
  })),
  ...[['Teachers', 'teachers'], ['Students', 'students'], ['Parents & Guardians', 'parents']].map(([label, key]): NavItem => ({
    label, to: `/admin/${key}`, icon: <Users className="h-4 w-4" />, roles: ['ADMIN'], group: 'People',
  })),
  { label: 'Account Invitations', to: '/admin/invitations', icon: <Mail className="h-4 w-4" />, roles: ['ADMIN'], group: 'People' },
  { label: 'Teacher Assignments', to: '/admin/academic/teacher-assignments', icon: <ClipboardList className="h-4 w-4" />, roles: ['ADMIN'], group: 'People' },
  { label: 'Student Enrollments', to: '/admin/academic/student-enrollments', icon: <ClipboardList className="h-4 w-4" />, roles: ['ADMIN'], group: 'People' },
  { label: 'Student Management', to: '/teacher/student-management', icon: <Users className="h-4 w-4" />, roles: ['TEACHER'] },
  { label: 'Timetable & Sessions', to: '/timetable', icon: <CalendarDays className="h-4 w-4" />, roles: ['ADMIN', 'TEACHER', 'STUDENT'], group: 'Attendance' },
  { label: 'Take Attendance', to: '/teacher/attendance', icon: <CheckSquare className="h-4 w-4" />, roles: ['TEACHER', 'ADMIN'], group: 'Attendance' },
  { label: 'Check In', to: '/student/checkin', icon: <QrCode className="h-4 w-4" />, roles: ['STUDENT'] },
  { label: 'Biometrics & Privacy', to: '/student/biometrics', icon: <Camera className="h-4 w-4" />, roles: ['STUDENT'] },
  { label: 'Excuse Requests', to: '/excuses', icon: <FileText className="h-4 w-4" />, roles: ['ADMIN', 'TEACHER', 'STUDENT'], group: 'Attendance' },
  { label: 'Reports & Analytics', to: '/reports', icon: <BarChart3 className="h-4 w-4" />, roles: ['ADMIN', 'TEACHER', 'STUDENT', 'PARENT'], group: 'Insights' },
  { label: 'Calculator', to: '/calculator', icon: <Calculator className="h-4 w-4" />, roles: ['STUDENT', 'TEACHER', 'ADMIN', 'PARENT'], group: 'Insights' },
  { label: 'Attendance Assistant', to: '/assistant', icon: <Bot className="h-4 w-4" />, roles: ['STUDENT', 'TEACHER', 'ADMIN'], group: 'Insights' },
  { label: 'Calendar & Alerts', to: '/alerts', icon: <Bell className="h-4 w-4" />, roles: ['ADMIN', 'TEACHER', 'STUDENT', 'PARENT'], group: 'Communication' },
  { label: 'Campus Setup', to: '/admin/setup', icon: <BookOpen className="h-4 w-4" />, roles: ['ADMIN'], group: 'System' },
  { label: 'Institution Settings & Audit', to: '/admin/settings', icon: <Settings className="h-4 w-4" />, roles: ['ADMIN'], group: 'System' },
  { label: 'Account Security', to: '/security', icon: <ShieldCheck className="h-4 w-4" />, roles: ['ADMIN', 'TEACHER', 'STUDENT', 'PARENT'], group: 'System' },
];

function WorkspaceNavigation({ items, grouped, compact, onSelect, className }: {
  items: NavItem[]; grouped?: boolean; compact?: boolean; onSelect?: () => void; className: string;
}) {
  const { pathname } = useLocation();
  const [collapsed, setCollapsed] = useState<Record<string, boolean>>({});
  const groups = new Map<string, NavItem[]>();
  for (const item of items) {
    const group = grouped && !compact ? item.group || '' : '';
    groups.set(group, [...(groups.get(group) ?? []), item]);
  }
  return (
    <nav className={className} aria-label="Main navigation">
      {[...groups].map(([group, links]) => {
        const defaultCollapsed = group === 'System' || group === 'Communication' || group === 'Insights';
        const expanded = !group || !(collapsed[group] ?? (defaultCollapsed && !links.some((item) => item.to === pathname)));
        return (
          <div key={group} className="space-y-0.5">
            {group && (
              <button type="button" aria-expanded={expanded} onClick={() => setCollapsed((previous) => ({ ...previous, [group]: expanded }))}
                className="flex w-full items-center justify-between rounded-md px-3 py-1.5 text-left text-xs font-semibold text-slate-500 hover:bg-slate-100 dark:text-slate-400 dark:hover:bg-slate-800">
                {group}
                {expanded ? <ChevronDown className="h-3.5 w-3.5" /> : <ChevronRight className="h-3.5 w-3.5" />}
              </button>
            )}
            {expanded && links.map((item) => (
              <NavLink key={item.to} to={item.to} end onClick={onSelect} title={compact ? item.label : undefined}
                aria-label={compact ? item.label : undefined}
                className={({ isActive }) => `flex items-center gap-3 rounded-lg px-3 py-1.5 text-sm font-medium transition-colors ${
                  isActive
                    ? 'bg-brand-50 text-brand-700 dark:bg-brand-900/30 dark:text-brand-300'
                    : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900 dark:text-slate-400 dark:hover:bg-slate-800 dark:hover:text-slate-100'
                }`}>
                <span className="shrink-0">{item.icon}</span>
                {!compact && <span className="truncate">{item.label}</span>}
              </NavLink>
            ))}
          </div>
        );
      })}
    </nav>
  );
}

export function AppLayout() {
  const { user, logoutMutation } = useAuth();
  const { darkMode, toggleDarkMode, sidebarCollapsed, toggleSidebar, commandPaletteOpen, setCommandPaletteOpen } =
    useAppStore();
  const [mobileOpen, setMobileOpen] = useState(false);
  const [notifOpen, setNotifOpen] = useState(false);
  const [cmdQuery, setCmdQuery] = useState('');
  const [online, setOnline] = useState(() => (typeof navigator !== 'undefined' ? navigator.onLine : true));
  const location = useLocation();
  const navigate = useNavigate();
  const qc = useQueryClient();

  const visibleNav = useMemo(
    () => (user ? NAV_ITEMS.filter((item) => item.roles.includes(user.role)) : []),
    [user],
  );

  const filteredCmd = useMemo(
    () =>
      visibleNav.filter((item) => item.label.toLowerCase().includes(cmdQuery.trim().toLowerCase())),
    [visibleNav, cmdQuery],
  );

  useEffect(() => {
    const onOnline = () => setOnline(true);
    const onOffline = () => setOnline(false);
    window.addEventListener('online', onOnline);
    window.addEventListener('offline', onOffline);
    return () => {
      window.removeEventListener('online', onOnline);
      window.removeEventListener('offline', onOffline);
    };
  }, []);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setCommandPaletteOpen(!commandPaletteOpen);
      } else if (e.key === 'Escape') {
        setCommandPaletteOpen(false);
        setNotifOpen(false);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [commandPaletteOpen, setCommandPaletteOpen]);

  const unreadQuery = useQuery({
    queryKey: ['notifications', 'unread'],
    queryFn: async () => unwrap<{ unreadCount: number }>(await api.get('/notifications/unread-count')),
    refetchInterval: user?.demoMode ? false : 20_000,
    enabled: !!user,
  });

  const notifListQuery = useQuery({
    queryKey: ['notifications', 'list'],
    queryFn: async () => unwrap<PageResponse<NotificationItem>>(await api.get('/notifications?size=8')),
    enabled: !!user && notifOpen,
  });

  const markAllRead = useMutation({
    mutationFn: () => api.post('/notifications/read-all'),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['notifications'] });
    },
  });

  const breadcrumb = useMemo(() => {
    return visibleNav.find((item) => location.pathname === item.to);
  }, [visibleNav, location.pathname]);

  const handleLogout = async () => {
    await logoutMutation.mutateAsync();
    navigate('/login');
  };

  return (
    <div className="flex min-h-screen bg-slate-50 dark:bg-slate-950">
      {/* Desktop Sidebar */}
      <aside
        className={`hidden shrink-0 border-r border-slate-200 bg-white transition-all duration-200 dark:border-slate-800 dark:bg-slate-900 lg:flex lg:flex-col ${
          sidebarCollapsed ? 'w-16' : 'w-60'
        }`}
      >
        <div className="flex h-14 items-center justify-between border-b border-slate-200 px-3.5 dark:border-slate-800">
          {!sidebarCollapsed && (
            <Link to="/" className="flex items-center gap-2 font-semibold tracking-tight text-slate-900 dark:text-white">
              <span className="flex h-7 w-7 items-center justify-center rounded-lg bg-brand-600 text-xs font-bold text-white">
                AQ
              </span>
              <span>AttendIQ</span>
            </Link>
          )}
          <button
            type="button"
            onClick={toggleSidebar}
            className="rounded-lg p-1.5 text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800"
            aria-label="Toggle sidebar"
          >
            {sidebarCollapsed ? <ChevronRight className="h-4 w-4" /> : <ChevronLeft className="h-4 w-4" />}
          </button>
        </div>

        <WorkspaceNavigation items={visibleNav} grouped={user?.role === 'ADMIN'} compact={sidebarCollapsed}
          className="flex-1 space-y-2 overflow-y-auto p-2.5" />

        <div className="border-t border-slate-200 p-2.5 dark:border-slate-800">
          <button
            type="button"
            onClick={handleLogout}
            aria-label="Sign Out"
            title={sidebarCollapsed ? 'Sign Out' : undefined}
            className="flex w-full items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium text-slate-600 hover:bg-red-50 hover:text-red-700 dark:text-slate-400 dark:hover:bg-red-950/40 dark:hover:text-red-400"
          >
            <LogOut className="h-4 w-4 shrink-0" />
            {!sidebarCollapsed && <span>Sign Out</span>}
          </button>
        </div>
      </aside>

      {/* Mobile Drawer */}
      <AnimatePresence>
        {mobileOpen && (
          <div className="fixed inset-0 z-50 lg:hidden">
            <div className="fixed inset-0 bg-slate-900/50" onClick={() => setMobileOpen(false)} />
            <motion.aside
              initial={{ x: -260 }}
              animate={{ x: 0 }}
              exit={{ x: -260 }}
              transition={{ duration: 0.2 }}
              className="relative z-10 flex h-full w-64 flex-col border-r border-slate-200 bg-white dark:border-slate-800 dark:bg-slate-900"
            >
              <div className="flex h-14 items-center justify-between border-b border-slate-200 px-4 dark:border-slate-800">
                <span className="font-semibold text-slate-900 dark:text-white">AttendIQ</span>
                <button type="button" onClick={() => setMobileOpen(false)} aria-label="Close navigation">
                  <X className="h-5 w-5 text-slate-500" />
                </button>
              </div>
              <WorkspaceNavigation items={visibleNav} grouped={user?.role === 'ADMIN'}
                onSelect={() => setMobileOpen(false)} className="flex-1 space-y-2 overflow-y-auto p-3" />
              <div className="border-t border-slate-200 p-3 dark:border-slate-800">
                <button
                  type="button"
                  onClick={handleLogout}
                  className="flex w-full items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium text-red-600 hover:bg-red-50 dark:hover:bg-red-950/30"
                >
                  <LogOut className="h-4 w-4" />
                  <span>Sign Out</span>
                </button>
              </div>
            </motion.aside>
          </div>
        )}
      </AnimatePresence>

      {/* Main Content Area */}
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-30 flex h-14 items-center justify-between border-b border-slate-200 bg-white/95 px-4 backdrop-blur dark:border-slate-800 dark:bg-slate-900/95 sm:px-6">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => setMobileOpen(true)}
              className="rounded-lg p-1.5 text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800 lg:hidden"
              aria-label="Open menu"
            >
              <Menu className="h-5 w-5" />
            </button>
            <div className="flex items-center gap-2 text-sm">
              <span className="hidden text-slate-400 sm:inline">{user?.institutionName}</span>
              <span className="hidden text-slate-300 dark:text-slate-700 sm:inline">/</span>
              {user?.role === 'ADMIN' && breadcrumb?.group && breadcrumb.group !== 'Overview' && (
                <span className="hidden text-slate-500 xl:inline">{breadcrumb.group} /</span>
              )}
              <span className="font-medium text-slate-900 dark:text-white">{breadcrumb?.label ?? 'Workspace'}</span>
            </div>
          </div>

          <div className="flex items-center gap-2">
            {!online && (
              <span className="inline-flex items-center gap-1.5 rounded-md border border-amber-200 bg-amber-50 px-2.5 py-1 text-xs font-medium text-amber-800 dark:border-amber-800 dark:bg-amber-950/50 dark:text-amber-300">
                <WifiOff className="h-3.5 w-3.5" /> Offline
              </span>
            )}

            <button
              type="button"
              onClick={() => setCommandPaletteOpen(true)}
              className="hidden items-center gap-2 rounded-lg border border-slate-200 bg-slate-50 px-3 py-1.5 text-xs text-slate-500 hover:bg-slate-100 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-400 sm:inline-flex"
            >
              <Search className="h-3.5 w-3.5" />
              <span>Quick jump...</span>
              <kbd className="rounded border border-slate-300 bg-white px-1.5 py-0.5 text-[10px] font-medium dark:border-slate-600 dark:bg-slate-900">
                ⌘K
              </kbd>
            </button>

            <button
              type="button"
              onClick={toggleDarkMode}
              className="rounded-lg p-2 text-slate-500 hover:bg-slate-100 dark:text-slate-400 dark:hover:bg-slate-800"
              aria-label="Toggle theme"
            >
              {darkMode ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
            </button>

            <div className="relative">
              <button
                type="button"
                onClick={() => setNotifOpen((v) => !v)}
                className="relative rounded-lg p-2 text-slate-500 hover:bg-slate-100 dark:text-slate-400 dark:hover:bg-slate-800"
                aria-label="Notifications"
              >
                <Bell className="h-4 w-4" />
                {(unreadQuery.data?.unreadCount ?? 0) > 0 && (
                  <span className="absolute right-1.5 top-1.5 h-2 w-2 rounded-full bg-brand-600" />
                )}
              </button>

              {notifOpen && (
                <div className="absolute right-0 mt-2 w-80 rounded-xl border border-slate-200 bg-white p-3 shadow-xl dark:border-slate-800 dark:bg-slate-900">
                  <div className="mb-2 flex items-center justify-between">
                    <span className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                      Notifications
                    </span>
                    {!user?.demoMode && (
                      <button
                        type="button"
                        onClick={() => markAllRead.mutate()}
                        className="inline-flex items-center gap-1 text-xs font-medium text-brand-600 hover:underline"
                      >
                        <Check className="h-3 w-3" /> Mark all read
                      </button>
                    )}
                  </div>
                  <div className="max-h-72 space-y-2 overflow-y-auto">
                    {notifListQuery.data?.content.length ? (
                      notifListQuery.data.content.map((n) => (
                        <div
                          key={n.id}
                          className={`rounded-lg border p-2.5 text-xs ${
                            n.read
                              ? 'border-slate-100 bg-slate-50/50 dark:border-slate-800 dark:bg-slate-950/30'
                              : 'border-brand-200 bg-brand-50/50 dark:border-brand-900 dark:bg-brand-950/20'
                          }`}
                        >
                          <p className="font-medium text-slate-900 dark:text-slate-100">{n.title}</p>
                          <p className="mt-0.5 text-slate-600 dark:text-slate-400">{n.message}</p>
                        </div>
                      ))
                    ) : (
                      <p className="py-6 text-center text-xs text-slate-500">No notifications yet.</p>
                    )}
                  </div>
                </div>
              )}
            </div>

            <div className="flex items-center gap-2 border-l border-slate-200 pl-3 dark:border-slate-800">
              <div className="hidden text-right sm:block">
                <p className="text-xs font-medium text-slate-900 dark:text-white">{user?.fullName}</p>
                <p className="text-[11px] text-slate-500">{user?.role}</p>
              </div>
              <button
                type="button"
                onClick={handleLogout}
                aria-label="Sign Out"
                title="Sign Out"
                className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs font-medium text-slate-600 transition-colors hover:border-red-200 hover:bg-red-50 hover:text-red-700 dark:border-slate-700 dark:text-slate-300 dark:hover:border-red-900 dark:hover:bg-red-950/40 dark:hover:text-red-400"
              >
                <LogOut className="h-3.5 w-3.5" />
                <span className="hidden md:inline">Sign Out</span>
              </button>
            </div>
          </div>
        </header>

        <main className="mx-auto w-full max-w-7xl flex-1 px-4 py-6 sm:px-6">
          {user?.demoMode && (
            <p className="mb-4 rounded-lg border border-brand-200 bg-brand-50 px-3 py-2 text-sm text-brand-800 dark:border-brand-800 dark:bg-brand-950/40 dark:text-brand-200">
              Public demo · Browse a read-only workspace with sample attendance. Sign out to try another role.
            </p>
          )}
          <Outlet />
        </main>
      </div>

      {/* Command Palette */}
      <AnimatePresence>
        {commandPaletteOpen && (
          <div className="fixed inset-0 z-50 flex items-start justify-center bg-slate-900/50 px-4 pt-24">
            <motion.div
              initial={{ opacity: 0, scale: 0.98 }}
              animate={{ opacity: 1, scale: 1 }}
              exit={{ opacity: 0, scale: 0.98 }}
              className="w-full max-w-lg overflow-hidden rounded-xl border border-slate-200 bg-white shadow-2xl dark:border-slate-800 dark:bg-slate-900"
            >
              <div className="flex items-center border-b border-slate-200 px-3.5 dark:border-slate-800">
                <Search className="h-4 w-4 text-slate-400" />
                <input
                  autoFocus
                  value={cmdQuery}
                  onChange={(e) => setCmdQuery(e.target.value)}
                  placeholder="Jump to a workspace page..."
                  className="w-full bg-transparent px-3 py-3 text-sm text-slate-900 focus:outline-none dark:text-white"
                />
                <button
                  type="button"
                  onClick={() => setCommandPaletteOpen(false)}
                  className="rounded p-1 text-xs text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800"
                >
                  ESC
                </button>
              </div>
              <div className="max-h-72 overflow-y-auto p-2">
                {filteredCmd.map((item) => (
                  <button
                    key={item.to}
                    type="button"
                    onClick={() => {
                      navigate(item.to);
                      setCommandPaletteOpen(false);
                      setCmdQuery('');
                    }}
                    className="flex w-full items-center gap-3 rounded-lg px-3 py-2.5 text-left text-sm text-slate-700 hover:bg-slate-100 dark:text-slate-200 dark:hover:bg-slate-800"
                  >
                    {item.icon}
                    <span>{item.label}</span>
                  </button>
                ))}
                {filteredCmd.length === 0 && (
                  <p className="py-6 text-center text-xs text-slate-500">No matching destinations.</p>
                )}
              </div>
            </motion.div>
          </div>
        )}
      </AnimatePresence>
    </div>
  );
}
