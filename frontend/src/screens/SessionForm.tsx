import { Alert, Badge, Button, Checkbox, MediaLibrary, Modal, useEdificeClient, useMediaLibrary } from '@open-ent/react';
import { Editor, type EditorInstance } from '@open-ent/react/editor';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useId, useMemo, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { IconRafterLeft } from '@open-ent/react/icons';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';

import { Chips } from '../components/Chips';
import { ScreenTitle } from '../components/ScreenTitle';
import { api, defaultSessionType } from '../api';
import { canWrite, isStudentOrRelative } from '../context';
import { useDiaryContext } from '../hooks/useDiaryContext';
import { addResources, PickedFile, SessionResource, workspaceResource } from '../resources';
import {
  canDeleteSession,
  canEditSession,
  canProposeSession,
  draftFromCourse,
  draftFromSession,
  emptyDraft,
  exceptionalLabelOf,
  isExceptional,
  SessionDraft,
  SessionError,
  sessionPayload,
  TITLE_MAX,
  validateSession,
} from '../sessionForm';
import { draftFromHomework, futureSessions as pickFutureSessions, HomeworkDraft, homeworkPayload } from '../homeworkForm';
import { MediacentrePicker } from './MediacentrePicker';
import { OfficeDocumentPicker } from './OfficeDocumentPicker';
import { ServiceLinkPicker } from './ServiceLinkPicker';
import { homeworksFrom, sessionFieldsFrom } from '../progressionApply';
import { buildTree, flatten } from '../progressions';
import { PendingModifications } from './PendingModifications';
import { SaveAsProgression } from './SaveAsProgression';
import { SessionHomeworks } from './SessionHomeworks';

/** Une chaîne VIDE fait planter l'éditeur du socle (erreur React #321) : paragraphe vide à la place. */
/** Libellé de la matière choisie : intitulé libre, ou nom de la matière de l'établissement. */
const subjectLabelOf = (key: string, subjects: Array<{ id: string; name: string }>): string =>
  exceptionalLabelOf(key) ?? subjects.find((s) => s.id === key)?.name ?? '';

const editorContent = (html: string) => (html && html.trim() ? html : '<p></p>');

/**
 * Séance du cahier de textes, comme l'AngularJS (session/session-page.html, session-form.html) :
 * création (`#/seance/nouvelle`), depuis un cours de l'emploi du temps (`?course=…`), modification
 * ou consultation (`#/seance/:id`). Matière, classe, type, titre, date et horaires, salle et
 * réservations, publication, description riche, documents (espace documentaire, médiacentre,
 * production bureautique, lien vers un service connecté) et
 * suppression (bloquée par un visa). Ex. cours de maths du lundi 8 h → séance pré-remplie.
 */
