import { Link, NavLink, Outlet } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';

export function Layout(): JSX.Element {
  const { user, logout } = useAuth();

  return (
    <div className="app-shell">
      <header className="app-header no-print">
        <div className="app-header__inner">
          <Link to="/" className="app-brand">
            <span className="app-brand__mark" aria-hidden="true" />
            <span className="app-brand__text">
              <strong>R1 Mittari</strong>
              <small>Bestcool</small>
            </span>
          </Link>

          <nav className="app-nav" aria-label="Päävalikko">
            <NavLink to="/" className={({ isActive }) => `app-nav__link${isActive ? ' is-active' : ''}`} end>
              Mittauskohteet
            </NavLink>
          </nav>

          <div className="app-header__user">
            {user ? (
              <span className="app-header__identity">
                <span className="app-header__name">{user.name}</span>
                <span className="app-header__role">{roleLabel(user.role)}</span>
              </span>
            ) : null}
            <button type="button" className="button button--ghost" onClick={logout}>
              Kirjaudu ulos
            </button>
          </div>
        </div>
      </header>

      <main className="app-main">
        <Outlet />
      </main>

      <footer className="app-footer no-print">
        <span>R1 Mittari · Mittausdata tallennetaan Bestcoolin pilvipalveluun</span>
      </footer>
    </div>
  );
}

function roleLabel(role: string): string {
  switch (role) {
    case 'owner':
      return 'Omistaja';
    case 'technician':
      return 'Teknikko';
    case 'viewer':
      return 'Lukija';
    default:
      return role;
  }
}
