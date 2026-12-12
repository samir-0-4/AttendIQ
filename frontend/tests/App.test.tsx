import { render, screen, fireEvent } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { CalculatorPage } from '../src/features/attendance/CalculatorPage';
import { LoginPage } from '../src/features/auth/AuthPages';
import { LandingPage } from '../src/features/auth/LandingPage';
import { useAppStore } from '../src/store/useAppStore';

function renderWithProviders(ui: React.ReactElement) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={qc}>
      <MemoryRouter>{ui}</MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('AttendIQ Frontend Suite', () => {
  it('renders LandingPage with tagline and primary CTAs', () => {
    renderWithProviders(<LandingPage />);
    expect(screen.getAllByText(/Intelligent Attendance\. Smarter Education\./i).length).toBeGreaterThanOrEqual(1);
    expect(screen.getByRole('link', { name: /Open Campus Portal/i })).toBeInTheDocument();
  });

  it('validates LoginPage email and password fields on submit', async () => {
    renderWithProviders(<LoginPage />);
    fireEvent.click(screen.getByRole('button', { name: /^Sign In$/i }));
    expect(await screen.findByText(/Enter a valid email address/i)).toBeInTheDocument();
    expect(await screen.findByText(/Password is required/i)).toBeInTheDocument();
  });

  it('computes attendance recovery accurately in CalculatorPage', () => {
    renderWithProviders(<CalculatorPage publicMode />);
    expect(screen.getByText('Smart Attendance Calculator')).toBeInTheDocument();
    // Default is 19 / 28 = 67.86%, target 75% -> ceil((0.75*28 - 19)/0.25) = 8 classes
    expect(screen.getByText('67.86%')).toBeInTheDocument();
    expect(screen.getByText('8 classes')).toBeInTheDocument();
  });

  it('toggles dark mode theme cleanly in store', () => {
    const initial = useAppStore.getState().darkMode;
    useAppStore.getState().toggleDarkMode();
    expect(useAppStore.getState().darkMode).toBe(!initial);
    expect(document.documentElement.classList.contains('dark')).toBe(!initial);
  });
});