export function SessionForm() {
  const { id } = useParams();
  const sessionId = id && id !== 'nouvelle' ? Number(id) : undefined;
  const [params] = useSearchParams();
  const courseParam = params.get('course');
  const dateParam = params.get('date');
  const progressionParam = params.get('progression');
  const { t } = useTranslation(['diary', 'common']);
  const ctx = useDiaryContext();
  const { appCode } = useEdificeClient();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const { ref: mediaLibraryRef, ...mediaLibraryHandlers } = useMediaLibrary();
  const dialogId = useId();
  const structureId = ctx.structure?.id ?? '';
  const pupil = isStudentOrRelative(ctx.profile);
  const canManage = canWrite(ctx.has, ctx.profile, 'manageSession');
  const canPublish = canWrite(ctx.has, ctx.profile, 'publishSession');

  const [draft, setDraft] = useState<SessionDraft>(emptyDraft());
  const [loaded, setLoaded] = useState(false);
  const [submitted, setSubmitted] = useState(false);
  const [notice, setNotice] = useState<{ ok: boolean; text: string } | null>(null);
  const [mediacentre, setMediacentre] = useState(false);
  const [office, setOffice] = useState(false);
  const [serviceLink, setServiceLink] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [rbsPick, setRbsPick] = useState('');
  const [homeworks, setHomeworks] = useState<HomeworkDraft[]>([]);

  const sessionQuery = useQuery({ queryKey: ['diary', 'session', sessionId], queryFn: () => api.getSession(sessionId!), enabled: !!sessionId });
  const subjectsQuery = useQuery({ queryKey: ['diary', 'subjects', structureId], queryFn: () => api.getSubjects(structureId), enabled: !!structureId });
  const classesQuery = useQuery({ queryKey: ['diary', 'classes', structureId], queryFn: () => api.getClasses(structureId, pupil), enabled: !!structureId });
  const typesQuery = useQuery({ queryKey: ['diary', 'session-types', structureId], queryFn: () => api.getSessionTypes(structureId), enabled: !!structureId });
  const rbsQuery = useQuery({ queryKey: ['diary', 'rbs', structureId], queryFn: () => api.getRbsResources(structureId), enabled: !!structureId });
  const courseQuery = useQuery({
    queryKey: ['diary', 'course', structureId, courseParam, dateParam, ctx.userId],
    queryFn: async () => (await api.getCourses(structureId, dateParam!, dateParam!, { teacherIds: [ctx.userId] })).find((c) => c._id === courseParam) ?? null,
    enabled: !!structureId && !!courseParam && !!dateParam && !!ctx.userId,
  });
  const homeworkTypesQuery = useQuery({ queryKey: ['diary', 'types', structureId], queryFn: () => api.getHomeworkTypes(structureId), enabled: !!structureId });
  // Séances de la classe dans les 28 jours suivants : échéances possibles d'un devoir.
  const horizon = draft.date ? new Date(`${draft.date}T12:00:00`) : null;
  const horizonEnd = horizon ? new Date(horizon.getTime() + 28 * 86_400_000) : null;
  const futureQuery = useQuery({
    queryKey: ['diary', 'future-sessions', structureId, draft.audienceId, draft.date],
    queryFn: () => {
      const end = `${horizonEnd!.getFullYear()}-${String(horizonEnd!.getMonth() + 1).padStart(2, '0')}-${String(horizonEnd!.getDate()).padStart(2, '0')}`;
      // Un personnel lit par la route « external » (la route « own » ne lui renvoie rien), comme l'AngularJS.
      return ctx.profile === 'personnel' ? api.getExternalSessions(draft.date, end, ctx.userId) : api.getOwnSessions(draft.date, end, structureId);
    },
    enabled: !!structureId && !!draft.date && !!draft.audienceId,
  });
  const futureSessions = pickFutureSessions(futureQuery.data ?? [], { id: sessionId, date: draft.date, audienceId: draft.audienceId });
  const subjects = subjectsQuery.data ?? [];
  const classes = classesQuery.data ?? [];
  const types = typesQuery.data ?? [];
  const rbs = rbsQuery.data ?? [];

  // Contenu initial de l'éditeur, figé à chaque chargement (séance, cours, progression). Le repasser à
  // chaque frappe ferait refaire setContent à l'éditeur du socle : l'espace final et le curseur se perdaient.
  const [editorSeed, setEditorSeed] = useState({ v: 0, html: '' });
  const seedEditor = (html: string) => setEditorSeed((s) => ({ v: s.v + 1, html }));

  // Chargement du brouillon : séance existante, cours de l'emploi du temps, ou formulaire vide.
  useEffect(() => {
    if (loaded) return;
    if (sessionId) {
      if (sessionQuery.data) {
        const loadedDraft = draftFromSession(sessionQuery.data);
        setDraft(loadedDraft);
        seedEditor(loadedDraft.description);
        setHomeworks((sessionQuery.data.from_homeworks ?? []).map((h) => draftFromHomework(h as never)));
        setLoaded(true);
      }
    } else if (courseParam) {
      if (courseQuery.data && classes.length) {
        const c = courseQuery.data;
        const audience = classes.find((k) => k.name === [...(c.classes ?? []), ...(c.groups ?? [])][0]);
        const courseDraft = draftFromCourse({ ...c, rbsResourceIds: (c as { rbsResourceIds?: number[] }).rbsResourceIds }, audience?.id ?? '');
        setDraft(courseDraft);
        seedEditor(courseDraft.description);
        setLoaded(true);
      }
    } else if (!courseParam) {
      setDraft((d) => ({ ...d, date: dateParam ?? d.date }));
      setLoaded(true);
    }
  }, [loaded, sessionId, sessionQuery.data, courseParam, courseQuery.data, classes, dateParam]);

  // Progression glissée sur le cours ou la séance (`?progression=12`) : son titre et son contenu
  // remplacent ceux du formulaire, ses devoirs s'ajoutent aux devoirs de la séance. Rien n'est
  // enregistré avant « Enregistrer », comme l'AngularJS. Appliquée une seule fois.
  const progressionApplied = useRef(false);
  const [progressionDone, setProgressionDone] = useState(false);
  const progressionFolders = useQuery({ queryKey: ['diary', 'progression-folders', ctx.userId], queryFn: () => api.getProgressionFolders(ctx.userId), enabled: !!progressionParam && !!ctx.userId });
  useEffect(() => {
    if (!progressionParam || progressionApplied.current || !loaded || !progressionFolders.data || !homeworkTypesQuery.data) return;
    progressionApplied.current = true;
    setProgressionDone(true);
    const p = flatten(buildTree(progressionFolders.data, '')).flatMap((f) => f.sessions).find((x) => x.id === Number(progressionParam));
    if (!p) {
      setNotice({ ok: false, text: t('diary.progression.apply.missing', { defaultValue: "Cette progression n'existe plus." }) });
      return;
    }
    const fields = sessionFieldsFrom(p);
    setDraft((d) => ({ ...d, ...fields }));
    if (typeof fields.description === 'string') seedEditor(fields.description);
    setHomeworks((h) => [...h, ...homeworksFrom(p, { typeId: String(homeworkTypesQuery.data?.[0]?.id ?? ''), sessionDate: draft.date, existing: h })]);
    setNotice({ ok: true, text: t('diary.progression.applied', { defaultValue: 'Progression « [[title]] » appliquée : vérifiez le contenu puis enregistrez.', title: p.title }) });
  }, [progressionParam, loaded, progressionFolders.data, homeworkTypesQuery.data, draft.date, t]);

  // L'éditeur n'est monté qu'avec son contenu définitif : le recréer pendant qu'il est affiché fait
  // planter la page (« Failed to execute 'removeChild' »), par exemple en glissant une progression sur une
  // séance, où la progression remplaçait le contenu juste après le chargement de la séance.
  const progressionPending = !!progressionParam && !progressionDone && !progressionFolders.isError && !homeworkTypesQuery.isError;
  const editorReady = loaded && !progressionPending;

  // Type par défaut : le premier de rang > 0.
  useEffect(() => {
    if (loaded && !draft.typeId && types.length) setDraft((d) => ({ ...d, typeId: String(defaultSessionType(types)?.id ?? '') }));
  }, [loaded, draft.typeId, types]);

  const fromCourse = !!draft.courseId;
  // Propriétaire : il enregistre directement. Collègue avec droit de gestion : il propose, le
  // propriétaire accepte ou refuse (les devoirs et la suppression restent au propriétaire).
  const owner = loaded && canEditSession(draft, ctx.userId, canManage);
  const propose = loaded && canProposeSession(draft, ctx.userId, canManage);
  const editable = owner || propose;
  const errors = useMemo(() => validateSession(draft), [draft]);
  const errorText: Record<SessionError, string> = {
    subject: t('diary.session.error.subject', { defaultValue: 'Choisissez une matière.' }),
    audience: t('diary.session.error.audience', { defaultValue: 'Choisissez une classe ou un groupe.' }),
    type: t('diary.session.error.type', { defaultValue: 'Choisissez un type de séance.' }),
    date: t('diary.session.error.date', { defaultValue: 'Renseignez la date.' }),
    start: t('diary.session.error.start', { defaultValue: "Renseignez l'heure de début." }),
    end: t('diary.session.error.end', { defaultValue: "Renseignez l'heure de fin." }),
    duration: t('diary.session.duration', { defaultValue: 'La séance doit durer au moins 15 minutes.' }),
    title: t('diary.session.error.title', { defaultValue: 'Le titre est limité à 50 caractères.' }),
  };

  const save = useMutation({
    mutationFn: async () => {
      const body = sessionPayload(draft, structureId);
      if (propose) {
        await api.proposeSessionModification({ sessionId: sessionId!, date: draft.date, structureId, teacherId: draft.teacherId!, payload: body });
        return { conflicts: [], proposed: true };
      }
      let savedId = sessionId;
      let conflicts: number[] = [];
      if (sessionId) conflicts = (await api.updateSession(sessionId, body)).rbsConflictResourceIds ?? [];
      else {
        const created = (await api.createSession(body as never)) as { id: number; rbsConflictResourceIds?: number[] };
        savedId = created.id;
        conflicts = created.rbsConflictResourceIds ?? [];
      }
      // Devoirs donnés pendant la séance : suppression, modification (objet complet), création.
      const label = exceptionalLabelOf(draft.subjectKey);
      const original = new Map((sessionQuery.data?.from_homeworks ?? []).map((h) => [h.id, !!h.is_published]));
      for (const h of homeworks) {
        if (h.deleted && h.id) {
          await api.deleteHomework(h.id);
          continue;
        }
        if (h.deleted) continue;
        const dueSession = futureSessions.find((x) => String(x.id) === h.dueSessionId);
        const hw = homeworkPayload(h, {
          sessionId: savedId!,
          subjectId: label !== undefined ? 'exceptional' : draft.subjectKey,
          exceptionalLabel: label,
          structureId,
          audienceId: draft.audienceId,
          teacherId: ctx.userId,
          dueSessionDate: dueSession?.date.slice(0, 10),
        });
        if (h.id) await api.updateHomework(h.id, original.get(h.id) !== h.published, hw);
        else await api.saveHomework(hw);
      }
      return { conflicts, proposed: false };
    },
    onSuccess: ({ conflicts, proposed }) => {
      qc.invalidateQueries({ queryKey: ['diary'] });
      if (proposed) {
        setNotice({ ok: true, text: t('diary.session.modification.propose.success', { defaultValue: 'Votre proposition a été envoyée.' }) });
        return;
      }
      if (conflicts.length) {
        const names = conflicts.map((rid) => rbs.find((r) => r.id === rid)?.name ?? String(rid)).join(', ');
        setNotice({ ok: false, text: `${t('diary.notify.rbs.conflict', { defaultValue: "La séance est enregistrée, mais ces ressources n'ont pas pu être réservées (déjà prises sur ce créneau) : " })}${names}` });
      } else navigate('/');
    },
    onError: () => setNotice({ ok: false, text: t('diary.session.error', { defaultValue: "L'enregistrement de la séance a échoué." }) }),
  });
  const remove = useMutation({
    mutationFn: () => api.deleteSession(sessionId!),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['diary'] });
      navigate('/');
    },
    onError: () => {
      setConfirmDelete(false);
      setNotice({ ok: false, text: t('diary.session.delete.error', { defaultValue: 'La séance n’a pas pu être supprimée.' }) });
    },
  });

  const onSubmit = () => {
    setSubmitted(true);
    if (errors.length === 0) save.mutate();
  };
  const onPickFiles = (result: unknown) => {
    const picked = (Array.isArray(result) ? result : [result]) as PickedFile[];
    const incoming = picked.map(workspaceResource).filter((r): r is SessionResource => r !== null);
    setDraft((d) => ({ ...d, resources: addResources(d.resources, incoming).resources }));
    mediaLibraryRef.current?.hide();
  };
  const set = <K extends keyof SessionDraft>(k: K, v: SessionDraft[K]) => setDraft((d) => ({ ...d, [k]: v }));
  const rbsLabel = (rid: number) => {
    const r = rbs.find((x) => x.id === rid);
    return r ? (r.typeName ? `${r.name} (${r.typeName})` : r.name) : String(rid);
  };

  if (!loaded) return <p>{t('diary.loading', { defaultValue: 'Chargement…' })}</p>;
  const title = !sessionId
    ? t('diary.session.new', { defaultValue: 'Nouvelle séance' })
    : propose
      ? t('diary.session.modification.propose.title', { defaultValue: 'Proposer une modification' })
      : editable
      ? t('diary.session.edit', { defaultValue: 'Modifier la séance' })
      : t('diary.session.view', { defaultValue: 'Consulter la séance' });

  return (
    <div>
      <div className="d-flex align-items-center justify-content-between gap-12 flex-wrap mb-16">
        <Link to="/" className="btn btn-ghost-tertiary btn-sm px-0 d-inline-flex align-items-center gap-4">
          <IconRafterLeft />
          {t('diary.back', { defaultValue: 'Retour' })}
        </Link>
        <ScreenTitle title={title} />
      </div>
      {notice && (
        <div className="mb-16" data-notice>
          <Alert type={notice.ok ? 'success' : 'warning'}>
            {notice.text}
            {!notice.ok && (
              <div className="mt-8">
                <Link to="/" className="btn btn-outline-tertiary btn-sm">{t('diary.back', { defaultValue: 'Retour' })}</Link>
              </div>
            )}
          </Alert>
        </div>
      )}
      {propose && (
        <div className="mb-16" data-propose-info>
          <Alert type="info">
            {t('diary.session.modification.propose.info', { defaultValue: "Cette séance appartient à un autre enseignant. Votre modification lui sera envoyée sous forme de proposition : elle ne sera appliquée qu'après son acceptation." })}
          </Alert>
        </div>
      )}
      {sessionId && draft.teacherId === ctx.userId && canManage && <PendingModifications sessionId={sessionId} onDone={async (accepted, text) => { if (accepted) { await qc.refetchQueries({ queryKey: ['diary', 'session', sessionId] }); setLoaded(false); } setNotice({ ok: true, text }); }} />}

      <form className="card p-16 mb-16" onSubmit={(e) => { e.preventDefault(); if (editable) onSubmit(); }}>
        <fieldset disabled={!editable} className="border-0 p-0 m-0">
          <div className="d-flex gap-16 flex-wrap mb-12">
            <div style={{ flex: '1 1 22rem', minWidth: '20rem' }}>
              <label htmlFor="ss-subject" className="form-label">{t('diary.subject', { defaultValue: 'Matière' })} *</label>
              <select id="ss-subject" className="form-select" disabled={fromCourse || !editable} value={draft.subjectKey} onChange={(e) => set('subjectKey', e.target.value)}>
                <option value="">—</option>
                {subjects.map((s) =>
                  s.exceptional ? <option key={`x-${s.name}`} value={`exceptional:${s.name}`}>{s.name}</option> : <option key={s.id} value={s.id}>{s.name}</option>,
                )}
                {isExceptional(draft.subjectKey) && !subjects.some((s) => s.exceptional && `exceptional:${s.name}` === draft.subjectKey) && (
                  <option value={draft.subjectKey}>{draft.subjectKey.slice('exceptional:'.length)}</option>
                )}
              </select>
            </div>
            <div style={{ flex: '1 1 22rem', minWidth: '20rem' }}>
              <label htmlFor="ss-class" className="form-label">{t('diary.class', { defaultValue: 'Classe' })} *</label>
              <select id="ss-class" className="form-select" disabled={fromCourse || !editable} value={draft.audienceId} onChange={(e) => set('audienceId', e.target.value)}>
                <option value="">—</option>
                {classes.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
              </select>
            </div>
            <div style={{ flex: '1 1 22rem', minWidth: '20rem' }}>
              <label htmlFor="ss-type" className="form-label">{t('diary.session.type', { defaultValue: 'Type de séance' })} *</label>
              <select id="ss-type" className="form-select" value={draft.typeId} onChange={(e) => set('typeId', e.target.value)}>
                <option value="">—</option>
                {types.map((ty) => <option key={ty.id} value={ty.id}>{ty.label}</option>)}
              </select>
            </div>
          </div>

          <div className="mb-12" style={{ maxWidth: '52rem' }}>
            <label htmlFor="ss-title" className="form-label">{t('diary.session.label', { defaultValue: 'Titre' })}</label>
            <input id="ss-title" className="form-control" maxLength={TITLE_MAX} value={draft.title} placeholder={t('diary.session.title.placeholder', { defaultValue: 'Travail de la séance du jj/mm/aaaa' })} onChange={(e) => set('title', e.target.value)} />
          </div>

          <div className="d-flex gap-16 flex-wrap mb-12">
            <div>
              <label htmlFor="ss-date" className="form-label">{t('diary.date', { defaultValue: 'Date' })} *</label>
              <input id="ss-date" type="date" className="form-control" disabled={fromCourse || !editable} value={draft.date} onChange={(e) => set('date', e.target.value)} />
            </div>
            <div>
              <label htmlFor="ss-start" className="form-label">{t('diary.start', { defaultValue: 'Début' })} *</label>
              <input id="ss-start" type="time" className="form-control" disabled={fromCourse || !editable} value={draft.startTime} onChange={(e) => set('startTime', e.target.value)} />
            </div>
            <div>
              <label htmlFor="ss-end" className="form-label">{t('diary.end', { defaultValue: 'Fin' })} *</label>
              <input id="ss-end" type="time" className="form-control" disabled={fromCourse || !editable} value={draft.endTime} onChange={(e) => set('endTime', e.target.value)} />
            </div>
            {canPublish && (
              <div className="align-self-end pb-8">
                <Checkbox
                  label={t('diary.publish', { defaultValue: 'Publier' })}
                  checked={draft.published}
                  onChange={(e) => set('published', e.target.checked)}
                />
              </div>
            )}
          </div>

          {/* Salle de l'emploi du temps (lecture seule) et réservations */}
          {draft.room && (
            <p className="mb-12" data-room>
              <strong>{t('diary.session.room', { defaultValue: 'Salle' })} :</strong> {draft.room}
            </p>
          )}
          {!fromCourse && rbs.length > 0 && (
            <div className="mb-12" style={{ maxWidth: '52rem' }}>
              <label htmlFor="ss-rbs" className="form-label">{t('diary.session.rbs', { defaultValue: 'Salle ou matériel à réserver' })}</label>
              <select
                id="ss-rbs"
                className="form-select"
                value={rbsPick}
                onChange={(e) => {
                  const rid = Number(e.target.value);
                  setRbsPick('');
                  if (rid && !draft.rbsResourceIds.includes(rid)) set('rbsResourceIds', [...draft.rbsResourceIds, rid]);
                }}
              >
                <option value="">{t('diary.session.rbs.choose', { defaultValue: 'Choisir une ressource…' })}</option>
                {rbs.map((r) => <option key={r.id} value={r.id}>{r.typeName ? `${r.name} (${r.typeName})` : r.name}</option>)}
              </select>
            </div>
          )}
          {draft.rbsResourceIds.length > 0 && (
            <div className="mb-12">
              <Chips
                attrs={{ 'data-rbs-list': true }}
                items={draft.rbsResourceIds.map((rid) => ({ id: String(rid), label: rbsLabel(rid) }))}
                onRemove={editable && !fromCourse
                  ? (id) => set('rbsResourceIds', draft.rbsResourceIds.filter((x) => String(x) !== id))
                  : () => {}}
              />
            </div>
          )}

          <div className="mb-12">
            <div className="form-label">{t('diary.description', { defaultValue: 'Contenu' })}</div>
            {editorReady && (
              <Editor
                key={`${sessionId ?? 'new'}-${editorSeed.v}`}
                content={editorContent(editorSeed.html)}
                mode={editable ? 'edit' : 'read'}
                focus={false}
                variant={editable ? 'outline' : 'ghost'}
                visibility="protected"
                onContentChange={({ editor }: { editor: EditorInstance }) => set('description', editor.isEmpty ? '' : editor.getHTML())}
              />
            )}
          </div>

          <section className="mb-12" aria-labelledby="ss-resources">
            <div id="ss-resources" className="form-label">{t('diary.session.resources', { defaultValue: 'Documents attachés' })}</div>
            {editable && (
              <div className="d-flex gap-8 mb-8 flex-wrap">
                <button type="button" className="btn btn-outline-tertiary btn-sm" onClick={() => mediaLibraryRef.current?.show('attachment')}>
                  {t('diary.resources.add.workspace', { defaultValue: "Ajouter un document de l'espace documentaire" })}
                </button>
                <button type="button" className="btn btn-outline-tertiary btn-sm" onClick={() => setMediacentre(true)}>
                  {t('diary.resources.add.mediacentre', { defaultValue: 'Ajouter une ressource du médiacentre' })}
                </button>
                <button type="button" className="btn btn-outline-tertiary btn-sm" onClick={() => setOffice(true)}>
                  {t('diary.resources.add.office', { defaultValue: 'Ajouter une production bureautique' })}
                </button>
                <button type="button" className="btn btn-outline-tertiary btn-sm" onClick={() => setServiceLink(true)}>
                  {t('diary.resources.add.link', { defaultValue: 'Ajouter un lien vers un service' })}
                </button>
              </div>
            )}
            {draft.resources.length === 0 ? (
              <p className="text-gray-700 mb-0">{t('diary.session.resources.none', { defaultValue: 'Aucun document attaché.' })}</p>
            ) : (
              <ul className="list-unstyled mb-0" data-resources>
                {draft.resources.map((r) => (
                  <li key={`${r.type}-${r.id}`} className="d-flex align-items-center gap-8 py-4 border-bottom">
                    <a href={r.url} target="_blank" rel="noreferrer">{r.name}</a>
                    {r.type === 'mediacentre' && <span className="text-gray-700 small">{t('diary.resources.mediacentre', { defaultValue: 'médiacentre' })}</span>}
                    {r.type === 'office' && <span className="text-gray-700 small">{t('diary.resources.office', { defaultValue: 'document bureautique' })}</span>}
                    {r.type === 'link' && <span className="text-gray-700 small">{t('diary.resources.link', { defaultValue: 'service connecté' })}</span>}
                    {editable && (
                      <button type="button" className="btn btn-ghost-danger btn-sm px-0 ms-auto" onClick={() => set('resources', draft.resources.filter((x) => !(x.type === r.type && x.id === r.id)))}>
                        {t('diary.remove', { defaultValue: 'Retirer' })}
                      </button>
                    )}
                  </li>
                ))}
              </ul>
            )}
          </section>

          <SessionHomeworks
            drafts={homeworks}
            onChange={setHomeworks}
            types={homeworkTypesQuery.data ?? []}
            structureId={structureId}
            audienceId={draft.audienceId}
            futureSessions={futureSessions}
            canPublish={canWrite(ctx.has, ctx.profile, 'publishHomework')}
            readOnly={!owner || !ctx.has('manageHomework')}
          />
        </fieldset>

        {canManage && (
          <SaveAsProgression
            ownerId={ctx.userId}
            title={draft.title}
            description={draft.description}
            subjectLabel={subjectLabelOf(draft.subjectKey, subjects)}
            homeworks={((sessionQuery.data?.homeworks ?? []) as Array<{ description: string; estimatedTime?: number; estimatedtime?: number }>).map((h) => ({ description: h.description, estimatedTime: h.estimatedTime ?? h.estimatedtime ?? 0 }))}
          />
        )}

        {submitted && errors.length > 0 && (
          <div className="mb-16">
            <Alert type="warning">
              <ul className="m-0">{errors.map((e) => <li key={e}>{errorText[e]}</li>)}</ul>
            </Alert>
          </div>
        )}
        <div className="d-flex gap-8 flex-wrap">
          {editable && (
            <button type="submit" className="btn btn-filled btn-primary btn-md" disabled={save.isPending}>
              {propose ? t('diary.session.modification.propose.submit', { defaultValue: 'Envoyer la proposition' }) : sessionId ? t('diary.save', { defaultValue: 'Enregistrer' }) : t('diary.session.add', { defaultValue: 'Créer' })}
            </button>
          )}
          <Link to="/" className="btn btn-outline-tertiary btn-md">{t('diary.cancel', { defaultValue: 'Annuler' })}</Link>
          {sessionId && canDeleteSession(draft, ctx.userId, canManage) && (
            <button type="button" className="btn btn-outline-danger btn-md ms-auto" onClick={() => setConfirmDelete(true)}>{t('diary.delete', { defaultValue: 'Supprimer' })}</button>
          )}
        </div>
        {sessionId && owner && draft.hasVisa && (
          <p className="text-gray-700 mt-8 mb-0" role="note">{t('diary.session.visa.warning', { defaultValue: 'Un visa est posé sur cette séance : elle ne peut plus être supprimée.' })}</p>
        )}
      </form>

      {mediacentre && (
        <MediacentrePicker attached={draft.resources} onAdd={(resource) => setDraft((d) => ({ ...d, resources: addResources(d.resources, [resource]).resources }))} onClose={() => setMediacentre(false)} />
      )}
      {office && (
        <OfficeDocumentPicker attached={draft.resources} onAdd={(resource) => setDraft((d) => ({ ...d, resources: addResources(d.resources, [resource]).resources }))} onClose={() => setOffice(false)} />
      )}
      {serviceLink && (
        <ServiceLinkPicker onAdd={(resource) => setDraft((d) => ({ ...d, resources: addResources(d.resources, [resource]).resources }))} onClose={() => setServiceLink(false)} />
      )}
      <MediaLibrary appCode={appCode} ref={mediaLibraryRef} multiple visibility="protected" {...mediaLibraryHandlers} onSuccess={onPickFiles} />
      {confirmDelete && (
        <Modal id={dialogId} isOpen onModalClose={() => setConfirmDelete(false)} size="md">
          <Modal.Header onModalClose={() => setConfirmDelete(false)}>{t('diary.delete', { defaultValue: 'Supprimer' })}</Modal.Header>
          <Modal.Body>
            <p className="m-0">{t('diary.session.delete.confirm', { defaultValue: 'Supprimer cette séance et ses devoirs ?' })}</p>
          </Modal.Body>
          <Modal.Footer>
            <button type="button" className="btn btn-outline-tertiary btn-md" onClick={() => setConfirmDelete(false)}>{t('diary.cancel', { defaultValue: 'Annuler' })}</button>
            <button type="button" className="btn btn-filled btn-danger btn-md" disabled={remove.isPending} onClick={() => remove.mutate()}>{t('diary.delete', { defaultValue: 'Supprimer' })}</button>
          </Modal.Footer>
        </Modal>
      )}
    </div>
  );
}

export default SessionForm;
