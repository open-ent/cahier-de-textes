// Contrôle de la saisie du cahier de textes par cours : types de la réponse et fonctions pures, testées dans
// sessionControl.test.ts. Le rapprochement cours / séances est fait par le serveur (models/SessionControl.java).
import type { StructureRef } from './context';
import { addDays, ymd } from './utils';

export type ControlStatus = 'FILLED' | 'EMPTY' | 'MISSING';

export interface ControlCount {
  expected: number;
  filled: number;
  empty: number;
  missing: number;
  /** Pourcentage arrondi vers le bas à une décimale ; null sans aucun cours. */
  rate: number | null;
}

export interface ControlRow extends ControlCount {
  /** Absent pour une classe de l'emploi du temps inconnue de l'annuaire. */
  id: string | null;
  name: string;
}

export interface ControlCourse {
  courseId: string;
  date: string;
  startTime: string;
  endTime: string;
  subject: string;
  teachers: { id: string; name: string }[];
  audience: { id: string | null; name: string };
  status: ControlStatus;
  sessionCount: number;
  sessionId: number | null;
  published: boolean | null;
  withHomework: boolean | null;
}

export interface SessionControl {
  total: ControlCount;
  /** Cours sans enseignant ou sans classe, non contrôlés. */
  skipped: number;
  teachers: ControlRow[];
  audiences: ControlRow[];
  courses?: ControlCourse[];
}

export interface ControlFilters {
  structureId: string;
  start: string;
  end: string;
  teacherIds: string[];
  audienceIds: string[];
}

export type ControlView = 'teachers' | 'audiences';

/** Même limite que SessionControlRequest.MAX_DAYS côté serveur. */
export const MAX_DAYS = 93;

/** Période proposée : les quatre dernières semaines. Ex. ouvert le 30/11/2026 → du 03/11 au 30/11. */
export const defaultPeriod = (today: Date): { start: string; end: string } => ({ start: ymd(addDays(today, -27)), end: ymd(today) });

/** Clé du message d'erreur d'une période, comme le serveur ; null si elle est correcte. */
export function periodError(start: string, end: string): string | null {
  const from = Date.parse(`${start}T00:00:00Z`);
  const to = Date.parse(`${end}T00:00:00Z`);
  if (Number.isNaN(from) || Number.isNaN(to)) return 'diary.control.error.dates';
  if (to < from) return 'diary.control.error.order';
  return (to - from) / 86_400_000 + 1 > MAX_DAYS ? 'diary.control.error.duration' : null;
}

function params(f: ControlFilters): URLSearchParams {
  const p = new URLSearchParams({ startDate: f.start, endDate: f.end });
  f.teacherIds.forEach((id) => p.append('teacherId', id));
  f.audienceIds.forEach((id) => p.append('audienceId', id));
  return p;
}

const path = (f: ControlFilters) => `/diary/structures/${encodeURIComponent(f.structureId)}/sessions/control`;

/** Adresse de la synthèse ; `detail` ajoute la liste des cours. */
export function controlUrl(f: ControlFilters, detail = false): string {
  const p = params(f);
  if (detail) p.set('detail', 'true');
  return `${path(f)}?${p}`;
}

export function exportUrl(f: ControlFilters, content: 'courses' | ControlView): string {
  const p = params(f);
  p.set('content', content);
  return `${path(f)}/export?${p}`;
}

/** Filtres du détail d'une ligne. Ex. filtre classe 401, ligne « DUPONT » → cours de DUPONT avec la 401. */
export function rowFilters(f: ControlFilters, view: ControlView, id: string): ControlFilters {
  return view === 'teachers' ? { ...f, teacherIds: [id] } : { ...f, audienceIds: [id] };
}

/** Ex. 66.6 → « 66,6 % » ; null (aucun cours) → « – ». */
export function rateLabel(rate: number | null, locale = 'fr-FR'): string {
  return rate === null ? '–' : `${rate.toLocaleString(locale, { maximumFractionDigits: 1 })} %`;
}

/** Taux le plus bas d'abord : les cahiers à compléter en tête ; à égalité, par nom. */
export function byLowestRate(rows: ControlRow[]): ControlRow[] {
  return [...rows].sort((a, b) => (a.rate ?? 101) - (b.rate ?? 101) || a.name.localeCompare(b.name, 'fr', { numeric: true }));
}

/** Cours affichés : tous, ou seulement ceux qui n'ont pas de contenu saisi. */
export const shownCourses = (courses: ControlCourse[], onlyIncomplete: boolean): ControlCourse[] =>
  onlyIncomplete ? courses.filter((c) => c.status !== 'FILLED') : courses;

const plain = (s: string) => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();

/** Établissements dont le nom ou le code UAI contient la saisie, sans accent ni casse. Ex. « elysee » → « Lycée Élysée ». */
export function searchStructures(structures: StructureRef[], q: string): StructureRef[] {
  const wanted = plain(q.trim());
  return structures.filter((s) => plain(`${s.name} ${s.uai ?? ''}`).includes(wanted));
}
