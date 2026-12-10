import { useCallback, useEffect, useState } from 'react';
import { Link, Outlet, useOutletContext } from 'react-router';
import { api } from '../api';
import type { SystemInfo } from '../types';
import { useInterval } from '../lib/hooks';

interface LayoutContext {
  system: SystemInfo | null;
}

/** Storage / routing info from GET /api/system, shared with every page. */
export const useSystem = () => useOutletContext<LayoutContext>().system;

export function Logo() {
  return (
    <svg width="22" height="22" viewBox="0 0 32 32" aria-hidden="true">
      <path d="M16 5 28 26H4Z" fill="currentColor" />
    </svg>
  );
}

export function Layout() {
  const [system, setSystem] = useState<SystemInfo | null>(null);
  const [offline, setOffline] = useState(false);

  const load = useCallback(() => {
    api
      .system()
      .then((s) => {
        setSystem(s);
        setOffline(false);
      })
      .catch(() => setOffline(true));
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
          <StoragePill system={system} offline={offline} />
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
