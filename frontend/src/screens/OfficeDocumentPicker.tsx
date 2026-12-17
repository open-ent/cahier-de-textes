import { Modal } from '@open-ent/react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';

import { api } from '../api';
import { officeResource, recentOfficeDocuments, SessionResource } from '../resources';

interface Props {
  attached: SessionResource[];
  onAdd: (resource: SessionResource) => void;
  onClose: () => void;
}

/** Libellés des formats proposés par la suite bureautique (GET /lool/providers/context). */
const FORMAT_LABELS: Record<string, string> = {
  docx: 'Texte (docx)',
  xlsx: 'Classeur (xlsx)',
  pptx: 'Présentation (pptx)',
  odt: 'Texte (odt)',
  ods: 'Classeur (ods)',
  odp: 'Présentation (odp)',
};

/**
 * Production bureautique jointe à une séance, en deux temps :
 *  1. « Créer et ouvrir » : la suite bureautique de l'ENT crée le document dans l'espace documentaire et
 *     l'ouvre dans un nouvel onglet (GET /lool/document?type=docx&name=…), où l'enseignant le rédige ;
 *  2. « Joindre » : de retour sur la séance, il choisit le document dans la liste de ses documents
 *     bureautiques récents. Une copie protégée est jointe (lisible par les élèves de la séance), qui
 *     s'ouvre dans la suite bureautique sans nouvelle authentification.
 * Ex. « Fiche de lecture » en Texte → l'onglet s'ouvre → retour → « Fiche de lecture.docx » → Joindre.
 */
export function OfficeDocumentPicker({ attached, onAdd, onClose }: Props) {
  const { t } = useTranslation(['diary', 'common']);
  const qc = useQueryClient();
  const [name, setName] = useState('');
  const [format, setFormat] = useState('');
  const templates = useQuery({ queryKey: ['diary', 'office', 'templates'], queryFn: api.officeTemplates, staleTime: Infinity });
  const documents = useQuery({ queryKey: ['diary', 'office', 'documents'], queryFn: async () => recentOfficeDocuments(await api.listOwnDocuments()) });
  const formats = templates.data?.length ? templates.data : ['docx', 'xlsx', 'pptx'];
  const chosen = format || formats[0];

  const create = () => {
    const title = name.trim();
    if (!title) return;
    window.open(`/lool/document?type=${encodeURIComponent(chosen)}&name=${encodeURIComponent(title)}`, '_blank', 'noopener');
    setName('');
  };

  const attach = useMutation({
    mutationFn: async (doc: { _id: string; name: string }) => {
      const copy = await api.transferToProtected(doc._id);
      const resource = officeResource({ _id: copy._id, name: copy.name || doc.name });
      if (!resource) throw new Error('format');
      return resource;
    },
    onSuccess: (resource) => onAdd(resource),
  });

  const isAttached = (docName: string) => attached.some((a) => a.type === 'office' && a.name === docName);

  return (
    <Modal id={useId()} isOpen onModalClose={onClose} size="lg" scrollable>
      <Modal.Header onModalClose={onClose}>{t('diary.resources.add.office', { defaultValue: 'Ajouter une production bureautique' })}</Modal.Header>
      <Modal.Body>
        <h3 className="h5 mb-8">{t('diary.resources.office.create.title', { defaultValue: '1. Créer le document' })}</h3>
        <div className="d-flex gap-8 mb-16 flex-wrap align-items-end">
          <div className="flex-fill" style={{ minWidth: '16rem' }}>
            <label htmlFor="office-name" className="form-label">{t('diary.resources.office.name', { defaultValue: 'Nom du document' })}</label>
            <input
              id="office-name"
              className="form-control"
              value={name}
              placeholder={t('diary.resources.office.name.placeholder', { defaultValue: 'Fiche de lecture' })}
              onChange={(e) => setName(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter') {
                  e.preventDefault();
                  create();
                }
              }}
            />
          </div>
          <div>
            <label htmlFor="office-format" className="form-label">{t('diary.resources.office.format', { defaultValue: 'Type' })}</label>
            <select id="office-format" className="form-select" value={chosen} onChange={(e) => setFormat(e.target.value)}>
              {formats.map((f) => <option key={f} value={f}>{FORMAT_LABELS[f] ?? f}</option>)}
            </select>
          </div>
          <button type="button" className="btn btn-filled btn-primary btn-md" disabled={!name.trim()} onClick={create}>
            {t('diary.resources.office.create', { defaultValue: 'Créer et ouvrir' })}
          </button>
        </div>
        <p className="text-gray-700 small">
          {t('diary.resources.office.create.hint', { defaultValue: "Le document s'ouvre dans la suite bureautique, dans un nouvel onglet. Une fois rédigé, revenez ici pour le joindre." })}
        </p>

        <div className="d-flex align-items-center gap-8 mb-8">
          <h3 className="h5 m-0">{t('diary.resources.office.attach.title', { defaultValue: '2. Joindre un document bureautique' })}</h3>
          <button
            type="button"
            className="btn btn-ghost-primary btn-sm ms-auto"
            onClick={() => qc.invalidateQueries({ queryKey: ['diary', 'office', 'documents'] })}
          >
            {t('diary.resources.office.refresh', { defaultValue: 'Actualiser la liste' })}
          </button>
        </div>
        {documents.isPending && <p role="status">{t('diary.loading', { defaultValue: 'Chargement…' })}</p>}
        {documents.isError && <p className="text-danger" role="alert">{t('diary.resources.office.error', { defaultValue: 'Impossible de lire vos documents.' })}</p>}
        {documents.data && documents.data.length === 0 && (
          <p className="text-gray-700">{t('diary.resources.office.none', { defaultValue: "Aucun document bureautique dans votre espace documentaire." })}</p>
        )}
        {documents.data && documents.data.length > 0 && (
          <ul className="list-unstyled mb-0" data-office-documents>
            {documents.data.map((d) => (
              <li key={d._id} className="d-flex align-items-center gap-8 py-4 border-bottom">
                <span>{d.name}</span>
                <button
                  type="button"
                  className="btn btn-outline-primary btn-sm ms-auto"
                  disabled={attach.isPending || isAttached(d.name)}
                  onClick={() => attach.mutate(d)}
                >
                  {isAttached(d.name) ? t('diary.resources.attached', { defaultValue: 'Joint' }) : t('diary.resources.attach.one', { defaultValue: 'Joindre' })}
                </button>
              </li>
            ))}
          </ul>
        )}
        {attach.isError && <p className="text-danger mt-8" role="alert">{t('diary.resources.office.attach.error', { defaultValue: "Le document n'a pas pu être joint." })}</p>}
      </Modal.Body>
      <Modal.Footer>
        <button type="button" className="btn btn-outline-tertiary btn-md" onClick={onClose}>{t('diary.close', { defaultValue: 'Fermer' })}</button>
      </Modal.Footer>
    </Modal>
  );
}
