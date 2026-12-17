// Documents attachés à une séance : documents de l'espace documentaire et ressources du médiacentre, au
// format que stocke le serveur (champ `resources`, cf. AngularJS manageSession.ts). Copie de
// modules/edt/frontend/src/resources.ts (même format). Fonctions pures, testées dans resources.test.ts.

/**
 * Ressource d'une séance. Ex. document : { type: "workspace", id: "a1…", name: "Exercices.pdf",
 * url: "/workspace/document/a1…" } ; médiacentre : { type: "mediacentre", id: "…",
 * name: "Le Robert junior", url: "https://…", image: "https://…" } ; production bureautique :
 * { type: "office", id: "b2…", name: "Fiche de lecture.docx", url: "/lool/documents/b2…/open" } ;
 * service connecté : { type: "link", id: "https://elea…", name: "Classe virtuelle du 12/01",
 * url: "https://elea…" }.
 */
export interface SessionResource {
  type: 'workspace' | 'mediacentre' | 'office' | 'link';
  id: string;
  name: string;
  url: string;
  image?: string;
}

/** Élément choisi dans la médiathèque du socle. */
export interface PickedFile {
  _id?: string;
  id?: string;
  name?: string;
  title?: string;
}

/** Ressource renvoyée par la recherche du médiacentre. */
export interface MediacentreItem {
  id?: string | number;
  title?: string;
  link?: string;
  url?: string;
  image?: string;
}

export function workspaceResource(file: PickedFile): SessionResource | null {
  const id = file?._id ?? file?.id;
  if (!id) return null;
  return { type: 'workspace', id, name: file.name || file.title || id, url: `/workspace/document/${id}` };
}

export function mediacentreResource(item: MediacentreItem): SessionResource | null {
  const id = item.id != null ? String(item.id) : item.link || item.title;
  if (!id) return null;
  return { type: 'mediacentre', id, name: item.title || item.link || id, url: item.link || item.url || '', image: item.image || '' };
}

/**
 * Ajoute des ressources sans doublon (même type et même identifiant).
 * Ex. ajouter deux fois « Exercices.pdf » → une seule ligne, duplicates = 1.
 */
export function addResources(current: SessionResource[], incoming: SessionResource[]): { resources: SessionResource[]; duplicates: number } {
  const key = (r: SessionResource) => `${r.type}|${r.id}`;
  const seen = new Set(current.map(key));
  const added: SessionResource[] = [];
  let duplicates = 0;
  for (const r of incoming) {
    if (seen.has(key(r))) {
      duplicates += 1;
      continue;
    }
    seen.add(key(r));
    added.push(r);
  }
  return { resources: [...current, ...added], duplicates };
}

/** Réponse du médiacentre : une trame par source (GAR, Signet, Moodle, PMB), chacune avec ses ressources. */
export function parseMediacentreFrames(frames: unknown): MediacentreItem[] {
  if (!Array.isArray(frames)) return [];
  return frames.flatMap((f) => {
    const list = (f as { data?: { resources?: unknown } })?.data?.resources;
    return Array.isArray(list) ? (list as MediacentreItem[]) : [];
  });
}

/** Extensions que la suite bureautique intégrée sait créer et ouvrir (ex. « Fiche.docx »). */
export const OFFICE_EXTENSIONS = ['docx', 'xlsx', 'pptx', 'odt', 'ods', 'odp', 'doc', 'xls', 'ppt'];

export const isOfficeFile = (name: string | undefined): boolean =>
  OFFICE_EXTENSIONS.includes((/\.([A-Za-z0-9]{1,5})$/.exec(name ?? '')?.[1] ?? '').toLowerCase());

/** Document de l'espace documentaire (copie protégée, lisible par les élèves de la séance). */
export interface OfficeDocument {
  _id: string;
  name: string;
  modified?: string;
  created?: string;
}

/**
 * Production bureautique jointe à la séance : elle s'ouvre dans la suite bureautique de l'ENT, sans
 * nouvelle authentification. Ex. { _id: "b2", name: "Fiche.docx" } → url /lool/documents/b2/open.
 */
export function officeResource(doc: OfficeDocument): SessionResource | null {
  if (!doc?._id || !isOfficeFile(doc.name)) return null;
  return { type: 'office', id: doc._id, name: doc.name, url: `/lool/documents/${doc._id}/open` };
}

/**
 * Documents bureautiques de l'utilisateur, du plus récent au plus ancien, pour joindre celui qu'il
 * vient de rédiger. Ex. [Notes.txt, A.docx (lundi), B.pptx (mardi)] → [B.pptx, A.docx].
 */
export function recentOfficeDocuments<T extends OfficeDocument>(docs: T[], limit = 10): T[] {
  const date = (d: OfficeDocument) => Date.parse(d.modified ?? d.created ?? '') || 0;
  return (docs ?? []).filter((d) => isOfficeFile(d.name)).sort((a, b) => date(b) - date(a)).slice(0, limit);
}

/** Adresse http(s) valide, sinon null. Ex. « elea.ac-dijon.fr/course/12 » → « https://elea.ac-dijon.fr/course/12 ». */
export function normalizeServiceUrl(raw: string): string | null {
  const v = (raw ?? '').trim();
  if (!v) return null;
  if (v.startsWith('/')) return v;
  const withScheme = /^https?:\/\//i.test(v) ? v : `https://${v}`;
  try {
    const u = new URL(withScheme);
    return u.hostname.includes('.') ? u.toString() : null;
  } catch {
    return null;
  }
}

/** Lien vers un service connecté (ÉLÉA, classe virtuelle…). Ex. (« Classe virtuelle », « visio.fr/abc »). */
export function linkResource(label: string, rawUrl: string): SessionResource | null {
  const url = normalizeServiceUrl(rawUrl);
  if (!url) return null;
  return { type: 'link', id: url, name: label.trim() || url, url };
}

/** Application de l'ENT, telle que /applications-list la renvoie. */
export interface EntApplication {
  name?: string;
  displayName?: string;
  address?: string;
  isExternal?: boolean;
}

/** Services connectés proposés dans « Lien vers un service » : les connecteurs (ÉLÉA, Moodle, visio…). */
const SERVICE_HINTS = /moodle|elea|éléa|visio|classe[- ]virtuelle|bbb|lti|eliot|pix|nextcloud|peertube|video/i;

export function serviceSuggestions(apps: EntApplication[]): Array<{ label: string; url: string }> {
  const seen = new Set<string>();
  const out: Array<{ label: string; url: string }> = [];
  for (const a of apps ?? []) {
    const url = (a.address ?? '').trim();
    if (!url) continue;
    const label = (a.displayName || a.name || url).trim();
    if (!a.isExternal && !/^https?:\/\//i.test(url) && !SERVICE_HINTS.test(`${a.name} ${a.displayName}`)) continue;
    if (seen.has(url)) continue;
    seen.add(url);
    out.push({ label, url });
  }
  return out.sort((x, y) => x.label.localeCompare(y.label, 'fr'));
}
