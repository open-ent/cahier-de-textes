import { Navigate, RouteObject, createHashRouter, useLocation, useParams } from 'react-router-dom';

import { isStudentOrRelative } from './context';
import { useDiaryContext } from './hooks/useDiaryContext';
import { Home } from './screens/Home';
import { List } from './screens/List';
import { Notebooks } from './screens/Notebooks';
import { Archives } from './screens/Archives';
import { HomeworkForm } from './screens/HomeworkForm';
import { Homeworks } from './screens/Homeworks';
import { ProgressionForm } from './screens/ProgressionForm';
import { Progressions } from './screens/Progressions';
import { ProgressionsConsult } from './screens/ProgressionsConsult';
import { Root } from './screens/Root';
import { SessionControl } from './screens/SessionControl';
import { SessionForm } from './screens/SessionForm';
import { Sessions } from './screens/Sessions';

/**
 * Écrans de séance et de devoir remontés à chaque changement d'identifiant ou de paramètres :
 * sans cela, passer d'un devoir à un autre (même route, autre `:id`) gardait les données du
 * précédent. Ex. ouvrir le devoir 12 depuis le devoir 7.
 */
function Keyed({ children }: { children: (key: string) => JSX.Element }) {
  const { id } = useParams();
  const { search } = useLocation();
  return children(`${id ?? ''}${search}`);
}

/** Ancienne adresse d'une séance ou d'un devoir. Ex. `/session/view/7` → `/seance/7`. */
function ToId({ base }: { base: string }) {
  const { id } = useParams();
  return <Navigate to={`${base}/${id}`} replace />;
}

/** Écrans réservés aux enseignants et personnels : un élève ou un parent qui en tape l'adresse revient à l'accueil. */
function Staff({ children }: { children: JSX.Element }) {
  const { profile } = useDiaryContext();
  return isStudentOrRelative(profile) ? <Navigate to="/" replace /> : children;
}

export const routes: RouteObject[] = [
  {
    path: '/',
    element: <Root />,
    children: [
      { index: true, element: <Home /> },
      { path: 'liste', element: <List /> },
      { path: 'devoirs', element: <Homeworks /> },
      { path: 'devoir/:id', element: <Keyed>{(k) => <HomeworkForm key={k} />}</Keyed> },
      { path: 'seances', element: <Sessions /> },
      { path: 'seance/:id', element: <Keyed>{(k) => <SessionForm key={k} />}</Keyed> },
      { path: 'cahiers', element: <Staff><Notebooks /></Staff> },
      { path: 'controle', element: <Staff><SessionControl /></Staff> },
      { path: 'archives', element: <Staff><Archives /></Staff> },
      { path: 'progressions', element: <Staff><Progressions /></Staff> },
      { path: 'progressions/consultation', element: <Staff><ProgressionsConsult /></Staff> },
      // Adresses de l'interface AngularJS, encore présentes dans des favoris et des liens.
      { path: 'administrator/global', element: <Navigate to="/cahiers" replace /> },
      { path: 'list', element: <Navigate to="/liste" replace /> },
      { path: 'view', element: <Navigate to="/" replace /> },
      { path: 'progressions/view', element: <Navigate to="/progressions" replace /> },
      { path: 'progressions/consult', element: <Navigate to="/progressions/consultation" replace /> },
      { path: 'archives/notebooks/view', element: <Navigate to="/archives" replace /> },
      ...['view', 'update', 'propose'].map((verb) => ({ path: `session/${verb}/:id`, element: <ToId base="/seance" /> })),
      ...['view', 'update'].map((verb) => ({ path: `homework/${verb}/:id`, element: <ToId base="/devoir" /> })),
      { path: 'session/create', element: <Navigate to="/seance/nouvelle" replace /> },
      { path: 'homework/create', element: <Navigate to="/devoir/nouveau" replace /> },
      { path: 'progression/:id', element: <Staff><Keyed>{(k) => <ProgressionForm key={k} />}</Keyed></Staff> },
    ],
  },
];

// Hash router : app servie sous `/diary` (route serveur unique), routage dans le fragment. CCTP 51C.
export const router = createHashRouter(routes);
