import { useQuery } from '@tanstack/react-query';
import { useEffect, useState } from 'react';

import { api, Child } from '../api';
import { courseFilter, readScope, Scope, SearchClass, SearchTeacher } from '../searchScope';
import { useDiaryContext } from './useDiaryContext';
import { pickChild, readCachedChild, readPreferredChild, rememberChild } from '../parentChild';

/**
 * Qui consulte quoi : enseignant et classes choisis dans la recherche (enseignant, personnel),
 * enfant choisi (parent). Renvoie le périmètre de lecture, les filtres de cours et l'état des
 * contrôles. Ex. parent de deux enfants : le premier est sélectionné d'office.
 */
export function useReadScope() {
  const ctx = useDiaryContext();
  const [teacher, setTeacher] = useState<SearchTeacher | null>(null);
  const [classes, setClasses] = useState<SearchClass[]>([]);
  const [childId, setLocalChildId] = useState('');
  const relative = ctx.profile === 'relative';
  const childrenQuery = useQuery({ queryKey: ['diary', 'children'], queryFn: api.getChildren, enabled: relative && ctx.ready });
  const allChildren: Child[] = childrenQuery.data ?? [];
  const children: Child[] = allChildren.filter((c) => !ctx.structure || !c.structureId || c.structureId === ctx.structure.id);

  // Enfant choisi ailleurs dans l'ENT (tableau de bord, emploi du temps…) : affiché d'office, et
  // s'il est scolarisé dans l'autre établissement (collège / lycée), on y bascule.
  const preferredQuery = useQuery({ queryKey: ['diary', 'shared-child'], queryFn: readPreferredChild, enabled: relative && ctx.ready, staleTime: Infinity });
  const [followed, setFollowed] = useState(false);
  useEffect(() => {
    if (!relative || followed || allChildren.length === 0 || preferredQuery.isLoading) return;
    setFollowed(true);
    const wanted = preferredQuery.data?.childId ?? readCachedChild();
    const target = allChildren.find((c) => c.id === wanted);
    if (target?.structureId && ctx.structure && target.structureId !== ctx.structure.id
      && ctx.structures.some((s) => s.id === target.structureId)) {
      ctx.selectStructure(target.structureId);
    }
    if (target) setLocalChildId(target.id);
  }, [relative, followed, allChildren, preferredQuery.isLoading, preferredQuery.data, ctx]);
  useEffect(() => {
    if (relative && followed && children.length > 0 && !children.some((c) => c.id === childId)) {
      setLocalChildId(pickChild(children, readCachedChild()));
    }
  }, [relative, followed, childId, children]);

  /** Choix du parent dans le cahier de textes : partagé avec les autres applications. */
  const setChildId = (id: string) => {
    setLocalChildId(id);
    const child = allChildren.find((c) => c.id === id);
    if (child) rememberChild({ childId: id, structureId: child.structureId });
  };

  const canSearch = ctx.has('diarySearch') && (ctx.profile === 'teacher' || ctx.profile === 'personnel');
  // Droit de visa (direction) : le filtre de classe montre la classe entière, pas seulement ses séances.
  const manager = ctx.has('manageVisa') || ctx.has('readVisa');
  const scope: Scope = readScope(ctx.profile, ctx.userId, canSearch ? teacher : null, canSearch ? classes : [], childId || undefined, manager);
  return {
    scope,
    canSearch,
    teacher,
    setTeacher,
    classes,
    setClasses,
    children,
    childId,
    setChildId,
    courses: courseFilter(scope, canSearch ? classes : [], ctx.userId),
  };
}
