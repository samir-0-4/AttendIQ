import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { CalculatorPage } from '../src/features/attendance/CalculatorPage';
import { LoginPage } from '../src/features/auth/AuthPages';
import { LandingPage } from '../src/features/auth/LandingPage';
import { useAppStore } from '../src/store/useAppStore';
import { api } from '../src/services/api';
import { invalidateReadiness } from '../src/services/readiness';

function renderWithProviders(ui: React.ReactElement) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={qc}>
      <MemoryRouter>{ui}</MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('AttendIQ Frontend Suite', () => {
  afterEach(() => {
    invalidateReadiness();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it('renders LandingPage with tagline and primary CTAs', () => {
    renderWithProviders(<LandingPage />);
    expect(screen.getAllByText(/Intelligent Attendance\. Smarter Education\./i).length).toBeGreaterThanOrEqual(1);
    expect(screen.getByRole('link', { name: /Open Campus Portal/i })).toBeInTheDocument();
  });

  it('validates LoginPage email and password fields on submit', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json({ status: 'UP' })));
    renderWithProviders(<LoginPage />);
    fireEvent.click(await screen.findByRole('button', { name: /^Sign In$/i }));
    expect(await screen.findByText(/Enter a valid email address/i)).toBeInTheDocument();
    expect(await screen.findByText(/Password is required/i)).toBeInTheDocument();
  });

  it('gates sign-in on readiness and never resubmits after a login outage', async () => {
    let confirmReadiness!: (response: Response) => void;
    const fetch = vi.fn()
      .mockImplementationOnce(() => new Promise<Response>((resolve) => { confirmReadiness = resolve; }))
      .mockResolvedValue(Response.json({ status: 'UP' }));
    vi.stubGlobal('fetch', fetch);
    const post = vi.spyOn(api, 'post').mockRejectedValue({ isAxiosError: true, response: { status: 504 } });

    renderWithProviders(<LoginPage />);
    expect(screen.getByRole('status')).toHaveTextContent('Connecting to AttendIQ');
    expect(screen.queryByRole('button', { name: /^Sign In$/i })).toBeNull();
    expect(post).not.toHaveBeenCalled();
    confirmReadiness(Response.json({ status: 'UP' }));
    await screen.findByRole('button', { name: /^Sign In$/i });
    fireEvent.change(screen.getByLabelText('Email address'), { target: { value: 'admin@example.test' } });
    fireEvent.change(screen.getByLabelText('Password'), { target: { value: 'example-password' } });
    fireEvent.click(screen.getByRole('button', { name: /^Sign In$/i }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Select Sign In to submit again.');
    expect(screen.getByLabelText('Email address')).toHaveValue('admin@example.test');
    await waitFor(() => expect(fetch).toHaveBeenCalledTimes(2));
    expect(post).toHaveBeenCalledTimes(1);
  });

  it('computes the public attendance recovery plan from entered lecture counts', async () => {
    renderWithProviders(<CalculatorPage publicMode />);
    fireEvent.change(screen.getByLabelText('Finalized lectures with attendance'), { target: { value: '28' } });
    fireEvent.change(screen.getByLabelText('Attendance credit'), { target: { value: '19' } });
    fireEvent.change(screen.getByLabelText('Remaining scheduled lectures'), { target: { value: '18' } });
    fireEvent.click(screen.getByRole('button', { name: 'Calculate' }));
    expect(await screen.findByText('67.86%')).toBeInTheDocument();
    expect(screen.getByText(/Attend the next 8 lecture/)).toBeInTheDocument();
  });

  it('toggles dark mode theme cleanly in store', () => {
    const initial = useAppStore.getState().darkMode;
    useAppStore.getState().toggleDarkMode();
    expect(useAppStore.getState().darkMode).toBe(!initial);
    expect(document.documentElement.classList.contains('dark')).toBe(!initial);
  });
});
