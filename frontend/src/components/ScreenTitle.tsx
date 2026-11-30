import { useEffect } from 'react';
import { useOutletContext } from 'react-router-dom';

/** Reçu de Root : remplace le nom d'écran déduit de la route, `null` pour y revenir. */
export type SetScreenTitle = (title: string | null) => void;

/**
 * Titre propre à un formulaire, affiché dans le fil d'Ariane (donc dans le `<h1>`). La route ne suffit
 * pas : `/seance/7` sert à modifier, consulter ou proposer une modification selon les droits.
 */
export function ScreenTitle({ title }: { title: string }) {
  const setTitle = useOutletContext<SetScreenTitle>();
  useEffect(() => {
    setTitle(title);
    return () => setTitle(null);
  }, [setTitle, title]);
  return null;
}
