import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router-dom';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { ShieldCheck, KeyRound, ArrowLeft } from 'lucide-react';
import { useAuth } from '../../hooks/useAuth';
import { useServiceReadiness } from '../../hooks/useServiceReadiness';
import { api, extractErrorMessage, isServiceUnavailable, unwrap } from '../../services/api';
import { useAppStore } from '../../store/useAppStore';
import { Button, Card, Input, PageHeader, Select } from '../../components/ui/Primitives';
import { ServiceStarting } from '../../components/ui/ServiceStarting';

const isDemo = import.meta.env.VITE_DEMO_MODE === 'true';

const loginSchema = z.object({
  email: z.string().email('Enter a valid email address'),
  password: z.string().min(1, 'Password is required'),
  totpCode: z.string().optional(),
});

const registerSchema = z.object({
  fullName: z.string().trim().min(2, 'Full name is required').max(150),
  email: z.string().trim().email('Enter a valid email address').max(200),
  password: z.string().min(8, 'Use at least 8 characters').max(72),
  confirmPassword: z.string().min(8, 'Confirm your password').max(72),
  institutionName: z.string().trim().min(1, 'Institution name is required').max(200),
  institutionCode: z.string().trim().max(64).refine((value) => !value || /^[a-z0-9][a-z0-9-]{2,63}$/i.test(value), 'Use 3–64 letters, digits or hyphens'),
  institutionType: z.enum(['UNIVERSITY', 'COLLEGE', 'SCHOOL', 'TRAINING_CENTER', 'OTHER']),
  timezone: z.string().min(1, 'Choose an institution timezone'),
  acceptedTerms: z.boolean().refine((accepted) => accepted, 'Accept the privacy policy and terms to continue'),
}).refine((values) => values.password === values.confirmPassword, {
  path: ['confirmPassword'], message: 'Passwords must match',
});

function emailToken(params: URLSearchParams) {
  return new URLSearchParams(window.location.hash.slice(1)).get('token') || params.get('token') || '';
}

