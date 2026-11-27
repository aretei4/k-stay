import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

/**
 * The admin console is served from the same origin as the API by default.
 *
 * That is not an accident of convenience. The console holds the admin key,
 * which can suspend or re-enable every hotel; keeping it same-origin means the
 * key is never sent across origins, the backend needs no CORS rules, and there
 * is no preflight for an attacker to probe. In production nginx serves this
 * build under /admin/ and proxies /api/ to the service, so the browser sees one
 * origin.
 *
 * In development Vite stands in for nginx with the proxy below, and
 * VITE_DEV_PROXY says where to point it.
 */
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const proxyTarget = env.VITE_DEV_PROXY || 'http://localhost:8080'

  return {
    plugins: [react()],
    base: env.VITE_BASE_PATH || '/admin/',
    server: {
      port: 5174,
      proxy: {
        '/api': {
          target: proxyTarget,
          changeOrigin: true,
          // A remote target is almost always https with a real certificate;
          // this stays true so a broken one fails loudly rather than silently.
          secure: true,
        },
      },
    },
    build: {
      outDir: 'dist',
      sourcemap: false,
    },
  }
})
