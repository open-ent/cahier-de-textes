import { useState } from 'react';
import { useTranslation } from 'react-i18next';

import type { StructureRef } from '../context';
import { searchStructures } from '../sessionControl';
import { Suggestions } from './Chips';

/** Choix de l'établissement par saisie du nom ou du code UAI. Ex. « jaur » → Collège Jean Jaurès. */
export function StructurePicker({ structures, current, onPick }: { structures: StructureRef[]; current?: StructureRef; onPick: (id: string) => void }) {
  const { t } = useTranslation(['diary', 'common']);
  /** Saisie en cours ; null : le champ montre l'établissement affiché. */
  const [q, setQ] = useState<string | null>(null);
  const found = q === null ? [] : searchStructures(structures, q);
  return (
    <div
      className="diary-search-field pb-8"
      data-structure-picker
      // Fermé quand le focus quitte le champ ET sa liste : un clic sur une proposition reste possible.
      // Safari ne donne pas le focus à un bouton cliqué : sans ceci, la liste se fermerait avant le clic.
      onMouseDown={(e) => !(e.target instanceof HTMLInputElement) && e.preventDefault()}
      onBlur={(e) => !e.currentTarget.contains(e.relatedTarget as Node | null) && setQ(null)}
    >
      <label htmlFor="diary-structure-search" className="form-label">{t('diary.structure', { defaultValue: 'Établissement' })}</label>
      <input
        id="diary-structure-search"
        type="search"
        className="form-control"
        autoComplete="off"
        placeholder={t('diary.control.structure.placeholder', { defaultValue: 'Nom ou code de l’établissement…' })}
        value={q ?? current?.name ?? ''}
        onFocus={() => setQ('')}
        onChange={(e) => setQ(e.target.value)}
        onKeyDown={(e) => e.key === 'Escape' && setQ(null)}
      />
      <Suggestions
        attrs={{ 'data-suggestions': 'structures' }}
        items={found.map((s) => ({ id: s.id, label: s.uai ? `${s.name} (${s.uai})` : s.name }))}
        onPick={(id) => { setQ(null); onPick(id); }}
      />
      {q !== null && found.length === 0 && <p className="small text-gray-700 m-0" role="status">{t('diary.control.structure.none', { defaultValue: 'Aucun établissement trouvé.' })}</p>}
    </div>
  );
}

export default StructurePicker;
