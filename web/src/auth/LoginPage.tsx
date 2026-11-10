import { useState, type FormEvent } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { useAuth } from './AuthContext';
import { ApiError } from '../lib/api';

export function LoginPage(): JSX.Element {
  const { login, isAuthenticated } = useAuth();
  const location = useLocation();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

  if (isAuthenticated) {
    const from = (location.state as { from?: string } | null)?.from ?? '/';
    return <Navigate to={from} replace />;
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    setError(null);
    if (!email.trim() || !password) {
      setError('Anna sähköposti ja salasana.');
      return;
    }
    setIsSubmitting(true);
    try {
      await login(email.trim(), password);
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message);
      } else {
        setError('Kirjautuminen epäonnistui. Yritä uudelleen.');
      }
    } finally {
      setIsSubmitting(false);
    }
  }

  return (
    <div className="login-shell">
      <div className="login-card">
        <div className="login-brand">
          <span className="login-brand__mark" aria-hidden="true" />
          <div>
            <h1 className="login-brand__title">R1 Mittari</h1>
            <p className="login-brand__subtitle">Kylmäteho- ja COP-mittaukset</p>
          </div>
        </div>

        <form onSubmit={handleSubmit} className="stack" noValidate>
          {error ? (
            <div className="banner banner--error" role="alert">
              {error}
            </div>
          ) : null}

          <label className="field">
            <span className="field__label">Sähköposti</span>
            <input
              className="field__input"
              type="email"
              autoComplete="username"
              inputMode="email"
              placeholder="etunimi.sukunimi@bestcool.eu"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              disabled={isSubmitting}
            />
          </label>

          <label className="field">
            <span className="field__label">Salasana</span>
            <input
              className="field__input"
              type="password"
              autoComplete="current-password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              disabled={isSubmitting}
            />
          </label>

          <button className="button button--primary button--block" type="submit" disabled={isSubmitting}>
            {isSubmitting ? 'Kirjaudutaan…' : 'Kirjaudu sisään'}
          </button>
        </form>

        <p className="login-footnote">Tunnukset ovat Bestcoolin asiakaspalvelun toimittamia.</p>
      </div>
    </div>
  );
}
