import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
// In development the dashboard calls /api on its own origin and Vite proxies it to the backend.
// In Docker, nginx does the same proxy (see nginx.conf).
// Extra host names (for example a tunnel or preview host) can be allowed with VITE_ALLOWED_HOSTS=a.example.com,b.example.com.
var extraAllowedHosts = (process.env.VITE_ALLOWED_HOSTS || '')
    .split(',')
    .map(function (host) { return host.trim(); })
    .filter(Boolean);
export default defineConfig({
    plugins: [react()],
    server: {
        host: '0.0.0.0',
        port: 5173,
        allowedHosts: extraAllowedHosts,
        proxy: {
            '/api': {
                target: process.env.VITE_PROXY_TARGET || 'http://localhost:8080',
                changeOrigin: true,
            },
        },
    },
    preview: {
        host: '0.0.0.0',
        port: 4173,
        allowedHosts: extraAllowedHosts,
        proxy: {
            '/api': {
                target: process.env.VITE_PROXY_TARGET || 'http://localhost:8080',
                changeOrigin: true,
            },
        },
    },
});
