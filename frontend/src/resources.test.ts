import { describe, expect, it } from 'vitest';

import {
  addResources,
  isOfficeFile,
  linkResource,
  mediacentreResource,
  normalizeServiceUrl,
  officeResource,
  parseMediacentreFrames,
  recentOfficeDocuments,
  serviceSuggestions,
  workspaceResource,
} from './resources';

describe('documents attachés', () => {
  it('document de l’espace documentaire', () => {
    expect(workspaceResource({ _id: 'a1', name: 'Exercices.pdf' })).toEqual({
      type: 'workspace',
      id: 'a1',
      name: 'Exercices.pdf',
      url: '/workspace/document/a1',
    });
    expect(workspaceResource({})).toBeNull();
  });

  it('ressource du médiacentre, identifiant de repli sur le lien', () => {
    expect(mediacentreResource({ id: 42, title: 'Le Robert junior', link: 'https://x', image: 'https://i' })).toEqual({
      type: 'mediacentre',
      id: '42',
      name: 'Le Robert junior',
      url: 'https://x',
      image: 'https://i',
    });
    expect(mediacentreResource({ link: 'https://y' })?.id).toBe('https://y');
    expect(mediacentreResource({})).toBeNull();
  });

  it('pas de doublon (même type et même identifiant)', () => {
    const doc = workspaceResource({ _id: 'a1', name: 'Exercices.pdf' })!;
    const res = mediacentreResource({ id: 'a1', title: 'Homonyme' })!;
    const once = addResources([], [doc]);
    const twice = addResources(once.resources, [doc, res]);
    expect(twice.resources).toHaveLength(2);
    expect(twice.duplicates).toBe(1);
  });

  it('lit les trames du médiacentre, source par source', () => {
    const frames = [{ data: { resources: [{ id: 1 }, { id: 2 }] } }, { data: {} }, null, { data: { resources: [{ id: 3 }] } }];
    expect(parseMediacentreFrames(frames).map((r) => r.id)).toEqual([1, 2, 3]);
    expect(parseMediacentreFrames('x')).toEqual([]);
  });
});

describe('productions bureautiques', () => {
  it('reconnaît les fichiers de la suite bureautique', () => {
    expect(isOfficeFile('Fiche.DOCX')).toBe(true);
    expect(isOfficeFile('budget.ods')).toBe(true);
    expect(isOfficeFile('photo.png')).toBe(false);
    expect(isOfficeFile(undefined)).toBe(false);
  });

  it('s’ouvre dans la suite bureautique', () => {
    expect(officeResource({ _id: 'b2', name: 'Fiche de lecture.docx' })).toEqual({
      type: 'office',
      id: 'b2',
      name: 'Fiche de lecture.docx',
      url: '/lool/documents/b2/open',
    });
    expect(officeResource({ _id: 'c3', name: 'image.png' })).toBeNull();
  });

  it('propose d’abord le document le plus récent', () => {
    const docs = [
      { _id: '1', name: 'Notes.txt', modified: '2027-01-12 10:00' },
      { _id: '2', name: 'A.docx', modified: '2027-01-11 10:00' },
      { _id: '3', name: 'B.pptx', modified: '2027-01-12 09:00' },
    ];
    expect(recentOfficeDocuments(docs).map((d) => d._id)).toEqual(['3', '2']);
  });
});

describe('liens vers un service connecté', () => {
  it('complète et valide l’adresse', () => {
    expect(normalizeServiceUrl('elea.ac-dijon.fr/course/12')).toBe('https://elea.ac-dijon.fr/course/12');
    expect(normalizeServiceUrl('https://visio.fr/abc')).toBe('https://visio.fr/abc');
    expect(normalizeServiceUrl('/moodle')).toBe('/moodle');
    expect(normalizeServiceUrl('pas une adresse')).toBeNull();
    expect(normalizeServiceUrl('')).toBeNull();
  });

  it('crée le lien avec son libellé, ou l’adresse à défaut', () => {
    expect(linkResource('Classe virtuelle', 'visio.fr/abc')).toEqual({
      type: 'link',
      id: 'https://visio.fr/abc',
      name: 'Classe virtuelle',
      url: 'https://visio.fr/abc',
    });
    expect(linkResource('  ', 'https://elea.fr/')?.name).toBe('https://elea.fr/');
    expect(linkResource('X', 'n importe quoi')).toBeNull();
  });

  it('propose les connecteurs de l’utilisateur, sans les applications internes', () => {
    const apps = [
      { name: 'Moodle', displayName: 'ÉLÉA', address: '/moodle' },
      { name: 'Visio', displayName: 'Classe virtuelle', address: 'https://visio.ent-scolaire.fr', isExternal: true },
      { name: 'Diary', displayName: 'Cahier de textes', address: '/diary' },
      { name: 'Doublon', displayName: 'Classe virtuelle bis', address: 'https://visio.ent-scolaire.fr', isExternal: true },
    ];
    expect(serviceSuggestions(apps)).toEqual([
      { label: 'Classe virtuelle', url: 'https://visio.ent-scolaire.fr' },
      { label: 'ÉLÉA', url: '/moodle' },
    ]);
  });
});
