import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  css: {
    // 개발 중 DevTools에서 스타일이 .scss 파일의 몇 번째 줄인지 보이게 한다 (배포 빌드에는 영향 없음)
    devSourcemap: true,
  },
  server: {
    proxy: {
      '/api': 'http://127.0.0.1:8080',
    },
  },
})
