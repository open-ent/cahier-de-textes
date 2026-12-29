import { Alert, Badge, Button, Checkbox, Loading, Pagination, Table } from '@open-ent/react';
import { IconDownload } from '@open-ent/react/icons';
import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router-dom';

import { api } from '../api';
import { Empty } from '../components/Empty';
import { ViewTabs } from '../components/NavTabs';
import { SearchBar } from '../components/SearchBar';
import { useDiaryContext } from '../hooks/useDiaryContext';
import { dateLocale } from '../locale';
import type { SearchClass, SearchTeacher } from '../searchScope';
import {
  byLowestRate, ControlFilters, ControlRow, ControlStatus, ControlView, controlUrl, defaultPeriod, exportUrl, periodError, rateLabel, rowFilters, shownCourses,
} from '../sessionControl';
import { formatDate } from '../utils';

const PAGE_SIZE = 50;

/**
 * Contrôle de la saisie : pour chaque cours passé de l'emploi du temps, une séance a-t-elle été remplie ? Taux par
 * enseignant ou par classe, cours concernés en dépliant une ligne, export pour tableur. Un enseignant n'y voit que
 * ses propres cours, sauf s'il est administrateur local de l'établissement (règle du serveur).
 */
export function SessionControl() {
  const { t } = useTranslation(['diary', 'common']);
  const ctx = useDiaryContext();
  const structureId = ctx.structure?.id ?? '';
  const ownOnly = ctx.profile === 'teacher' && !ctx.localAdmin;

  const [period, setPeriod] = useState(() => defaultPeriod(new Date()));
  const [teacher, setTeacher] = useState<SearchTeacher | null>(null);
  const [classes, setClasses] = useState<SearchClass[]>([]);
  const [view, setView] = useState<ControlView>('teachers');
  const [open, setOpen] = useState<string | null>(null);

  const filters: ControlFilters = {
    structureId,
    ...period,
    teacherIds: teacher ? [teacher.id] : [],
    audienceIds: classes.map((c) => c.id),
  };
  const invalid = periodError(period.start, period.end);
  const query = useQuery({
    queryKey: ['diary', 'session-control', controlUrl(filters)],
    queryFn: () => api.getSessionControl(controlUrl(filters)),
    enabled: !!structureId && !invalid,
    retry: false,
  });

  if (ctx.ready && !structureId) {
    return <Alert type="info">{t('diary.no.structure', { defaultValue: 'Aucun établissement associé à votre compte.' })}</Alert>;
  }
  const data = invalid ? undefined : query.data;
  const rows = byLowestRate((view === 'teachers' ? data?.teachers : data?.audiences) ?? []);
  const viewLabel = view === 'teachers' ? t('diary.search.teacher', { defaultValue: 'Enseignant' }) : t('diary.search.class', { defaultValue: 'Classe ou groupe' });
  const error = invalid ?? (query.isError ? query.error.message : null);

  return (
    <div>
      <section aria-label={t('diary.notebooks.filters', { defaultValue: 'Filtres' })}>
        <div className="d-flex gap-16 flex-wrap mb-16">
          <div>
            <label htmlFor="sc-start" className="form-label">{t('diary.control.from', { defaultValue: 'Du' })}</label>
            <input id="sc-start" type="date" className="form-control" value={period.start} onChange={(e) => setPeriod((p) => ({ ...p, start: e.target.value }))} />
          </div>
          <div>
            <label htmlFor="sc-end" className="form-label">{t('diary.control.to', { defaultValue: 'Au' })}</label>
            <input id="sc-end" type="date" className="form-control" value={period.end} onChange={(e) => setPeriod((p) => ({ ...p, end: e.target.value }))} />
          </div>
          {ctx.has('diarySearch') && (
            <SearchBar structureId={structureId} teacher={teacher} onTeacher={setTeacher} classes={classes} onClasses={setClasses} withTeacher={!ownOnly} />
          )}
        </div>
        <p className="small text-gray-700">{t('diary.control.period.hint', { defaultValue: 'Trois mois au plus (93 jours). Sans enseignant ni classe choisis, tous sont affichés.' })}</p>
      </section>

      <div className="mb-16" data-control-help>
        <Alert type="info">
          <p className="mb-8">{t('diary.control.help', { defaultValue: 'Chaque cours terminé de l’emploi du temps est comparé aux séances du cahier de textes. Une séance est « saisie » si elle contient un texte, une image ou un document ; « vide » si elle a été créée sans contenu, même avec un travail à faire. Un cours commun à deux classes compte une fois pour chacune.' })}</p>
          <p className="m-0">{t('diary.control.help.example', { defaultValue: 'Exemple : sur 20 cours terminés, 15 séances saisies, 2 vides et 3 cours sans séance donnent un taux de saisie de 15 sur 20, soit 75 %.' })}</p>
        </Alert>
      </div>

      {error && (
        <div className="mb-16" data-control-error>
          <Alert type="warning">{t(error, { defaultValue: t('diary.control.error.load', { defaultValue: 'Le contrôle n’a pas pu être chargé. Réessayez, ou choisissez une période plus courte.' }) })}</Alert>
        </div>
      )}
      {query.isFetching && !data && <Loading isLoading />}

      {data && (
        <>
          <p className="fw-bold" role="status" data-control-total>
            {t('diary.control.total', {
              defaultValue: 'Taux de saisie : [[rate]] — [[filled]] cours saisis sur [[expected]], [[empty]] séances vides, [[missing]] cours sans séance.',
              ...data.total,
              rate: rateLabel(data.total.rate, dateLocale()),
            })}
          </p>
          {data.skipped > 0 && (
            <p className="small text-gray-700">{t('diary.control.skipped', { defaultValue: 'Cours non contrôlés, car sans enseignant ou sans classe dans l’emploi du temps : [[n]].', n: data.skipped })}</p>
          )}
          <div className="d-flex align-items-center justify-content-between gap-16 flex-wrap mb-16">
            <ViewTabs
              label={t('diary.control.view', { defaultValue: 'Présentation du taux de saisie' })}
              tabs={[
                { value: 'teachers', label: t('diary.control.by.teacher', { defaultValue: 'Par enseignant' }) },
                { value: 'audiences', label: t('diary.control.by.audience', { defaultValue: 'Par classe' }) },
              ]}
              value={view}
              onChange={(v) => { setView(v); setOpen(null); }}
            />
            {data.total.expected > 0 && (
              <div className="d-flex gap-8 flex-wrap">
                <a className="btn btn-outline-primary btn-md d-inline-flex align-items-center gap-8" href={exportUrl(filters, view)} data-export="summary">
                  <IconDownload />
                  {t('diary.control.export.summary', { defaultValue: 'Exporter ce tableau' })}
                </a>
                <a className="btn btn-filled btn-primary btn-md d-inline-flex align-items-center gap-8" href={exportUrl(filters, 'courses')} data-export="courses">
                  <IconDownload />
                  {t('diary.control.export.courses', { defaultValue: 'Exporter la liste des cours' })}
                </a>
              </div>
            )}
          </div>
          {rows.length === 0 ? (
            <Empty
              illustration="search"
              title={t('diary.control.none', { defaultValue: 'Aucun cours terminé sur cette période.' })}
              text={t('diary.control.none.hint', { defaultValue: 'Changez la période ou retirez un filtre. Les cours à venir, les vacances et les jours fériés ne sont pas comptés.' })}
            />
          ) : (
            <div data-control-table={view}>
              <Table>
                <Table.Thead>
                  <Table.Tr>
                    <Table.Th>{viewLabel}</Table.Th>
                    <Table.Th>{t('diary.control.expected', { defaultValue: 'Cours terminés' })}</Table.Th>
                    <Table.Th>{t('diary.control.filled', { defaultValue: 'Séances saisies' })}</Table.Th>
                    <Table.Th>{t('diary.control.empty', { defaultValue: 'Séances vides' })}</Table.Th>
                    <Table.Th>{t('diary.control.missing', { defaultValue: 'Cours sans séance' })}</Table.Th>
                    <Table.Th>{t('diary.control.rate', { defaultValue: 'Taux de saisie (%)' })}</Table.Th>
                  </Table.Tr>
                </Table.Thead>
                {rows.map((row) => {
                  const key = row.id ?? `nom:${row.name}`;
                  return <RowBody key={key} row={row} view={view} filters={filters} opened={open === key} onToggle={() => setOpen(open === key ? null : key)} />;
                })}
              </Table>
            </div>
          )}
        </>
      )}
    </div>
  );
}

