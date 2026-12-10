import { useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router';
import { api, errorText } from '../api';
import { slugify } from '../lib/format';
import { Modal } from './Modal';
import { useSystem } from './Layout';

export function siteHost(appOrigin: string | undefined, slug: string) {
  try {
    return `${slug}.${new URL(appOrigin ?? '').host}`;
  } catch {
    return `${slug}.localhost:8080`;
  }
}

export function NewProjectDialog({ open, onClose }: { open: boolean; onClose: () => void }) {
  const system = useSystem();
  const navigate = useNavigate();
  const [name, setName] = useState('');
  const [slug, setSlug] = useState('');
  const [slugEdited, setSlugEdited] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const effectiveSlug = slugEdited ? slug : name.trim() ? slugify(name) : '';

  const close = () => {
    setName('');
    setSlug('');
    setSlugEdited(false);
    setError(null);
    onClose();
  };

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    if (!name.trim()) return;
    setBusy(true);
    setError(null);
    try {
      const project = await api.createProject(name.trim(), slugEdited ? slug : undefined);
      close();
      navigate(`/projects/${project.id}`);
    } catch (err) {
      setError(errorText(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={close}
      title="New project"
      description="A project gets its own URL. Every upload creates a new deployment."
    >
      <form onSubmit={submit} className="stack">
        <label className="field">
          <span>Project name</span>
          <input
            autoFocus
            value={name}
            maxLength={100}
            placeholder="My portfolio"
            onChange={(e) => setName(e.target.value)}
          />
        </label>
        <label className="field">
          <span>URL</span>
          <div className="input-group">
            <input
              value={effectiveSlug}
              maxLength={40}
              placeholder="my-portfolio"
              onChange={(e) => {
                setSlugEdited(true);
                setSlug(e.target.value.toLowerCase().replace(/[^a-z0-9-]/g, ''));
              }}
            />
            <span className="input-suffix">.{siteHost(system?.appOrigin, '').slice(1)}</span>
          </div>
          <small className="muted">
            Your site will live at <code>{siteHost(system?.appOrigin, effectiveSlug || 'your-site')}</code>
          </small>
        </label>
        {error && <p className="form-error">{error}</p>}
        <div className="modal-actions">
          <button type="button" className="btn btn-ghost" onClick={close}>
            Cancel
          </button>
          <button type="submit" className="btn btn-primary" disabled={!name.trim() || busy}>
            {busy ? 'Creating…' : 'Create project'}
          </button>
        </div>
      </form>
    </Modal>
  );
}
