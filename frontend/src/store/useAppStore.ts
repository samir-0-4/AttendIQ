import { create } from 'zustand';

export interface ToastMessage {
  id: string;
  title: string;
  description?: string;
  variant: 'success' | 'error' | 'info';
}

export interface OfflineAttendanceDraft {
  id: string;
  sessionId: number;
  items: Array<{ studentId: number; status: 'PRESENT' | 'ABSENT' | 'LATE' | 'EXCUSED'; remarks: string }>;
  createdAt: string;
}

interface AppState {
  darkMode: boolean;
  sidebarCollapsed: boolean;
  commandPaletteOpen: boolean;
  wakingBackend: boolean;
  toasts: ToastMessage[];
  offlineDrafts: OfflineAttendanceDraft[];
  toggleDarkMode: () => void;
  toggleSidebar: () => void;
  setCommandPaletteOpen: (open: boolean) => void;
  setWakingBackend: (waking: boolean) => void;
  addToast: (toast: Omit<ToastMessage, 'id'>) => void;
  dismissToast: (id: string) => void;
  queueOfflineDraft: (draft: Omit<OfflineAttendanceDraft, 'id' | 'createdAt'>) => void;
  removeOfflineDraft: (id: string) => void;
}

const initialDark =
  typeof window !== 'undefined' && window.localStorage.getItem('attendiq_theme') === 'dark';
if (typeof document !== 'undefined' && initialDark) {
  document.documentElement.classList.add('dark');
}

const initialDrafts: OfflineAttendanceDraft[] = (() => {
  try {
    const raw = typeof window !== 'undefined' ? window.localStorage.getItem('attendiq_offline_drafts') : null;
    return raw ? JSON.parse(raw) : [];
  } catch {
    return [];
  }
})();

export const useAppStore = create<AppState>((set) => ({
  darkMode: initialDark,
  sidebarCollapsed: false,
  commandPaletteOpen: false,
  wakingBackend: false,
  toasts: [],
  offlineDrafts: initialDrafts,
  toggleDarkMode: () =>
    set((s) => {
      const next = !s.darkMode;
      document.documentElement.classList.toggle('dark', next);
      window.localStorage.setItem('attendiq_theme', next ? 'dark' : 'light');
      return { darkMode: next };
    }),
  toggleSidebar: () => set((s) => ({ sidebarCollapsed: !s.sidebarCollapsed })),
  setCommandPaletteOpen: (open) => set({ commandPaletteOpen: open }),
  setWakingBackend: (wakingBackend) => set({ wakingBackend }),
  addToast: (toast) => {
    const id = Math.random().toString(36).slice(2);
    set((s) => ({ toasts: [...s.toasts, { ...toast, id }] }));
    setTimeout(() => {
      set((s) => ({ toasts: s.toasts.filter((t) => t.id !== id) }));
    }, 4500);
  },
  dismissToast: (id) => set((s) => ({ toasts: s.toasts.filter((t) => t.id !== id) })),
  queueOfflineDraft: (draft) =>
    set((s) => {
      const next: OfflineAttendanceDraft[] = [
        ...s.offlineDrafts,
        { ...draft, id: Math.random().toString(36).slice(2), createdAt: new Date().toISOString() },
      ];
      window.localStorage.setItem('attendiq_offline_drafts', JSON.stringify(next));
      return { offlineDrafts: next };
    }),
  removeOfflineDraft: (id) =>
    set((s) => {
      const next = s.offlineDrafts.filter((d) => d.id !== id);
      window.localStorage.setItem('attendiq_offline_drafts', JSON.stringify(next));
      return { offlineDrafts: next };
    }),
}));
