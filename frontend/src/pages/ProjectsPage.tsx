import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router';
import { ExternalLink, Plus, Search } from 'lucide-react';
import { api, errorText } from '../api';
import { NewProjectDialog } from '../components/NewProjectDialog';
import { StatusDot } from '../components/StatusBadge';
import { hostOf, timeAgo } from '../lib/format';
import { useDocumentTitle, useInterval, useTick } from '../lib/hooks';
import { isInProgress, type Project } from '../types';

export function ProjectsPage() {
  useDocumentTitle('Projects');
  useTick();
  const [projects, setProjects] = useState<Project[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [creating, setCreating] = useState(false);

  const load = useCallback(() => {
    api
      .listProjects()
      .then((p) => {
        setProjects(p);
        setError(null);
      })
      .catch((e) => setError(errorText(e)));
  }, []);
  useEffect(load, [load]);

  const building = projects?.some((p) => p.latestDeployment && isInProgress(p.latestDeployment.status)) ?? false;
  useInterval(load, building ? 2000 : 15000);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return (projects ?? []).filter((p) => !q || p.name.toLowerCase().includes(q) || p.slug.includes(q));
  }, [projects, query]);

  return (
    <>
      <div className="page-head">
        <div>
          <h1>Projects</h1>
          <p className="muted">Static sites deployed to S3.</p>
        </div>
        <button className="btn btn-primary" onClick={() => setCreating(true)}>
          <Plus size={16} /> New project
        </button>
      </div>

      {projects && projects.length > 0 && (
        <div className="search">
          <Search size={15} />
          <input value={query} placeholder="Search projects…" onChange={(e) => setQuery(e.target.value)} />
        </div>
      )}

      {error && !projects && (
        <div className="empty">
          <p className="strong">Couldn't load projects</p>
          <p className="muted small">{error}</p>
          <button className="btn btn-secondary btn-sm" onClick={load}>
            Try again
          </button>
        </div>
      )}

      {!projects && !error && (
        <div className="grid">
          {[0, 1, 2].map((i) => (
            <div key={i} className="card project-card skeleton" />
          ))}
        </div>
      )}

      {projects && projects.length === 0 && (
        <div className="empty">
          <div className="empty-art">▲</div>
          <p className="strong">Deploy your first site</p>
          <p className="muted small">Create a project, drop in your build folder, and get a live URL in seconds.</p>
          <button className="btn btn-primary" onClick={() => setCreating(true)}>
            <Plus size={16} /> New project
          </button>
        </div>
      )}

      {projects && projects.length > 0 && filtered.length === 0 && (
        <p className="muted center pad">No projects match “{query}”.</p>
      )}

      <div className="grid">
        {filtered.map((p) => (
          <ProjectCard key={p.id} project={p} />
        ))}
      </div>

      <NewProjectDialog open={creating} onClose={() => setCreating(false)} />
    </>
  );
}

function ProjectCard({ project: p }: { project: Project }) {
  const latest = p.latestDeployment;
  const live = p.activeDeploymentId !== null;
  return (
    <div className="card project-card">
      <div className="project-card-head">
        <div className="avatar">{p.name.charAt(0).toUpperCase()}</div>
        <div className="grow min-w-0">
          {/* stretched link: the whole card is clickable */}
          <Link to={`/projects/${p.id}`} className="strong truncate stretched-link">
            {p.name}
          </Link>
          <div className="muted small truncate">{hostOf(p.url)}</div>
        </div>
        {live && (
          <a className="icon-btn above-link" href={p.url} target="_blank" rel="noreferrer" title="Visit site">
            <ExternalLink size={15} />
          </a>
        )}
      </div>
      <div className="project-card-foot small">
        {latest ? (
          <>
            <StatusDot status={latest.status} />
            <span className="truncate grow">{latest.message || latest.sourceName || 'Deployment'}</span>
            <span className="muted nowrap">{timeAgo(latest.createdAt)}</span>
          </>
        ) : (
          <>
            <StatusDot status={null} />
            <span className="muted">No deployments yet</span>
          </>
        )}
      </div>
    </div>
  );
}
