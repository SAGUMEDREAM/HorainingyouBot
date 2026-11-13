import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  base: '/dashboard/',
  plugins: [vue()],
  server: {
    port: 5173,
    proxy: {
      '/api/dashboard': {
        target: 'http://127.0.0.1:9921',
        changeOrigin: true
      }
    }
  },
  build: {
    outDir: '../src/main/resources/static/dashboard',
    emptyOutDir: true,
    chunkSizeWarningLimit: 2000
  }
})