export function LoginPage() {
  const { loginMutation, defaultRouteForRole } = useAuth({ loadUser: false });
  const { status, retry } = useServiceReadiness();
  const addToast = useAppStore((s) => s.addToast);
  const navigate = useNavigate();
  const [mfaNeeded, setMfaNeeded] = useState(false);
  const [passwordVisible, setPasswordVisible] = useState(false);
  const [connectionInterrupted, setConnectionInterrupted] = useState(false);

  const {
    register,
    handleSubmit,
    setValue,
    formState: { errors },
  } = useForm<z.infer<typeof loginSchema>>({
    resolver: zodResolver(loginSchema),
  });

  const onSubmit = async (values: z.infer<typeof loginSchema>) => {
    if (status !== 'ready' || loginMutation.isPending) return;
    setConnectionInterrupted(false);
    try {
      const res = await loginMutation.mutateAsync(values);
      if (res.mfaRequired) {
        setMfaNeeded(true);
        addToast({ title: 'MFA Required', description: 'Enter your 6-digit authenticator code.', variant: 'info' });
        return;
      }
      addToast({ title: 'Welcome back', description: `Signed in as ${res.user.fullName}`, variant: 'success' });
      const target = res.user.mustChangePassword
        ? '/change-temporary-password'
        : res.user.role === 'ADMIN' && res.user.campusSetupCompleted === false
          ? '/admin/setup'
          : defaultRouteForRole(res.user.role);
      navigate(target);
    } catch (err) {
      if (isServiceUnavailable(err)) {
        setConnectionInterrupted(true);
        retry();
        return;
      }
      addToast({ title: 'Sign in failed', description: extractErrorMessage(err), variant: 'error' });
    }
  };

  if (status !== 'ready') return <ServiceStarting status={status} retry={retry} />;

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
          <p className="mt-2 text-sm text-slate-600 dark:text-slate-400">{isDemo
            ? 'Choose a demo role below, then select Sign In to explore a sample campus.'
            : 'Students, teachers, and parents receive their account access from their institution administrator or authorized staff.'}</p>
        </div>

        <Card className="p-6">
          <form onSubmit={handleSubmit(onSubmit)} className="space-y-4">
            <Input
              label="Email address"
              type="email"
              autoComplete="username"
              placeholder="name@institution.edu"
              error={errors.email?.message}
              {...register('email')}
            />
            <Input
              label="Password"
              type={passwordVisible ? 'text' : 'password'}
              autoComplete="current-password"
              placeholder="••••••••"
              error={errors.password?.message}
              {...register('password')}
            />
            <Button type="button" size="sm" variant="ghost" aria-pressed={passwordVisible} onClick={() => setPasswordVisible((visible) => !visible)}>
              {passwordVisible ? 'Hide password' : 'Show password'}
            </Button>
            {mfaNeeded && (
              <Input
                label="Authenticator Code (TOTP)"
                placeholder="123456"
                maxLength={6}
                {...register('totpCode')}
              />
            )}
            {!isDemo && <div className="flex items-center justify-between text-xs">
              <Link to="/forgot-password" className="font-medium text-brand-600 hover:underline">
                Forgot password?
              </Link>
              <Link to="/register" className="text-slate-600 hover:underline dark:text-slate-400">
                Register an institution
              </Link>
            </div>}
            {connectionInterrupted && <p role="alert" className="text-sm text-amber-700 dark:text-amber-300">The previous sign-in request did not return a result. Select Sign In to submit again.</p>}
            <Button type="submit" className="w-full" disabled={loginMutation.isPending}>
              {loginMutation.isPending ? 'Signing in...' : mfaNeeded ? 'Verify & Sign In' : 'Sign In'}
            </Button>
          </form>
          {!isDemo && <p className="mt-4 text-sm text-slate-600 dark:text-slate-400">Open the activation link from your invitation email. If it has expired or you need temporary access, contact your institution administrator.</p>}

          {(import.meta.env.DEV || isDemo) && (
            <div className="mt-5 border-t border-slate-200 pt-4 dark:border-slate-800">
              <p className="mb-2 text-[11px] font-medium uppercase tracking-wider text-slate-400">
                Synthetic Demo Accounts (ATQ-UNI)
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
  const [recipient, setRecipient] = useState('');
  const [message, setMessage] = useState('');
  const availability = useQuery({
    queryKey: ['auth', 'registration-status'],
    queryFn: async () => unwrap<{ available: boolean }>(await api.get('/auth/registration-status')),
    enabled: !isDemo,
    retry: false,
  });
  const timezones = Intl.supportedValuesOf ? Intl.supportedValuesOf('timeZone') : ['Asia/Kolkata', 'Europe/London', 'America/New_York'];
  const detectedTimezone = Intl.DateTimeFormat().resolvedOptions().timeZone;
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<z.infer<typeof registerSchema>>({
    resolver: zodResolver(registerSchema),
    defaultValues: {
      institutionType: 'COLLEGE', institutionCode: '', acceptedTerms: false,
      timezone: timezones.includes(detectedTimezone) ? detectedTimezone : 'UTC',
    },
  });

  async function submit(values: z.infer<typeof registerSchema>) {
    if (availability.data?.available !== true) return;
    setMessage('');
    try {
      await api.post('/auth/register', values);
      setRecipient(values.email);
    } catch (error) {
      setMessage(extractErrorMessage(error));
    }
  }

  if (isDemo || availability.data?.available === false) {
    return <AccountPage title="Registration is unavailable"
      description={isDemo ? 'Use a sample account to explore the demo.' : 'New accounts require a verification email. Email delivery is currently unavailable.'}>
      <Link className="text-sm font-medium text-brand-600 underline" to="/login">Back to sign in</Link>
    </AccountPage>;
  }

  if (!availability.data) {
    return <AccountPage title="Register a new institution" description="Checking verification email availability.">
      {availability.isError
        ? <div className="space-y-3"><p role="alert" className="text-sm">We couldn’t check email availability.</p><Button onClick={() => void availability.refetch()}>Try again</Button></div>
        : <p role="status" className="text-sm">Checking registration availability…</p>}
    </AccountPage>;
  }

  return (
    <AccountPage title={recipient ? 'Check your email' : 'Register a new institution'}
      description={recipient ? `Open the verification link sent to ${recipient} and confirm the password you just set.` : 'Create an institution and its first administrator account.'}>
      {recipient ? (
        <div className="space-y-4 text-sm">
          <p>The link expires after 24 hours. Start registration again if you need a new link.</p>
          <Button type="button" variant="outline" onClick={() => setRecipient('')}>Back to registration</Button>
        </div>
      ) : (
        <form onSubmit={handleSubmit(submit)} className="space-y-4">
          <Input label="Administrator full name" autoComplete="name" error={errors.fullName?.message} {...register('fullName')} />
          <Input label="Administrator email" type="email" autoComplete="email" error={errors.email?.message} {...register('email')} />
          <div className="grid gap-4 sm:grid-cols-2">
            <Input label="Password" type="password" autoComplete="new-password" error={errors.password?.message} {...register('password')} />
            <Input label="Confirm password" type="password" autoComplete="new-password" error={errors.confirmPassword?.message} {...register('confirmPassword')} />
          </div>
          <Input label="Institution name" autoComplete="organization" error={errors.institutionName?.message} {...register('institutionName')} />
          <Select label="Institution type" {...register('institutionType')}>
            <option value="COLLEGE">College</option>
            <option value="UNIVERSITY">University</option>
            <option value="SCHOOL">School</option>
            <option value="TRAINING_CENTER">Training center</option>
            <option value="OTHER">Other</option>
          </Select>
          <Input label="Institution code (optional)" placeholder="ATQ-UNI" error={errors.institutionCode?.message} {...register('institutionCode')} />
          <Select label="Institution timezone" {...register('timezone')}>
            <option value="UTC">UTC</option>
            {timezones.map((timezone) => <option key={timezone} value={timezone}>{timezone}</option>)}
          </Select>
          <label className="flex gap-3 text-sm">
            <input type="checkbox" className="mt-1 h-4 w-4" {...register('acceptedTerms')} />
            <span>I agree to the <Link className="text-brand-600 underline" to="/privacy" target="_blank">privacy policy</Link> and <Link className="text-brand-600 underline" to="/terms" target="_blank">terms of use</Link>.</span>
          </label>
          {errors.acceptedTerms && <p role="alert" className="text-sm text-red-600">{errors.acceptedTerms.message}</p>}
          {message && <p role="alert" className="text-sm text-red-600">{message}</p>}
          <Button type="submit" className="w-full" disabled={isSubmitting}>
            {isSubmitting ? 'Sending verification…' : 'Send verification email'}
          </Button>
          <p className="text-center text-sm text-slate-600 dark:text-slate-400">Already have an account? <Link className="text-brand-600 underline" to="/login">Sign in</Link></p>
        </form>
      )}
    </AccountPage>
  );
}

function AccountPage({ title, description, children }: { title: string; description: string; children: React.ReactNode }) {
  return (
    <main className="flex min-h-screen items-center justify-center bg-slate-50 px-4 py-12 dark:bg-slate-950">
      <div className="w-full max-w-xl space-y-5">
        <div className="text-center">
          <Link to="/" className="text-sm font-semibold text-brand-600">AttendIQ</Link>
          <h1 className="mt-2 text-2xl font-semibold tracking-tight">{title}</h1>
          <p className="mt-2 text-sm text-slate-600 dark:text-slate-400">{description}</p>
        </div>
        <Card className="p-4 sm:p-6">{children}</Card>
      </div>
    </main>
  );
}

export function VerifyEmailPage() {
  const [params] = useSearchParams();
  return <PasswordProofPage token={emailToken(params)} verification />;
}

export function ActivateAccountPage() {
  const [params] = useSearchParams();
  return <PasswordProofPage token={emailToken(params)} verification={false} />;
}

function PasswordProofPage({ token, verification }: { token: string; verification: boolean }) {
  const navigate = useNavigate();
  const toast = useAppStore((state) => state.addToast);
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    if (!verification && password !== confirmPassword) {
      setError('Passwords must match.');
      return;
    }
    setSaving(true);
    setError('');
    try {
      await api.post(verification ? '/auth/verify-email' : '/auth/activate-account', { token, password });
      toast({ title: verification ? 'Email verified' : 'Account activated', description: 'Sign in to continue.', variant: 'success' });
      navigate('/login', { replace: true });
    } catch (failure) {
      setError(extractErrorMessage(failure));
    } finally {
      setSaving(false);
    }
  }

  return (
    <AccountPage title={verification ? 'Verify your email' : 'Activate your account'}
      description={verification ? 'Confirm the password you chose when registering the institution.' : 'Set your personal password to accept the invitation.'}>
      {token ? <form className="space-y-4" onSubmit={submit}>
        <Input label={verification ? 'Registration password' : 'New password'} type="password" autoComplete={verification ? 'current-password' : 'new-password'} required minLength={8} maxLength={72} value={password} onChange={(event) => setPassword(event.target.value)} />
        {!verification && <Input label="Confirm new password" type="password" autoComplete="new-password" required minLength={8} maxLength={72} value={confirmPassword} onChange={(event) => setConfirmPassword(event.target.value)} />}
        {error && <p role="alert" className="text-sm text-red-600">{error}</p>}
        <Button type="submit" className="w-full" disabled={saving}>{saving ? 'Submitting…' : verification ? 'Verify email' : 'Activate account'}</Button>
      </form> : <p role="alert" className="text-sm">Open the complete link from your email to continue.</p>}
    </AccountPage>
  );
}

export function TemporaryPasswordPage() {
  const { user, isLoading, defaultRouteForRole, logoutMutation } = useAuth();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const toast = useAppStore((state) => state.addToast);
  const [password, setPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmation, setConfirmation] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  if (isLoading) return <AccountPage title="Change your temporary password" description="Loading your account…"><p role="status">Please wait.</p></AccountPage>;
  if (!user) return <Navigate to="/login" replace />;
  if (!user.mustChangePassword) return <Navigate to={defaultRouteForRole(user.role)} replace />;

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    if (newPassword !== confirmation) {
      setError('Passwords must match.');
      return;
    }
    setSaving(true);
    setError('');
    try {
      await api.post('/auth/change-password', { currentPassword: password, newPassword });
      queryClient.clear();
      toast({ title: 'Password updated', description: 'Sign in using your new password.', variant: 'success' });
      navigate('/login', { replace: true });
    } catch (failure) {
      setError(extractErrorMessage(failure));
    } finally {
      setSaving(false);
    }
  }

  return (
    <AccountPage title="Change your temporary password" description="Choose a private password before opening your dashboard.">
      <form className="space-y-4" onSubmit={submit}>
        <Input label="Temporary password" type="password" autoComplete="current-password" required value={password} onChange={(event) => setPassword(event.target.value)} />
        <Input label="New password" type="password" autoComplete="new-password" required minLength={8} maxLength={72} value={newPassword} onChange={(event) => setNewPassword(event.target.value)} />
        <Input label="Confirm new password" type="password" autoComplete="new-password" required minLength={8} maxLength={72} value={confirmation} onChange={(event) => setConfirmation(event.target.value)} />
        {error && <p role="alert" className="text-sm text-red-600">{error}</p>}
        <div className="flex flex-wrap gap-2">
          <Button type="submit" disabled={saving}>{saving ? 'Updating…' : 'Update password'}</Button>
          <Button type="button" variant="outline" onClick={() => {
            logoutMutation.mutate(undefined, { onSuccess: () => navigate('/login', { replace: true }), onError: (failure) => setError(extractErrorMessage(failure)) });
          }}>Sign out</Button>
        </div>
      </form>
    </AccountPage>
  );
}

export function PublicPolicyPage({ kind }: { kind: 'privacy' | 'terms' }) {
  const content = kind === 'privacy' ? [
    'AttendIQ stores the institution profile and administrator account details you supply. Your email verifies institutional registration and is used for account security notices.',
    'Your institution manages the academic records, attendance, and approved guardian links it enters. Your institution can tell you how it uses these records, who can access them, and how to request a correction.',
    'Biometric enrollment requires your consent. Contact your institution administrator to ask about available attendance methods, data retention, or account access.',
  ] : [
    'By registering an institution, you confirm that you are authorized to set up and administer that institution in AttendIQ.',
    'Keep your credentials private and provide access only to authorized people. Administrators are responsible for the records they enter, the accounts they approve, and the permissions they assign.',
    'Report unauthorized access or incorrect academic information to your institution administrator.',
  ];
  return <AccountPage title={kind === 'privacy' ? 'Privacy policy' : 'Terms of use'} description="AttendIQ institutional attendance">
    <div className="space-y-4 text-sm leading-6">{content.map((paragraph) => <p key={paragraph}>{paragraph}</p>)}</div>
  </AccountPage>;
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
  const [token, setToken] = useState(emailToken(params));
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
