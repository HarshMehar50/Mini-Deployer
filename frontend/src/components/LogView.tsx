import { useCallback, useEffect, useRef, useState } from 'react';
import { api, errorText } from '../api';
import { useInterval } from '../lib/hooks';
import { isInProgress, type DeploymentStatus } from '../types';

/** Deployment log, refreshed every second while the deployment is still running. */
export function LogView({ deploymentId, status }: { deploymentId: string; status: DeploymentStatus }) {
  const [logs, setLogs] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const box = useRef<HTMLPreElement>(null);

  const load = useCallback(() => {
    api
      .getLogs(deploymentId)
      .then((l) => setLogs(l.logs))
      .catch((e) => setError(errorText(e)));
  }, [deploymentId]);

  // Reload when the status changes (e.g. UPLOADING -> READY) so the final lines show up.
  useEffect(load, [load, status]);
  useInterval(load, isInProgress(status) ? 1000 : null);

  useEffect(() => {
    if (box.current) box.current.scrollTop = box.current.scrollHeight;
  }, [logs]);

  if (error) return <pre className="logs logs-error">{error}</pre>;
  if (logs === null) return <pre className="logs muted">Loading logs…</pre>;

  return (
    <pre className="logs" ref={box}>
      {logs
        .trimEnd()
        .split('\n')
        .map((line, i) => {
          const m = /^\[([^\]]+)\]\s?(.*)$/.exec(line);
          const text = m ? m[2] : line;
          return (
            <div key={i} className={text.startsWith('ERROR') ? 'log-line log-error' : 'log-line'}>
              {m && <span className="log-time">{m[1]}</span>}
              <span>{text}</span>
            </div>
          );
        })}
    </pre>
  );
}
