import { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { ShieldCheck, KeyRound, ArrowLeft } from 'lucide-react';
import { useAuth } from '../../hooks/useAuth';
import { api, extractErrorMessage, unwrap } from '../../services/api';
import { useAppStore } from '../../store/useAppStore';
import { Button, Card, Input, PageHeader, Select } from '../../components/ui/Primitives';
import type { Role } from '../../types/api';

const loginSchema = z.object({
  email: z.string().email('Enter a valid email address'),
  password: z.string().min(1, 'Password is required'),
  totpCode: z.string().optional(),
});

const registerSchema = z.object({
  fullName: z.string().min(2, 'Full name is required'),
  email: z.string().email('Enter a valid email address'),
  password: z.string().min(8, 'Password must be at least 8 characters'),
  role: z.enum(['ADMIN', 'TEACHER', 'STUDENT', 'PARENT']),
  institutionName: z.string().optional(),
  institutionCode: z.string().optional(),
  identifierCode: z.string().optional(),
});

export function LoginPage() {
  const { loginMutation, defaultRouteForRole } = useAuth();
  const addToast = useAppStore((s) => s.addToast);
  const navigate = useNavigate();
  const [mfaNeeded, setMfaNeeded] = useState(false);

  const {
    register,
    handleSubmit,
    setValue,
    formState: { errors },
  } = useForm<z.infer<typeof loginSchema>>({
    resolver: zodResolver(loginSchema),
  });

  const onSubmit = async (values: z.infer<typeof loginSchema>) => {
    try {
      const res = await loginMutation.mutateAsync(values);
      if (res.mfaRequired) {
        setMfaNeeded(true);
        addToast({ title: 'MFA Required', description: 'Enter your 6-digit authenticator code.', variant: 'info' });
        return;
      }
      addToast({ title: 'Welcome back', description: `Signed in as ${res.user.fullName}`, variant: 'success' });
      navigate(defaultRouteForRole(res.user.role));
    } catch (err) {
      addToast({ title: 'Sign in failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-slate-50 px-4 py-12 dark:bg-slate-950">
      <div className="w-full max-w-md space-y-6">
        <div className="text-center">
          <Link to="/" className="inline-flex items-center gap-2 text-sm font-semibold text-slate-900 dark:text-white">
            <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-brand-600 text-xs font-bold text-white">
              AQ
            </span>
            <span>AttendIQ</span>
          </Link>
          <h1 className="mt-4 text-2xl font-semibold tracking-tight">Sign in to your account</h1>
          <p className="mt-1 text-sm text-slate-500">Intelligent Attendance. Smarter Education.</p>
        </div>

        <Card className="p-6">
          <form onSubmit={handleSubmit(onSubmit)} className="space-y-4">
            <Input
              label="Email address"
              type="email"
              placeholder="name@institution.edu"
              error={errors.email?.message}
              {...register('email')}
            />
            <Input
              label="Password"
              type="password"
              placeholder="••••••••"
              error={errors.password?.message}
              {...register('password')}
            />
            {mfaNeeded && (
              <Input
                label="Authenticator Code (TOTP)"
                placeholder="123456"
                maxLength={6}
                {...register('totpCode')}
              />
            )}
            <div className="flex items-center justify-between text-xs">
              <Link to="/forgot-password" className="font-medium text-brand-600 hover:underline">
                Forgot password?
              </Link>
              <Link to="/register" className="text-slate-600 hover:underline dark:text-slate-400">
                Create account
              </Link>
            </div>
            <Button type="submit" className="w-full" disabled={loginMutation.isPending}>
              {loginMutation.isPending ? 'Signing in...' : mfaNeeded ? 'Verify & Sign In' : 'Sign In'}
            </Button>
          </form>

          {import.meta.env.DEV && (
            <div className="mt-5 border-t border-slate-200 pt-4 dark:border-slate-800">
              <p className="mb-2 text-[11px] font-medium uppercase tracking-wider text-slate-400">
                Local Dev Demo Accounts (ATQ-UNI)
              </p>
              <div className="grid grid-cols-2 gap-1.5">
                {[
                  { label: 'Admin', email: 'admin@attendiq.dev' },
                  { label: 'Teacher', email: 'teacher@attendiq.dev' },
                  { label: 'Student', email: 'student@attendiq.dev' },
                  { label: 'Parent', email: 'parent@attendiq.dev' },
                ].map((d) => (
                  <button
                    key={d.label}
                    type="button"
                    onClick={() => {
                      setValue('email', d.email);
                      setValue('password', 'AttendIQ@2026');
                    }}
                    className="rounded-md border border-slate-200 px-2.5 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:text-slate-300 dark:hover:bg-slate-800"
                  >
                    Fill {d.label}
                  </button>
                ))}
              </div>
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}

export function RegisterPage() {
  const addToast = useAppStore((s) => s.addToast);
  const navigate = useNavigate();
  const [submitting, setSubmitting] = useState(false);

  const {
    register,
    watch,
    handleSubmit,
    formState: { errors },
  } = useForm<z.infer<typeof registerSchema>>({
    resolver: zodResolver(registerSchema),
    defaultValues: { role: 'STUDENT' },
  });

  const selectedRole = watch('role') as Role;

  const onSubmit = async (values: z.infer<typeof registerSchema>) => {
    setSubmitting(true);
    try {
      await api.post('/auth/register', values);
      addToast({ title: 'Account created', description: 'You can now sign in to AttendIQ.', variant: 'success' });
      navigate('/login');
    } catch (err) {
      addToast({ title: 'Registration failed', description: extractErrorMessage(err), variant: 'error' });
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-slate-50 px-4 py-12 dark:bg-slate-950">
      <div className="w-full max-w-md space-y-6">
        <div className="text-center">
          <Link to="/" className="inline-flex items-center gap-2 text-sm font-semibold">
            <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-brand-600 text-xs font-bold text-white">
              AQ
            </span>
            <span>AttendIQ</span>
          </Link>
          <h1 className="mt-4 text-2xl font-semibold tracking-tight">Create your account</h1>
          <p className="mt-1 text-sm text-slate-500">Join an existing institution or register a new campus.</p>
        </div>

        <Card className="p-6">
          <form onSubmit={handleSubmit(onSubmit)} className="space-y-4">
            <Input label="Full Name" placeholder="Jane Doe" error={errors.fullName?.message} {...register('fullName')} />
            <Input label="Email" type="email" placeholder="jane@university.edu" error={errors.email?.message} {...register('email')} />
            <Input label="Password" type="password" placeholder="Min 8 characters" error={errors.password?.message} {...register('password')} />
            <Select label="Role" {...register('role')}>
              <option value="STUDENT">Student</option>
              <option value="TEACHER">Teacher</option>
              <option value="PARENT">Parent / Guardian</option>
              <option value="ADMIN">Institution Admin (New Campus)</option>
            </Select>

            {selectedRole === 'ADMIN' ? (
              <>
                <Input label="Institution Name" placeholder="Springfield Institute of Technology" {...register('institutionName')} />
                <Input label="Institution Code (Optional)" placeholder="ATQ-UNI" {...register('institutionCode')} />
              </>
            ) : (
              <>
                <Input label="Institution Code" placeholder="ATQ-UNI" {...register('institutionCode')} />
                {(selectedRole === 'STUDENT' || selectedRole === 'TEACHER') && (
                  <Input
                    label={selectedRole === 'STUDENT' ? 'Roll Number (Optional)' : 'Employee Code (Optional)'}
                    placeholder={selectedRole === 'STUDENT' ? 'CSE2026001' : 'FAC-201'}
                    {...register('identifierCode')}
                  />
                )}
              </>
            )}

            <Button type="submit" className="w-full" disabled={submitting}>
              {submitting ? 'Creating account...' : 'Create Account'}
            </Button>
          </form>
          <p className="mt-4 text-center text-xs text-slate-500">
            Already registered?{' '}
            <Link to="/login" className="font-medium text-brand-600 hover:underline">
              Sign in
            </Link>
          </p>
        </Card>
      </div>
    </div>
  );
}

export function ForgotPasswordPage() {
  const [email, setEmail] = useState('');
  const [sent, setSent] = useState(false);
  const addToast = useAppStore((s) => s.addToast);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/auth/forgot-password', { email });
      setSent(true);
      addToast({ title: 'Request sent', description: 'Check your email for reset instructions.', variant: 'success' });
    } catch (err) {
      addToast({ title: 'Error', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-slate-50 px-4 dark:bg-slate-950">
      <Card className="w-full max-w-md p-6">
        <h1 className="text-lg font-semibold">Reset your password</h1>
        <p className="mt-1 text-xs text-slate-500">Enter your campus email to receive a password reset token.</p>
        {sent ? (
          <div className="mt-4 space-y-3 text-sm text-emerald-700 dark:text-emerald-400">
            <p>If an account exists for {email}, reset instructions have been dispatched.</p>
            <Link to="/reset-password" className="inline-block font-medium text-brand-600 hover:underline">
              Enter reset token →
            </Link>
          </div>
        ) : (
          <form onSubmit={handleSubmit} className="mt-4 space-y-4">
            <Input label="Email" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
            <Button type="submit" className="w-full">Send Reset Instructions</Button>
          </form>
        )}
        <Link to="/login" className="mt-4 inline-flex items-center gap-1 text-xs text-slate-500 hover:text-slate-900">
          <ArrowLeft className="h-3.5 w-3.5" /> Back to Sign In
        </Link>
      </Card>
    </div>
  );
}

export function ResetPasswordPage() {
  const [params] = useSearchParams();
  const [token, setToken] = useState(params.get('token') || '');
  const [newPassword, setNewPassword] = useState('');
  const addToast = useAppStore((s) => s.addToast);
  const navigate = useNavigate();

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/auth/reset-password', { token, newPassword });
      addToast({ title: 'Password updated', description: 'You may now sign in with your new password.', variant: 'success' });
      navigate('/login');
    } catch (err) {
      addToast({ title: 'Reset failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-slate-50 px-4 dark:bg-slate-950">
      <Card className="w-full max-w-md p-6">
        <h1 className="text-lg font-semibold">Set new password</h1>
        <form onSubmit={handleSubmit} className="mt-4 space-y-4">
          <Input label="Reset Token" required value={token} onChange={(e) => setToken(e.target.value)} />
          <Input label="New Password" type="password" required minLength={8} value={newPassword} onChange={(e) => setNewPassword(e.target.value)} />
          <Button type="submit" className="w-full">Update Password</Button>
        </form>
      </Card>
    </div>
  );
}

export function SecuritySettingsPage() {
  const { user, refetchUser, logoutMutation } = useAuth();
  const addToast = useAppStore((s) => s.addToast);
  const navigate = useNavigate();
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [mfaSecret, setMfaSecret] = useState<string | null>(null);
  const [mfaCode, setMfaCode] = useState('');
  const [disablePw, setDisablePw] = useState('');

  const handleChangePassword = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/auth/change-password', { currentPassword, newPassword });
      addToast({ title: 'Password updated', description: 'Please sign in again.', variant: 'success' });
      await logoutMutation.mutateAsync();
      navigate('/login');
    } catch (err) {
      addToast({ title: 'Failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleSetupMfa = async () => {
    try {
      const res = unwrap<{ secret: string }>(await api.post('/auth/mfa/setup'));
      setMfaSecret(res.secret);
    } catch (err) {
      addToast({ title: 'MFA setup failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleEnableMfa = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/auth/mfa/enable', { code: mfaCode });
      addToast({ title: 'MFA Enabled', description: 'Two-factor authentication is now active.', variant: 'success' });
      setMfaSecret(null);
      setMfaCode('');
      refetchUser();
    } catch (err) {
      addToast({ title: 'Verification failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleDisableMfa = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api.post('/auth/mfa/disable', { password: disablePw });
      addToast({ title: 'MFA Disabled', variant: 'info' });
      setDisablePw('');
      refetchUser();
    } catch (err) {
      addToast({ title: 'Failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  const handleRevokeAll = async () => {
    await api.post('/auth/logout-all');
    addToast({ title: 'All sessions revoked', variant: 'info' });
    navigate('/login');
  };

  return (
    <div>
      <PageHeader title="Account Security" description="Manage your password, active sessions, and TOTP multi-factor authentication." />
      <div className="grid gap-6 md:grid-cols-2">
        <Card className="p-5">
          <div className="mb-4 flex items-center gap-2">
            <KeyRound className="h-4 w-4 text-brand-600" />
            <h2 className="text-sm font-semibold">Change Password</h2>
          </div>
          <form onSubmit={handleChangePassword} className="space-y-3">
            <Input label="Current Password" type="password" required value={currentPassword} onChange={(e) => setCurrentPassword(e.target.value)} />
            <Input label="New Password" type="password" required minLength={8} value={newPassword} onChange={(e) => setNewPassword(e.target.value)} />
            <div className="flex flex-wrap gap-2 pt-1">
              <Button type="submit">Update Password</Button>
              <Button type="button" variant="outline" onClick={handleRevokeAll}>
                Revoke All Sessions
              </Button>
            </div>
          </form>
        </Card>

        <Card className="p-5">
          <div className="mb-4 flex items-center gap-2">
            <ShieldCheck className="h-4 w-4 text-brand-600" />
            <h2 className="text-sm font-semibold">Two-Factor Authentication (TOTP)</h2>
          </div>
          {user?.mfaEnabled ? (
            <form onSubmit={handleDisableMfa} className="space-y-3">
              <p className="text-xs text-emerald-700 dark:text-emerald-400">
                TOTP Multi-Factor Authentication is currently enabled on your account.
              </p>
              <Input label="Confirm Password to Disable" type="password" required value={disablePw} onChange={(e) => setDisablePw(e.target.value)} />
              <Button type="submit" variant="danger">Disable MFA</Button>
            </form>
          ) : mfaSecret ? (
            <form onSubmit={handleEnableMfa} className="space-y-3">
              <p className="text-xs text-slate-600 dark:text-slate-400">
                Add this secret key to your authenticator app (Google Authenticator, 1Password, or Authy), then enter the 6-digit code:
              </p>
              <div className="rounded-lg border border-slate-200 bg-slate-50 p-2.5 font-mono text-xs break-all dark:border-slate-700 dark:bg-slate-950">
                {mfaSecret}
              </div>
              <Input label="6-Digit Verification Code" required maxLength={6} value={mfaCode} onChange={(e) => setMfaCode(e.target.value)} />
              <Button type="submit">Verify &amp; Enable MFA</Button>
            </form>
          ) : (
            <div className="space-y-3">
              <p className="text-xs text-slate-600 dark:text-slate-400">
                Protect your account with time-based one-time passwords. Recommended for administrators and faculty.
              </p>
              <Button onClick={handleSetupMfa}>Set Up Authenticator App</Button>
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}
