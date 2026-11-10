import type { ReactNode } from 'react';

export function ErrorBanner({
  message,
  onRetry,
  retryLabel = 'Yritä uudelleen',
}: {
  message: string;
  onRetry?: () => void;
  retryLabel?: string;
}): JSX.Element {
  return (
    <div className="banner banner--error" role="alert">
      <span className="banner__icon" aria-hidden="true">
        !
      </span>
      <div className="banner__body">
        <p className="banner__title">Tietojen lataus epäonnistui</p>
        <p className="banner__message">{message}</p>
      </div>
      {onRetry ? (
        <button type="button" className="button button--ghost" onClick={onRetry}>
          {retryLabel}
        </button>
      ) : null}
    </div>
  );
}

export function InfoBanner({ message, children }: { message: string; children?: ReactNode }): JSX.Element {
  return (
    <div className="banner banner--info" role="status">
      <span className="banner__icon" aria-hidden="true">
        i
      </span>
      <div className="banner__body">
        <p className="banner__message">{message}</p>
        {children}
      </div>
    </div>
  );
}
