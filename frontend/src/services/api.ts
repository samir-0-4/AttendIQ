import axios from 'axios';
import type { ApiResponse } from '../types/api';
import { useAppStore } from '../store/useAppStore';

function getCookie(name: string): string | null {
  const match = document.cookie.match(new RegExp('(^| )' + name + '=([^;]+)'));
  return match ? decodeURIComponent(match[2]) : null;
}

const API_ROOT = (import.meta.env?.VITE_API_BASE_URL || '').replace(/\/+$/, '');

export function apiUrl(path: string): string {
  const normalized = path.startsWith('/') ? path : `/${path}`;
  return `${API_ROOT}/api/v1${normalized}`;
}

export const api = axios.create({
  baseURL: `${API_ROOT}/api/v1`,
  withCredentials: true,
  timeout: 65_000,
});

let slowRequests = 0;
let slowTimer: ReturnType<typeof setTimeout> | null = null;

function trackRequestStart() {
  slowRequests += 1;
  if (slowTimer === null && typeof window !== 'undefined') {
    slowTimer = window.setTimeout(() => {
      if (slowRequests > 0) {
        useAppStore.getState().setWakingBackend(true);
      }
    }, 3_500);
  }
}

function trackRequestEnd() {
  slowRequests = Math.max(0, slowRequests - 1);
  if (slowRequests === 0) {
    if (slowTimer !== null) {
      clearTimeout(slowTimer);
      slowTimer = null;
    }
    useAppStore.getState().setWakingBackend(false);
  }
}

api.interceptors.request.use((config) => {
  trackRequestStart();
  const xsrf = getCookie('XSRF-TOKEN');
  if (xsrf && config.method && !['get', 'head', 'options'].includes(config.method.toLowerCase())) {
    config.headers['X-XSRF-TOKEN'] = xsrf;
  }
  return config;
});

let refreshingPromise: Promise<void> | null = null;

api.interceptors.response.use(
  (response) => {
    trackRequestEnd();
    return response;
  },
  async (error) => {
    trackRequestEnd();
    const original = error.config as (typeof error.config & { _retry?: boolean; _netRetry?: boolean }) | undefined;
    const status = error.response?.status;
    const method = original?.method?.toLowerCase();
    const isIdempotent = method === 'get' || method === 'head';

    if (
      original &&
      isIdempotent &&
      !original._netRetry &&
      (!error.response || status === 502 || status === 503 || status === 504)
    ) {
      original._netRetry = true;
      await new Promise((resolve) => setTimeout(resolve, 2_000));
      return api(original);
    }

    if (
      status === 401 &&
      original &&
      !original._retry &&
      !original.url?.includes('/auth/login') &&
      !original.url?.includes('/auth/refresh') &&
      !original.url?.includes('/auth/me')
    ) {
      original._retry = true;
      try {
        if (!refreshingPromise) {
          refreshingPromise = api.post('/auth/refresh').then(() => undefined);
        }
        await refreshingPromise;
        refreshingPromise = null;
        return api(original);
      } catch {
        refreshingPromise = null;
      }
    }
    return Promise.reject(error);
  },
);

export function unwrap<T>(res: { data: ApiResponse<T> }): T {
  return res.data.data;
}

export function extractErrorMessage(err: unknown, fallback = 'Request failed.'): string {
  if (axios.isAxiosError(err)) {
    return (err.response?.data as { message?: string } | undefined)?.message || err.message || fallback;
  }
  if (err instanceof Error) return err.message;
  return fallback;
}
