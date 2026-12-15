import { useState } from 'react';
import { ChevronDown, ExternalLink, RotateCcw, Trash2 } from 'lucide-react';
import { api, errorText } from '../api';
import { formatBytes, formatDuration, fullDate, shortId, timeAgo } from '../lib/format';
import { useTick } from '../lib/hooks';
import { isInProgress, type Deployment } from '../types';
import { LogView } from './LogView';
import { StatusBadge } from './StatusBadge';
import { useToast } from './Toast';

interface Props {
  projectId: string;
  deployments: Deployment[];
  onChanged: () => void;
}

export function DeploymentList({ projectId, deployments, onChanged }: Props) {
  useTick();
  // Rows are expanded by default while building, so you can watch the logs live.
  const [toggled, setToggled] = useState<Record<string, boolean>>({});
  const [busyId, setBusyId] = useState<string | null>(null);
  const toast = useToast();

  const activeIndex = deployments.findIndex((d) => d.active);

  const run = async (id: string, action: () => Promise<unknown>, success: string) => {
    setBusyId(id);
    try {
      await action();
      toast.success(success);
      onChanged();
    } catch (err) {
      toast.error(errorText(err));
    } finally {
      setBusyId(null);
    }
  };

  if (deployments.length === 0) {
    return (
      <div className="empty small-empty">
        <p className="strong">No deployments yet</p>
        <p className="muted small">Drop your build above to ship the first version.</p>
      </div>
    );
  }

  return (
    <ul className="deployments card">
      {deployments.map((d, index) => {
        const expanded = toggled[d.id] ?? isInProgress(d.status);
        // A preview has never been live, so making it live is a promotion even if it is older.
        const isOlder = activeIndex !== -1 && index > activeIndex && !d.previewOnly;
        return (
          <li key={d.id} className={`deployment ${d.active ? 'is-active' : ''}`}>
            <div className="deployment-row">
              <button
                className="deployment-main"
                onClick={() => setToggled((t) => ({ ...t, [d.id]: !expanded }))}
                aria-expanded={expanded}
              >
                <ChevronDown size={14} className={`chevron ${expanded ? 'open' : ''}`} />
                <span className="mono muted deployment-id">{shortId(d.id)}</span>
                <StatusBadge status={d.status} />
                {d.active && <span className="tag">Current</span>}
                {d.previewOnly && <span className="tag tag-preview">Preview</span>}
                <span className="deployment-msg">{d.message || d.sourceName || 'Deployment'}</span>
              </button>

              <div className="deployment-meta muted small">
                {d.status === 'READY' && (
                  <span className="hide-sm">
                    {d.fileCount} files · {formatBytes(d.totalBytes)}
                  </span>
                )}
                {d.durationMs != null && <span className="hide-sm">{formatDuration(d.durationMs)}</span>}
                <span title={fullDate(d.createdAt)}>{timeAgo(d.createdAt)}</span>
              </div>

              <div className="deployment-actions">
                {d.previewUrl && (
                  <a className="icon-btn" href={d.previewUrl} target="_blank" rel="noreferrer" title="Open this exact deployment">
                    <ExternalLink size={15} />
                  </a>
                )}
                {d.status === 'READY' && !d.active && (
                  <button
                    className="btn btn-secondary btn-sm"
                    disabled={busyId === d.id}
                    onClick={() =>
                      void run(d.id, () => api.promote(projectId, d.id),
                        isOlder ? `Rolled back to ${shortId(d.id)}` : `${shortId(d.id)} is now live`)
                    }
                  >
                    <RotateCcw size={13} /> {isOlder ? 'Rollback' : 'Promote'}
                  </button>
                )}
                {!d.active && !isInProgress(d.status) && (
                  <button
                    className="icon-btn icon-btn-danger"
                    title="Delete deployment"
                    disabled={busyId === d.id}
                    onClick={() => {
                      if (window.confirm(`Delete deployment ${shortId(d.id)} and its files?`)) {
                        void run(d.id, () => api.deleteDeployment(d.id), 'Deployment deleted');
                      }
                    }}
                  >
                    <Trash2 size={15} />
                  </button>
                )}
              </div>
            </div>

            {expanded && (
              <div className="deployment-detail">
                {d.errorMessage && <p className="form-error">{d.errorMessage}</p>}
                <LogView deploymentId={d.id} status={d.status} />
              </div>
            )}
          </li>
        );
      })}
    </ul>
  );
}
