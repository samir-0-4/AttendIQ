import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { StudentCheckInPage } from '../src/features/student/StudentPages';
import { api } from '../src/services/api';
import { useAppStore } from '../src/store/useAppStore';

const start = { name: 'Start Liveness Challenge' };
const complete = { name: 'Complete Challenge & Mark Present' };
const originalMediaDevices = Object.getOwnPropertyDescriptor(navigator, 'mediaDevices');

function setupCamera() {
  const stops = [vi.fn(), vi.fn()];
  const streams = stops.map((stop) => ({ getTracks: () => [{ stop }] }));
  const getUserMedia = vi.fn().mockResolvedValueOnce(streams[0]).mockResolvedValueOnce(streams[1]);
  Object.defineProperty(navigator, 'mediaDevices', { configurable: true, value: { getUserMedia } });
  vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({ drawImage: vi.fn() } as unknown as CanvasRenderingContext2D);
  vi.spyOn(HTMLCanvasElement.prototype, 'toBlob').mockImplementation((callback) => callback(new Blob(['camera frame'])));
  return { stops, streams };
}

function renderCheckIn(client: QueryClient) {
  return render(
    <MemoryRouter>
      <QueryClientProvider client={client}>
        <StudentCheckInPage />
      </QueryClientProvider>
    </MemoryRouter>,
  );
}

describe('Live face check-in camera lifecycle', () => {
  afterEach(() => {
    if (originalMediaDevices) Object.defineProperty(navigator, 'mediaDevices', originalMediaDevices);
    else Reflect.deleteProperty(navigator, 'mediaDevices');
    useAppStore.setState({ toasts: [] });
    vi.unstubAllEnvs();
    vi.restoreAllMocks();
  });

  it('does not offer physical camera check-in in the public demo', async () => {
    vi.stubEnv('VITE_DEMO_MODE', 'true');
    const { stops } = setupCamera();
    const post = vi.spyOn(api, 'post');
    vi.spyOn(api, 'get').mockResolvedValue({ data: { data: [] } });
    const client = new QueryClient();
    renderCheckIn(client);

    fireEvent.click(screen.getByRole('button', { name: 'Live Face Verification' }));
    expect(await screen.findByText(/public demo uses sample attendance/)).toBeVisible();
    expect(screen.queryByRole('button', start)).toBeNull();
    expect(navigator.mediaDevices.getUserMedia).not.toHaveBeenCalled();
    expect(stops[0]).not.toHaveBeenCalled();
    expect(post).not.toHaveBeenCalled();
  });

  it('blocks camera startup when biometric consent has not been granted', async () => {
    const { stops } = setupCamera();
    const post = vi.spyOn(api, 'post');
    vi.spyOn(api, 'get').mockImplementation(async (url) => {
      if (url === '/recognition/consent') {
        return { data: { data: { studentId: 1, consented: false, faceEnrolled: false, automaticCheckInAllowed: true } } };
      }
      return { data: { data: [{ id: 1, subjectCode: 'TEST', subjectName: 'Test lecture', startTime: '09:00', checkInAvailable: true }] } };
    });
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    renderCheckIn(client);

    fireEvent.click(screen.getByRole('button', { name: 'Live Face Verification' }));
    expect(await screen.findByText(/Biometric consent is required before live face verification/)).toBeVisible();
    expect(screen.getByRole('button', { name: 'Open Biometrics & Privacy' })).toBeVisible();
    expect(screen.queryByRole('button', start)).toBeNull();
    expect(navigator.mediaDevices.getUserMedia).not.toHaveBeenCalled();
    expect(stops[0]).not.toHaveBeenCalled();
    expect(post).not.toHaveBeenCalled();
  });

  it('shows policy restriction notice when automatic 2D face check-in is disabled', async () => {
    setupCamera();
    vi.spyOn(api, 'get').mockImplementation(async (url) => {
      if (url === '/recognition/consent') {
        return { data: { data: { studentId: 1, consented: true, faceEnrolled: true, automaticCheckInAllowed: false } } };
      }
      return { data: { data: [{ id: 1, subjectCode: 'TEST', subjectName: 'Test lecture', startTime: '09:00', checkInAvailable: true }] } };
    });
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    renderCheckIn(client);

    fireEvent.click(screen.getByRole('button', { name: 'Live Face Verification' }));
    expect(await screen.findByText(/Automatic 2D webcam check-in is restricted by institution policy/)).toBeVisible();
    expect(screen.queryByRole('button', start)).toBeNull();
    expect(navigator.mediaDevices.getUserMedia).not.toHaveBeenCalled();
  });

  it.each(['rejection', 'timeout'])('stops the camera after a %s and requires a fresh user-initiated challenge', async (outcome) => {
    const { stops, streams } = setupCamera();
    vi.spyOn(api, 'get').mockImplementation(async (url) => {
      if (url === '/recognition/consent') {
        return { data: { data: { studentId: 1, consented: true, faceEnrolled: true, modelVersion: 'yunet_sface_onnx_v1', automaticCheckInAllowed: true } } };
      }
      return {
        data: {
          data: [{ id: 1, subjectCode: 'TEST', subjectName: 'Test lecture', startTime: '09:00', checkInAvailable: true }],
        },
      };
    });
    let challengeCount = 0;
    const post = vi.spyOn(api, 'post').mockImplementation(async (url) => {
      if (url === '/recognition/liveness/challenge') {
        challengeCount += 1;
        return { data: { data: { nonce: `challenge-${challengeCount}`, challengeType: 'BLINK', instruction: 'Blink.' } } };
      }
      if (outcome === 'timeout') throw { isAxiosError: true, code: 'ECONNABORTED' };
      return { data: { data: { verified: false, message: 'Face did not match.' } } };
    });
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const { container, unmount } = renderCheckIn(client);

    fireEvent.click(screen.getByRole('button', { name: 'Live Face Verification' }));
    await screen.findByRole('option', { name: /Test lecture/ });
    const startBtn = await screen.findByRole('button', start);
    fireEvent.click(startBtn);
    const capture = await screen.findByRole('button', complete);
    expect(capture).toBeDisabled();
    const video = container.querySelector('video')!;
    expect(video.srcObject).toBe(streams[0]);
    expect(video.className).toContain('-scale-x-100');
    Object.defineProperty(video, 'videoWidth', { value: 480 });
    fireEvent.canPlay(video);
    expect(capture).toBeEnabled();
    fireEvent.click(capture);

    const restart = await screen.findByRole('button', start, { timeout: 3000 });
    expect(stops[0]).toHaveBeenCalled();
    expect(challengeCount).toBe(1);
    const submitted = post.mock.calls.filter(([url]) => url === '/recognition/live-verify');
    expect(submitted).toHaveLength(1);
    const formData = submitted[0][1] as FormData;
    expect(formData.get('nonce')).toBe('challenge-1');
    expect(formData.getAll('frames')).toHaveLength(6);
    if (outcome === 'timeout') {
      expect(useAppStore.getState().toasts[0].description).toMatch(/Check your attendance/);
    }

    fireEvent.click(restart);
    await screen.findByRole('button', complete);
    expect(challengeCount).toBe(2);
    expect(post.mock.calls.filter(([url]) => url === '/recognition/live-verify')).toHaveLength(1);
    unmount();
    expect(stops[1]).toHaveBeenCalledTimes(1);
  });
});