/** Une ligne de synthèse et, dépliée, ses cours. */
function RowBody({ row, view, filters, opened, onToggle }: { row: ControlRow; view: ControlView; filters: ControlFilters; opened: boolean; onToggle: () => void }) {
  const { t } = useTranslation(['diary', 'common']);
  const name = row.name || t('diary.control.unknown', { defaultValue: 'Enseignant inconnu' });
  return (
    <Table.Tbody data-control-row={row.id ?? row.name}>
      <Table.Tr>
        <Table.Td>
          {row.id ? (
            <Button type="button" color="tertiary" variant="ghost" size="sm" className="px-0 text-start" aria-expanded={opened} title={t('diary.control.show', { defaultValue: 'Afficher ou masquer les cours' })} onClick={onToggle}>
              {name}
            </Button>
          ) : name}
        </Table.Td>
        <Table.Td>{row.expected}</Table.Td>
        <Table.Td>{row.filled}</Table.Td>
        <Table.Td>{row.empty}</Table.Td>
        <Table.Td>{row.missing}</Table.Td>
        <Table.Td className="text-nowrap" data-rate>{rateLabel(row.rate, dateLocale())}</Table.Td>
      </Table.Tr>
      {opened && row.id && (
        <Table.Tr>
          {/* Cellule native : `Table.Td` du socle ne déclare pas `colSpan`. */}
          <td colSpan={6} className="p-16"><Courses filters={rowFilters(filters, view, row.id)} /></td>
        </Table.Tr>
      )}
    </Table.Tbody>
  );
}

