import { defineConfig, type Plugin } from 'vite';
import react from '@vitejs/plugin-react';
import { VitePWA } from 'vite-plugin-pwa';

function publicMetadata(): Plugin {
  let demo = false;
  return {
    name: 'attendiq-public-metadata',
    configResolved(config) {
      demo = config.env.VITE_DEMO_MODE === 'true';
    },
    transformIndexHtml(html) {
      const origin = demo ? 'https://attendiq-demo-six.vercel.app' : 'https://attendiq-eight.vercel.app';
      const site = demo ? 'AttendIQ Demo' : 'AttendIQ';
      const title = `${site} — Smart Campus and Attendance`;
      return html.replaceAll('__ATTENDIQ_ORIGIN__', origin).replaceAll('__ATTENDIQ_TITLE__', title);
    },
  };
}

export default defineConfig({
  plugins: [
    react(),
    publicMetadata(),
    VitePWA({
      registerType: 'autoUpdate',
      includeAssets: ['icon.svg', 'icons/icon-32.png', 'icons/apple-touch-icon.png', 'offline.html'],
      manifest: {
        name: 'AttendIQ — Smart Campus & Attendance Intelligence',
        short_name: 'AttendIQ',
        description: 'Intelligent Attendance. Smarter Education.',
        theme_color: '#4F46E5',
        background_color: '#F8FAFC',
        display: 'standalone',
        start_url: '/',
        icons: [
          { src: '/icons/icon-192.png', sizes: '192x192', type: 'image/png', purpose: 'any' },
          { src: '/icons/icon-512.png', sizes: '512x512', type: 'image/png', purpose: 'any' },
        ],
      },
      workbox: {
        navigateFallback: '/index.html',
        navigateFallbackDenylist: [/^\/api\//, /^\/ws/],
        runtimeCaching: [
          {
            // Never cache API, auth, medical attachments, or biometric endpoints
            urlPattern: ({ url }) => url.pathname.startsWith('/api/'),
            handler: 'NetworkOnly',
          },
        ],
      },
    }),
  ],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
      '/ws': {
        target: 'http://localhost:8080',
        ws: true,
      },
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./tests/setup.ts'],
    include: ['tests/**/*.test.{ts,tsx}'],
    globals: true,
  },
});
