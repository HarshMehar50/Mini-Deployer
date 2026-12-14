import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { ApiError, api, errorText, onUnauthorized } from '../api';
import { LoginPage } from '../pages/LoginPage';
import type { AuthStatus, User } from '../types';

interface AuthContextValue {
  user: User;
  logout: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

/** The logged-in user. Only usable below <AuthGate>, which guarantees there is one. */
export function useAuth(): AuthContextValue {
  const value = useContext(AuthContext);
  if (!value) throw new Error('useAuth must be used inside AuthGate');
  return value;
}

/** Shows the login (or first-time setup) page until someone is logged in. */
export function AuthGate({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<AuthStatus | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      setStatus(await api.authStatus());
      setError(null);
    } catch (e) {
      // This endpoint is public, so a 4xx means some other server is answering.
      const wrongServer = e instanceof ApiError && e.status >= 400 && e.status < 500;
      setError(
        wrongServer
          ? `Another server answered (HTTP ${e.status}). Check that BACKEND_URL in frontend/vite.config.ts points to miniS3.`
          : errorText(e),
      );
    }
  }, []);
  useEffect(() => void load(), [load]);

  // The session ended while the app was open (expired, or the server restarted).
  useEffect(() => onUnauthorized(() => setStatus((s) => (s ? { ...s, user: null } : s))), []);

  const user = status?.user ?? null;
  const value = useMemo(
    () =>
      user && {
        user,
        logout: async () => {
          await api.logout();
          await load();
        },
      },
    [user, load],
  );

  if (error) {
    return (
      <div className="auth-page">
        <div className="empty">
          <p className="strong">Can't connect to the backend</p>
          <p className="muted small">{error}</p>
          <button className="btn btn-secondary btn-sm" onClick={() => void load()}>
            Try again
          </button>
        </div>
      </div>
    );
  }
  if (!status) return null;
  if (!value) {
    return (
      <LoginPage
        firstRun={status.firstRun}
        registrationOpen={status.registrationOpen}
        onLoggedIn={(u) => setStatus({ ...status, user: u, firstRun: false })}
      />
    );
  }
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
