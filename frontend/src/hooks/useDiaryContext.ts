import { useEdificeClient, useHasWorkflow } from '@open-ent/react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useMemo } from 'react';

import { api } from '../api';
import { initialStructureId, isLocalAdmin, Profile, profileOf, StructureRef, userStructures, WORKFLOW, withInspected, WorkflowKey } from '../context';

/** Hors du préfixe `diary`, que les écrans invalident après chaque écriture : la relecture pourrait précéder l'enregistrement. */
const PREFERENCE_KEY = ['diary-context', 'structure-preference'];

export interface DiaryContext {
  /** Session chargée et établissement initial résolu. */
  ready: boolean;
  userId: string;
  /** Nom affiché de l'usager (inscrit sur les visas). */
  userName: string;
  firstName: string;
  lastName: string;
  profile: Profile;
  /** Administrateur local de l'établissement courant. */
  localAdmin: boolean;
  /** A le droit de workflow (ex. `has('manageSession')`). */
  has: (k: WorkflowKey) => boolean;
  structures: StructureRef[];
  structure: StructureRef | undefined;
  /** Change d'établissement et le mémorise (préférence `cdt.structure`, partagée avec l'AngularJS). */
  selectStructure: (id: string) => void;
}

/** Profil, droits et établissement courant de l'usager connecté. */
export function useDiaryContext(): DiaryContext {
  const { user, init } = useEdificeClient();
  // Un appel par droit : le socle n'expose qu'une vérification unitaire.
  const rights: Record<WorkflowKey, unknown> = {
    view: useHasWorkflow(WORKFLOW.view),
    calendarView: useHasWorkflow(WORKFLOW.calendarView),
    listView: useHasWorkflow(WORKFLOW.listView),
    accessOwnData: useHasWorkflow(WORKFLOW.accessOwnData),
    accessChildData: useHasWorkflow(WORKFLOW.accessChildData),
    accessExternalData: useHasWorkflow(WORKFLOW.accessExternalData),
    diarySearch: useHasWorkflow(WORKFLOW.diarySearch),
    readSession: useHasWorkflow(WORKFLOW.readSession),
    manageSession: useHasWorkflow(WORKFLOW.manageSession),
    publishSession: useHasWorkflow(WORKFLOW.publishSession),
    readHomework: useHasWorkflow(WORKFLOW.readHomework),
    manageHomework: useHasWorkflow(WORKFLOW.manageHomework),
    publishHomework: useHasWorkflow(WORKFLOW.publishHomework),
    setProgressHomework: useHasWorkflow(WORKFLOW.setProgressHomework),
    settingTypesRead: useHasWorkflow(WORKFLOW.settingTypesRead),
    settingTypesManage: useHasWorkflow(WORKFLOW.settingTypesManage),
    adminAccess: useHasWorkflow(WORKFLOW.adminAccess),
    adminVisaMassManage: useHasWorkflow(WORKFLOW.adminVisaMassManage),
    manageVisa: useHasWorkflow(WORKFLOW.manageVisa),
    readVisa: useHasWorkflow(WORKFLOW.readVisa),
    readNotebookArchives: useHasWorkflow(WORKFLOW.readNotebookArchives),
    searchNotebookArchiveTeachers: useHasWorkflow(WORKFLOW.searchNotebookArchiveTeachers),
  };

  const profile = profileOf(user?.type);
  const queryClient = useQueryClient();
  const preferenceQuery = useQuery({ queryKey: PREFERENCE_KEY, queryFn: api.getStructurePreference, staleTime: Infinity, enabled: init });
  // Seul un personnel peut être habilité inspecteur.
  const inspectedQuery = useQuery({ queryKey: ['diary-context', 'inspector-structures'], queryFn: api.getInspectorStructures, staleTime: Infinity, enabled: init && profile === 'personnel' });
  const savePreference = useMutation({ mutationFn: api.saveStructurePreference });

  const structures = useMemo(() => withInspected(userStructures(user?.structures, user?.structureNames, user?.uai), inspectedQuery.data), [user, inspectedQuery.data]);
  const loading = preferenceQuery.isLoading || inspectedQuery.isLoading;
  // L'établissement courant se déduit de la préférence en cache, commune à tous les écrans : un état propre à
  // chaque composant laissait l'écran affiché sur l'ancien établissement après un changement.
  const structureId = init && !loading ? initialStructureId(structures, preferenceQuery.data?.id) : '';

  const selectStructure = (id: string) => {
    const next = structures.find((s) => s.id === id);
    if (!next) return;
    queryClient.setQueryData(PREFERENCE_KEY, next);
    savePreference.mutate(next);
  };

  return {
    ready: init && !loading && (structureId !== '' || structures.length === 0),
    userId: user?.userId ?? '',
    userName: user?.username ?? '',
    firstName: user?.firstName ?? '',
    lastName: user?.lastName ?? '',
    profile,
    localAdmin: isLocalAdmin(user?.functions, structureId),
    has: (k) => rights[k] === true,
    structures,
    structure: structures.find((s) => s.id === structureId),
    selectStructure,
  };
}
