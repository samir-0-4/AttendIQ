import React from 'react';
import { Navigate } from 'react-router-dom';
import { useAuth } from '../hooks/useAuth';
import { useServiceReadiness } from '../hooks/useServiceReadiness';
import { ServiceStarting } from '../components/ui/ServiceStarting';
import type { Role } from '../types/api';

export function ServiceReadyRoute({ children }: { children: React.ReactNode }) {
  const { status, retry } = useServiceReadiness();
  return status === 'ready' ? <>{children}</> : <ServiceStarting status={status} retry={retry} />;
}

export function ProtectedRoute({
  allowedRoles,
  children,
}: {
  allowedRoles?: Role[];
  children: React.ReactNode;
}) {
  const { user, isLoading, defaultRouteForRole } = useAuth();

  if (isLoading) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-slate-50 dark:bg-slate-950">
        <div className="h-6 w-6 animate-spin rounded-full border-2 border-brand-600 border-t-transparent" />
      </div>
    );
  }

  if (!user) {
    return <Navigate to="/login" replace />;
  }

  if (user.mustChangePassword) {
    return <Navigate to="/change-temporary-password" replace />;
  }

  if (allowedRoles && !allowedRoles.includes(user.role)) {
    return <Navigate to={defaultRouteForRole(user.role)} replace />;
  }

  return <>{children}</>;
}
