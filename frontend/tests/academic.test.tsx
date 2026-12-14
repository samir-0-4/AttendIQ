import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { AcademicPanel } from '../src/features/academic/AcademicManager';
import { CampusSetupPage } from '../src/features/academic/AcademicPages';
import { api } from '../src/services/api';

function renderPage(page: React.ReactElement) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={queryClient}><MemoryRouter>{page}</MemoryRouter></QueryClientProvider>);
}

afterEach(() => vi.restoreAllMocks());

describe('Academic management', () => {
  it('edits and archives a classroom through the academic screen', async () => {
    const user = userEvent.setup();
    const classroom = { id: 1, roomCode: 'R101', building: 'East', floor: '1', capacity: 40, archived: false };
    const mockGet = vi.spyOn(api, 'get').mockResolvedValue({ data: { data: [classroom] } });
    const mockSave = vi.spyOn(api, 'put').mockImplementation(async (_url, changes) => {
      Object.assign(classroom, changes);
      return { data: { data: classroom } };
    });
    const mockArchive = vi.spyOn(api, 'delete').mockImplementation(async () => {
      classroom.archived = true;
      return { data: { data: classroom } };
    });

    renderPage(<AcademicPanel module="classrooms" />);
    await screen.findByRole('cell', { name: 'R101' });
    await user.click(screen.getByRole('button', { name: 'Edit' }));
    const capacity = screen.getByRole('spinbutton', { name: 'Seat capacity' });
    await user.clear(capacity);
    await user.type(capacity, '48');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByRole('cell', { name: '48' })).toBeInTheDocument();
    expect(mockSave).toHaveBeenCalledWith('/classrooms/1', { roomCode: 'R101', building: 'East', floor: '1', capacity: 48 });

    await user.click(screen.getByRole('button', { name: 'Archive' }));
    expect(screen.getByRole('heading', { name: 'Archive R101?' })).toBeInTheDocument();
    await user.click(screen.getAllByRole('button', { name: 'Archive' })[0]);
    expect(await screen.findByRole('cell', { name: 'archived' })).toBeInTheDocument();
    expect(mockArchive).toHaveBeenCalledWith('/classrooms/1');
    expect(mockGet).toHaveBeenCalledWith('/classrooms');
  });

  it('resumes a server-saved wizard step and keeps launch gated on unmet requirements', async () => {
    const user = userEvent.setup();
    const setup = { step: 7, completed: false, completedAt: null, requirements: [{ step: 2, label: 'Active academic year', met: false }] };
    vi.spyOn(api, 'get').mockResolvedValue({ data: { data: setup } });
    const save = vi.spyOn(api, 'put').mockImplementation(async (_url, request) => ({
      data: { data: { ...setup, step: (request as { step: number }).step } },
    }));
    renderPage(<CampusSetupPage />);
    expect(await screen.findByText('Step 7 of 9')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Add or edit teachers' })).toHaveAttribute('href', '/admin/teachers');
    await user.click(screen.getByRole('button', { name: /Review and Launch/ }));
    expect(await screen.findByRole('button', { name: 'Complete setup' })).toBeDisabled();
    expect(screen.getByText('Active academic year')).toBeInTheDocument();
    expect(save).toHaveBeenCalledWith('/campus-setup/step', { step: 9 });
  });
});
