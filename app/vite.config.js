import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// Relative base so the built /dist folder can be served from any path
// (nginx root, GitHub Pages sub-path, S3 bucket, `npx serve dist`, ...).
export default defineConfig({
  base: './',
  plugins: [react()],
  server: { host: true, port: 5173 },
  preview: { host: true, port: 4173 },
})
