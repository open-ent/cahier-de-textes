import react from '@vitejs/plugin-react';
import { resolve } from 'node:path';
import { defineConfig, type Plugin } from 'vite';

// Proxy de dev vers l'ENT local (traefik :8090)
const proxyTarget = { target: 'http://localhost:8090', changeOrigin: false };

/**
 * Le socle pose un bouton « Version de l'interface » sur les modules de sa liste DUAL_APPS. Le cahier de textes
 * n'a plus qu'une interface : il en est retiré à la construction, le bouton n'est alors pas rendu. Sans effet
 * le jour où le socle l'aura retiré lui-même ; une reconstruction qui le laisserait passer échoue.
 */
const sansBascule = (): Plugin => ({
  name: 'diary-sans-bascule',
  enforce: 'pre',
  transform(code, id) {
    if (!/UiSwitchFab\.js/.test(id)) return null;
    const out = code.replace(/(DUAL_APPS\s*=\s*\[)([^\]]*)\]/, (_m, head: string, list: string) =>
      `${head}${list.replace(/\s*["']diary["'],?/, '')}]`);
    if (/["']diary["']/.test(out)) this.error("UiSwitchFab : « diary » n'a pas pu être retiré de DUAL_APPS");
    return { code: out, map: null };
  },
});

export default defineConfig(({ mode }) => ({
  // Servi sous /diary par entcore (cf. view/diary-react.html -> /diary/public/index.js)
  base: mode === 'production' ? '/diary' : '',
  resolve: {
    alias: {
      // Illustrations du socle (écrans vides), comme blog, wiki et l'agenda.
      '@images': resolve(__dirname, 'node_modules/@open-ent/bootstrap/dist/images'),
    },
    dedupe: [
      'react',
      'react-dom',
      '@tanstack/react-query',
      'react-i18next',
      'i18next',
      'react-router-dom',
      '@open-ent/client',
      '@open-ent/react',
      '@open-ent/bootstrap',
    ],
  },
  build: {
    assetsDir: 'public',
    rollupOptions: {
      output: {
        // Noms stables → la vue backend référence des chemins fixes.
        entryFileNames: 'public/index.js',
        chunkFileNames: 'public/[name].js',
        assetFileNames: (info) =>
          info.name && info.name.endsWith('.css')
            ? 'public/index.css'
            : 'public/[name]-[hash][extname]',
      },
    },
  },
  server: {
    port: 4200,
    proxy: {
      '/diary': proxyTarget,
      '^/(?=assets|theme|locale|i18n|skin)': proxyTarget,
      // `viescolaire` et `mediacentre` manquaient : en développement, les cours de l'emploi du
      // temps et les ressources du médiacentre recevaient la page du serveur Vite au lieu du
      // JSON, et le calendrier affichait « le chargement a échoué » sans que rien ne soit cassé.
      '^/(?=auth|userbook|directory|portal|session|timeline|workspace|infra|conf|applications-list|viescolaire|mediacentre)':
        proxyTarget,
    },
  },
  plugins: [sansBascule(), react()],
}));
