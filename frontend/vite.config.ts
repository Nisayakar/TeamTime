/// <reference types="vitest/config" />
import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    // İsteğe bağlı: VITE_API_BASE_URL=/api verilirse API arayüzle aynı kaynaktan çağrılır.
    // changeOrigin kapalı: Host korunur, backend isteği aynı kaynaktan sayar (nginx ile aynı).
    proxy: { '/api': { target: 'http://localhost:8085', changeOrigin: false } },
  },
  test: {
    environment: 'jsdom',
    setupFiles: './src/test/setup.ts',
    clearMocks: true,
    restoreMocks: true,
    globals: false,
    // Yüklü makinede (Jenkins konteyneri, paralel e2e) jsdom ortamı yavaş ayağa kalkar;
    // varsayılan 5 sn test süresi gerçek bir hata olmadan aşılıyordu.
    testTimeout: 30_000,
    hookTimeout: 30_000,
    // Çok sayıda jsdom worker'ı CPU'yu doyurup birbirini yavaşlatıyor; sınırlı tutulur.
    maxWorkers: Number(process.env.VITEST_MAX_WORKERS) || 4,
  },
})