const LEVEL = { FILLED: 'success', EMPTY: 'warning', MISSING: 'danger' } as const;

function Courses({ filters }: { filters: ControlFilters }) {
  const { t } = useTranslation(['diary', 'common']);
  const [onlyIncomplete, setOnlyIncomplete] = useState(true);
  const [page, setPage] = useState(1);
  const url = controlUrl(filters, true);
  const query = useQuery({ queryKey: ['diary', 'session-control', url], queryFn: () => api.getSessionControl(url), retry: false });
  if (query.isLoading) return <Loading isLoading />;
  if (query.isError) return <Alert type="warning">{t('diary.control.error.load', { defaultValue: 'Le contrôle n’a pas pu être chargé. Réessayez, ou choisissez une période plus courte.' })}</Alert>;

  const courses = shownCourses(query.data?.courses ?? [], onlyIncomplete);
  const label: Record<ControlStatus, string> = {
    FILLED: t('diary.control.status.FILLED', { defaultValue: 'Séance saisie' }),
    EMPTY: t('diary.control.status.EMPTY', { defaultValue: 'Séance vide' }),
    MISSING: t('diary.control.status.MISSING', { defaultValue: 'Sans séance' }),
  };
  return (
    <div data-control-courses>
      <Checkbox label={t('diary.control.incomplete', { defaultValue: 'Seulement les cours à compléter' })} checked={onlyIncomplete} onChange={(e) => { setOnlyIncomplete(e.target.checked); setPage(1); }} />
      {courses.length === 0 ? (
        <p className="mt-8 mb-0">{t('diary.control.complete', { defaultValue: 'Aucun cours à compléter.' })}</p>
      ) : (
        <Table>
          <Table.Thead>
            <Table.Tr>
              <Table.Th>{t('diary.date', { defaultValue: 'Date' })}</Table.Th>
              <Table.Th>{t('diary.control.hours', { defaultValue: 'Horaire' })}</Table.Th>
              <Table.Th>{t('diary.search.teacher', { defaultValue: 'Enseignant' })}</Table.Th>
              <Table.Th>{t('diary.search.class', { defaultValue: 'Classe ou groupe' })}</Table.Th>
              <Table.Th>{t('diary.subject', { defaultValue: 'Matière' })}</Table.Th>
              <Table.Th>{t('diary.control.status', { defaultValue: 'État de la saisie' })}</Table.Th>
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {courses.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE).map((c) => (
              <Table.Tr key={`${c.courseId}-${c.audience.id ?? c.audience.name}`} data-control-status={c.status}>
                <Table.Td className="text-nowrap">{formatDate(c.date)}</Table.Td>
                <Table.Td className="text-nowrap">{c.startTime} – {c.endTime}</Table.Td>
                <Table.Td>{c.teachers.map((x) => x.name || t('diary.control.unknown', { defaultValue: 'Enseignant inconnu' })).join(', ')}</Table.Td>
                <Table.Td>{c.audience.name}</Table.Td>
                <Table.Td>{c.subject}</Table.Td>
                <Table.Td>
                  <Badge variant={{ type: 'content', level: LEVEL[c.status], background: true }}>{label[c.status]}</Badge>
                  {c.published === false && <div className="small">{t('diary.unpublished', { defaultValue: 'Non publiée' })}</div>}
                  {c.status === 'EMPTY' && c.withHomework && <div className="small">{t('diary.control.homework.only', { defaultValue: 'Travail à faire présent' })}</div>}
                  {c.sessionId !== null && <div className="small"><Link to={`/seance/${c.sessionId}`}>{t('diary.control.open', { defaultValue: 'Ouvrir la séance' })}</Link></div>}
                </Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      )}
      {courses.length > PAGE_SIZE && (
        <nav className="d-flex justify-content-center mt-16" aria-label={t('diary.notebooks.pagination', { defaultValue: 'Pagination' })}>
          <Pagination current={page} total={courses.length} pageSize={PAGE_SIZE} onChange={setPage} />
        </nav>
      )}
    </div>
  );
}

export default SessionControl;
