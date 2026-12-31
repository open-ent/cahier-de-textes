import { createElement, type ReactNode } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
import { describe, expect, it, vi } from 'vitest';
import { LoadError } from './LoadError';

// Le composant Alert du socle charge des images que Vitest ne sait pas lire : remplacé par une alerte simple.
vi.mock('@open-ent/react', () => ({
  Alert: ({ children }: { children?: ReactNode }) => createElement('div', { role: 'alert' }, children),
}));
vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (_cle: string, options: { defaultValue: string }) => options.defaultValue }),
}));

describe('LoadError', () => {
  it("n'affiche rien quand le chargement a réussi", () => {
    expect(renderToStaticMarkup(createElement(LoadError, { failed: false }))).toBe('');
  });

  it("affiche une alerte quand le chargement échoue (au lieu d'un faux « aucune séance »)", () => {
    const html = renderToStaticMarkup(createElement(LoadError, { failed: true }));
    expect(html).toContain('role="alert"');
    expect(html).toContain('Le chargement a échoué');
  });
});
