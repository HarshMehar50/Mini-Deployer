import { useCallback, useEffect, useState } from 'react';
import { Link, Outlet, useOutletContext } from 'react-router';
import { KeyRound, LogOut } from 'lucide-react';
import { ApiError, api, errorText } from '../api';
import type { SystemInfo } from '../types';
import { useInterval } from '../lib/hooks';
import { useAuth } from './Auth';
import { Logo } from './Logo';
import { useToast } from './Toast';

interface LayoutContext {
  system: SystemInfo | null;
}

/** Storage / routing info from GET /api/system, shared with every page. */
export const useSystem = () => useOutletContext<LayoutContext>().system;

export function Layout() {
  const { user, logout } = useAuth();
  const toast = useToast();
  const [system, setSystem] = useState<SystemInfo | null>(null);
  const [offline, setOffline] = useState(false);

  const load = useCallback(() => {
    api
      .system()
      .then((s) => {
        setSystem(s);
        setOffline(false);
      })
      .catch((e) => {
        // A 4xx means it did answer; a lost session is handled by AuthGate.
        if (!(e instanceof ApiError) || e.status === 0 || e.status >= 500) setOffline(true);
      });
  }, []);
  useEffect(load, [load]);
  useInterval(load, 30_000);

  return (
    <div className="app">
      <header className="topbar">
        <div className="container topbar-inner">
          <Link to="/" className="brand">
            <Logo />
            <span>miniS3</span>
          </Link>
          <div className="row gap-sm">
            <StoragePill system={system} offline={offline} />
            <span className="muted small hide-sm">{user.username}</span>
            <Link to="/tokens" className="icon-btn" title="API tokens" aria-label="API tokens">
              <KeyRound size={15} />
            </Link>
            <button
              className="icon-btn"
              title="Log out"
              aria-label="Log out"
              onClick={() => logout().catch((e) => toast.error(errorText(e)))}
            >
              <LogOut size={15} />
            </button>
          </div>
        </div>
      </header>
      <main className="container page">
        <Outlet context={{ system } satisfies LayoutContext} />
      </main>
    </div>
  );
}

function StoragePill({ system, offline }: { system: SystemInfo | null; offline: boolean }) {
  if (offline) {
    return (
      <span className="pill pill-error" title="The backend did not respond">
        <span className="dot" /> Backend offline
      </span>
    );
  }
  if (!system) return <span className="pill skeleton-text">Connecting…</span>;
  const ok = system.storageReachable;
  return (
    <span
      className={`pill ${ok ? 'pill-ok' : 'pill-error'}`}
      title={`Bucket ${system.bucket} · ${system.region} · ${system.endpoint}`}
    >
      <span className="dot" />
      {ok ? `s3://${system.bucket}` : 'Storage unreachable'}
    </span>
  );
}
