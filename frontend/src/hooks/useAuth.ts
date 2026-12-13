import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, unwrap } from '../services/api';
import type { LoginResponse, Role, UserProfile } from '../types/api';

export function useAuth({ loadUser = true } = {}) {
  const qc = useQueryClient();

  const meQuery = useQuery<UserProfile | null>({
    queryKey: ['auth', 'me'],
    queryFn: async () => {
      try {
        const res = await api.get('/auth/me');
        return unwrap<UserProfile>(res);
      } catch {
        return null;
      }
    },
    staleTime: 60_000,
    enabled: loadUser,
    retry: false,
  });

  const loginMutation = useMutation({
    retry: false,
    mutationFn: async (payload: { email: string; password: string; totpCode?: string }) => {
      const res = await api.post('/auth/login', payload);
      return unwrap<LoginResponse>(res);
    },
    onSuccess: (data) => {
      if (!data.mfaRequired) {
        qc.removeQueries({ predicate: (query) => query.queryKey[0] !== 'auth' });
        qc.setQueryData(['auth', 'me'], data.user);
      }
    },
  });

  const logoutMutation = useMutation({
    mutationFn: async () => {
      await api.post('/auth/logout');
    },
    onSuccess: () => {
      qc.setQueryData(['auth', 'me'], null);
      qc.clear();
    },
  });

  const defaultRouteForRole = (role?: Role) => {
    switch (role) {
      case 'ADMIN':
        return '/admin';
      case 'TEACHER':
        return '/teacher';
      case 'STUDENT':
        return '/student';
      case 'PARENT':
        return '/parent';
      default:
        return '/';
    }
  };

  return {
    user: meQuery.data ?? null,
    isLoading: meQuery.isLoading,
    loginMutation,
    logoutMutation,
    defaultRouteForRole,
    refetchUser: meQuery.refetch,
  };
}
