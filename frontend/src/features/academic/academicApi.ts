import { useQuery } from '@tanstack/react-query';
import { api, unwrap } from '../../services/api';
import type { PageResponse } from '../../types/api';

export type ModuleId = 'academic-years' | 'departments' | 'courses' | 'semesters' | 'subjects'
  | 'classrooms' | 'class-sections' | 'teacher-assignments' | 'student-enrollments';

export type AcademicRow = { id: number } & Record<string, string | number | boolean | null | undefined>;

export interface SetupStatus {
  step: number;
  completed: boolean;
  completedAt: string | null;
  requirements: Array<{ step: number; label: string; met: boolean }>;
}

export const campusSetupKey = ['campus-setup'] as const;

export function useCampusSetup(enabled = true) {
  return useQuery({
    queryKey: campusSetupKey,
    queryFn: async () => unwrap<SetupStatus>(await api.get('/campus-setup')),
    enabled,
  });
}

export function academicPath(module: ModuleId) {
  return module === 'teacher-assignments' ? '/teachers/assignments' : `/${module}`;
}

export function academicKey(module: ModuleId) {
  return ['academic', module] as const;
}

export async function fetchDirectory(kind: 'teachers' | 'students') {
  const first = unwrap<PageResponse<AcademicRow>>(await api.get(`/${kind}`, { params: { page: 0, size: 100 } }));
  const directory = [...first.content];
  for (let page = 1; page < first.totalPages; page++) {
    directory.push(...unwrap<PageResponse<AcademicRow>>(
      await api.get(`/${kind}`, { params: { page, size: 100 } }),
    ).content);
  }
  return directory;
}
