import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { fileURLToPath } from 'node:url'
import { defineConfig } from 'vitest/config'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
  // Inlined fonts and images would need data: sources in the Content-Security-Policy.
  build: { assetsInlineLimit: 0 },
  server: {
    port: 5173,
    // Same origin for the browser, so cookies behave as they do behind nginx.
    proxy: { '/api': { target: process.env.API_PROXY_TARGET ?? 'http://localhost:8080', ws: true } },
  },
  test: {
    environment: 'jsdom',
    setupFiles: './src/test/setup.ts',
    restoreMocks: true,
  },
})
