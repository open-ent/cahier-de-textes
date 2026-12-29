import { describe, expect, it } from 'vitest';

import { byLowestRate, ControlCourse, ControlRow, controlUrl, defaultPeriod, exportUrl, periodError, rateLabel, rowFilters, searchStructures, shownCourses } from './sessionControl';

const filters = { structureId: 's1', start: '2026-11-02', end: '2026-11-30', teacherIds: ['t1', 't2'], audienceIds: ['a1'] };
const row = (name: string, rate: number | null): ControlRow => ({ id: name, name, rate, expected: 0, filled: 0, empty: 0, missing: 0 });

describe('contrôle de la saisie', () => {
  it('période proposée : quatre semaines, jour courant compris', () => {
    expect(defaultPeriod(new Date(2026, 10, 30))).toEqual({ start: '2026-11-03', end: '2026-11-30' });
  });
  it('période refusée : dates, ordre, durée', () => {
    expect(periodError('2026-11-02', '2026-11-02')).toBeNull();
    expect(periodError('', '2026-11-02')).toBe('diary.control.error.dates');
    expect(periodError('2026-11-03', '2026-11-02')).toBe('diary.control.error.order');
    // 93 jours acceptés malgré le changement d'heure d'octobre, 94 refusés.
    expect(periodError('2026-09-01', '2026-12-02')).toBeNull();
    expect(periodError('2026-09-01', '2026-12-03')).toBe('diary.control.error.duration');
  });
  it('adresses de la synthèse, du détail et de l’export', () => {
    expect(controlUrl(filters)).toBe('/diary/structures/s1/sessions/control?startDate=2026-11-02&endDate=2026-11-30&teacherId=t1&teacherId=t2&audienceId=a1');
    expect(controlUrl(filters, true)).toContain('&detail=true');
    expect(exportUrl({ ...filters, teacherIds: [], audienceIds: [] }, 'teachers')).toBe('/diary/structures/s1/sessions/control/export?startDate=2026-11-02&endDate=2026-11-30&content=teachers');
  });
  it('détail d’une ligne : garde l’autre filtre', () => {
    expect(rowFilters(filters, 'teachers', 't2')).toEqual({ ...filters, teacherIds: ['t2'] });
    expect(rowFilters(filters, 'audiences', 'a9')).toEqual({ ...filters, audienceIds: ['a9'] });
  });
  it('taux', () => {
    expect(rateLabel(66.6)).toBe('66,6 %');
    expect(rateLabel(0)).toBe('0 %');
    expect(rateLabel(null)).toBe('–');
  });
  it('taux le plus bas d’abord, sans cours à la fin, sans modifier la liste reçue', () => {
    const rows = [row('B', 100), row('C', null), row('402', 50), row('401', 50)];
    expect(byLowestRate(rows).map((r) => r.name)).toEqual(['401', '402', 'B', 'C']);
    expect(rows[0].name).toBe('B');
  });
  it('cours à compléter : séance vide ou absente', () => {
    const courses = (['FILLED', 'EMPTY', 'MISSING'] as const).map((status) => ({ status }) as ControlCourse);
    expect(shownCourses(courses, true).map((c) => c.status)).toEqual(['EMPTY', 'MISSING']);
    expect(shownCourses(courses, false)).toHaveLength(3);
  });
  it('recherche d’établissement par nom ou code UAI', () => {
    const list = [{ id: '1', name: 'Lycée Élysée', uai: '0290642R' }, { id: '2', name: 'Collège A' }];
    expect(searchStructures(list, 'elysee').map((s) => s.id)).toEqual(['1']);
    expect(searchStructures(list, '0290').map((s) => s.id)).toEqual(['1']);
    expect(searchStructures(list, ' ')).toHaveLength(2);
    expect(searchStructures(list, 'zzz')).toEqual([]);
  });
});
