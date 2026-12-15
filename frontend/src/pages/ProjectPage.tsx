import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router';
import { ArrowLeft, ExternalLink, Globe, Link2 } from 'lucide-react';
import { api, errorText } from '../api';
import { CopyButton } from '../components/CopyButton';
import { DeployDropzone } from '../components/DeployDropzone';
import { DeploymentList } from '../components/DeploymentList';
import { ProjectSettings } from '../components/ProjectSettings';
import { StatusBadge } from '../components/StatusBadge';
import { useToast } from '../components/Toast';
import { formatDuration, hostOf, shortId, timeAgo } from '../lib/format';
import { useDocumentTitle, useInterval } from '../lib/hooks';
import { isInProgress, type Deployment, type Project } from '../types';

type Tab = 'deployments' | 'settings';

export function ProjectPage() {
  const { id = '' } = useParams();
  const toast = useToast();
  const [project, setProject] = useState<Project | null>(null);
  const [deployments, setDeployments] = useState<Deployment[]>([]);
  const [error, setError] = useState<{ status: number; text: string } | null>(null);
  const [tab, setTab] = useState<Tab>('deployments');
  useDocumentTitle(project?.name ?? '');

  const load = useCallback(() => {
    Promise.all([api.getProject(id), api.listDeployments(id)])
      .then(([p, d]) => {
        setProject(p);
        setDeployments(d);
        setError(null);
      })
      .catch((e) => setError({ status: (e as { status?: number }).status ?? 0, text: errorText(e) }));
  }, [id]);
  useEffect(load, [load]);

  const building = deployments.some((d) => isInProgress(d.status));
  useInterval(load, building ? 1000 : 10000);

  // Toast when a deployment we were watching finishes.
  const [watching, setWatching] = useState<string | null>(null);
  useEffect(() => {
    if (!watching) return;
    const d = deployments.find((x) => x.id === watching);
    if (d && !isInProgress(d.status)) {
      setWatching(null);
      if (d.status === 'READY' && d.previewOnly) toast.success('Preview ready. Promote it to make it live.');
      else if (d.status === 'READY' && !d.active) toast.success('Deployed, but not made live: a newer deployment finished first');
      else if (d.status === 'READY') toast.success(`Deployed in ${formatDuration(d.durationMs)} and live`);
      else toast.error(`Deployment failed: ${d.errorMessage ?? 'unknown error'}`);
    }
  }, [deployments, watching, toast]);

  if (error && !project) {
    return (
      <div className="empty">
        <p className="strong">{error.status === 404 ? 'Project not found' : "Couldn't load project"}</p>
        <p className="muted small">{error.text}</p>
        <Link to="/" className="btn btn-secondary btn-sm">
          Back to projects
        </Link>
      </div>
    );
  }

  if (!project) {
    return (
      <div className="stack-lg">
        <div className="skeleton skeleton-title" />
        <div className="card skeleton skeleton-block" />
      </div>
    );
  }

  const active = deployments.find((d) => d.active) ?? null;

  return (
    <>
      <Link to="/" className="back-link muted small">
        <ArrowLeft size={14} /> Projects
      </Link>

      <div className="page-head">
        <div className="min-w-0">
          <h1 className="truncate">{project.name}</h1>
          <div className="url-row">
            <Globe size={14} className="muted" />
            {active ? (
              <a href={project.url} target="_blank" rel="noreferrer" className="link">
                {hostOf(project.url)}
              </a>
            ) : (
              <span className="muted">{hostOf(project.url)}</span>
            )}
            <CopyButton text={project.url} />
          </div>
        </div>
        {active && (
          <a className="btn btn-primary" href={project.url} target="_blank" rel="noreferrer">
            Visit <ExternalLink size={14} />
          </a>
        )}
      </div>

      <section className="card overview">
        <div className="overview-item">
          <span className="label">Status</span>
          {active ? <StatusBadge status="READY" /> : <span className="muted">Not deployed</span>}
        </div>
        <div className="overview-item">
          <span className="label">Live deployment</span>
          <span className="mono">{active ? shortId(active.id) : '—'}</span>
        </div>
        <div className="overview-item">
          <span className="label">Last deployed</span>
          <span>{active ? timeAgo(active.finishedAt ?? active.createdAt) : '—'}</span>
        </div>
        <div className="overview-item">
          <span className="label">Path URL</span>
          <span className="row gap-xs min-w-0">
            <Link2 size={13} className="muted" />
            <a href={project.pathUrl} target="_blank" rel="noreferrer" className="link truncate">
              /sites/{project.slug}/
            </a>
          </span>
        </div>
      </section>

      <nav className="tabs">
        <button className={tab === 'deployments' ? 'tab active' : 'tab'} onClick={() => setTab('deployments')}>
          Deployments <span className="count">{deployments.length}</span>
        </button>
        <button className={tab === 'settings' ? 'tab active' : 'tab'} onClick={() => setTab('settings')}>
          Settings
        </button>
      </nav>

      {tab === 'deployments' ? (
        <div className="stack-lg">
          <DeployDropzone
            projectId={project.id}
            onDeployed={(d) => {
              setDeployments((list) => [d, ...list]);
              setWatching(d.id);
              load();
            }}
          />
          <DeploymentList projectId={project.id} deployments={deployments} onChanged={load} />
        </div>
      ) : (
        <ProjectSettings project={project} onUpdated={setProject} />
      )}
    </>
  );
}
