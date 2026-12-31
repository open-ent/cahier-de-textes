import { Modal } from '@open-ent/react';
import { useQuery } from '@tanstack/react-query';
import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';

import { api } from '../api';
import { linkResource, normalizeServiceUrl, serviceSuggestions, SessionResource } from '../resources';

interface Props {
  onAdd: (resource: SessionResource) => void;
  onClose: () => void;
}

/**
 * Lien vers un service connecté (ÉLÉA, classe virtuelle…) joint à une séance. L'enseignant part d'un
 * connecteur de l'ENT (la liste reprend ses applications externes) ou colle une adresse, puis donne un
 * libellé. Les élèves l'ouvrent depuis la séance ; un connecteur de l'ENT les connecte sans nouvelle
 * authentification. Ex. ÉLÉA → « Parcours sur la nouvelle » → Ajouter.
 */
export function ServiceLinkPicker({ onAdd, onClose }: Props) {
  const { t } = useTranslation(['diary', 'common']);
  const [label, setLabel] = useState('');
  const [url, setUrl] = useState('');
  const [touched, setTouched] = useState(false);
  const apps = useQuery({ queryKey: ['diary', 'applications'], queryFn: async () => serviceSuggestions(await api.applicationsList()), staleTime: 5 * 60_000 });
  const valid = normalizeServiceUrl(url) !== null;

  const add = () => {
    setTouched(true);
    const resource = linkResource(label, url);
    if (!resource) return;
    onAdd(resource);
    onClose();
  };

  return (
    <Modal id={useId()} isOpen onModalClose={onClose} size="md">
      <Modal.Header onModalClose={onClose}>{t('diary.resources.add.link', { defaultValue: 'Ajouter un lien vers un service' })}</Modal.Header>
      <Modal.Body>
        {(apps.data?.length ?? 0) > 0 && (
          <div className="mb-12">
            <label htmlFor="link-service" className="form-label">{t('diary.resources.link.service', { defaultValue: "Service connecté de l'ENT" })}</label>
            <select
              id="link-service"
              className="form-select"
              value={apps.data!.some((a) => a.url === url) ? url : ''}
              onChange={(e) => {
                const app = apps.data!.find((a) => a.url === e.target.value);
                setUrl(e.target.value);
                if (app && !label.trim()) setLabel(app.label);
              }}
            >
              <option value="">{t('diary.resources.link.service.choose', { defaultValue: 'Choisir un service…' })}</option>
              {apps.data!.map((a) => <option key={a.url} value={a.url}>{a.label}</option>)}
            </select>
          </div>
        )}
        <div className="mb-12">
          <label htmlFor="link-url" className="form-label">{t('diary.resources.link.url', { defaultValue: 'Adresse' })} *</label>
          <input
            id="link-url"
            className={`form-control${touched && !valid ? ' is-invalid' : ''}`}
            value={url}
            placeholder="https://"
            onChange={(e) => setUrl(e.target.value)}
          />
          {touched && !valid && (
            <div className="invalid-feedback d-block">{t('diary.resources.link.url.invalid', { defaultValue: 'Saisissez une adresse web valide.' })}</div>
          )}
        </div>
        <div>
          <label htmlFor="link-label" className="form-label">{t('diary.resources.link.label', { defaultValue: 'Libellé' })}</label>
          <input
            id="link-label"
            className="form-control"
            value={label}
            placeholder={t('diary.resources.link.label.placeholder', { defaultValue: 'Classe virtuelle du mardi 12 janvier' })}
            onChange={(e) => setLabel(e.target.value)}
          />
        </div>
      </Modal.Body>
      <Modal.Footer>
        <button type="button" className="btn btn-outline-tertiary btn-md" onClick={onClose}>{t('diary.cancel', { defaultValue: 'Annuler' })}</button>
        <button type="button" className="btn btn-filled btn-primary btn-md" onClick={add}>{t('diary.resources.link.add', { defaultValue: 'Ajouter' })}</button>
      </Modal.Footer>
    </Modal>
  );
}
