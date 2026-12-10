import { useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router';
import { api, errorText } from '../api';
import type { Project } from '../types';
import { Modal } from './Modal';
import { useToast } from './Toast';

export function ProjectSettings({ project, onUpdated }: { project: Project; onUpdated: (p: Project) => void }) {
  const toast = useToast();
  const navigate = useNavigate();
  const [name, setName] = useState(project.name);
  const [saving, setSaving] = useState(false);
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [confirmText, setConfirmText] = useState('');
  const [deleting, setDeleting] = useState(false);

  const save = async (e: FormEvent) => {
    e.preventDefault();
    setSaving(true);
    try {
      onUpdated(await api.renameProject(project.id, name.trim()));
      toast.success('Project renamed');
    } catch (err) {
      toast.error(errorText(err));
    } finally {
      setSaving(false);
    }
  };

  const remove = async () => {
    setDeleting(true);
    try {
      await api.deleteProject(project.id);
      toast.success(`Deleted ${project.name}`);
      navigate('/');
    } catch (err) {
      toast.error(errorText(err));
      setDeleting(false);
    }
  };

  return (
    <div className="stack-lg">
      <form className="card settings-card" onSubmit={save}>
        <div className="settings-body">
          <h3>Project name</h3>
          <p className="muted small">Shown on the dashboard. The URL ({project.slug}) does not change.</p>
          <input value={name} maxLength={100} onChange={(e) => setName(e.target.value)} />
        </div>
        <div className="settings-foot">
          <button className="btn btn-primary btn-sm" disabled={saving || !name.trim() || name.trim() === project.name}>
            {saving ? 'Saving…' : 'Save'}
          </button>
        </div>
      </form>

      <div className="card settings-card danger">
        <div className="settings-body">
          <h3>Delete project</h3>
          <p className="muted small">
            Permanently deletes this project, all {project.deploymentCount} deployments and every file in S3. This cannot be
            undone.
          </p>
        </div>
        <div className="settings-foot">
          <button className="btn btn-danger btn-sm" onClick={() => setConfirmOpen(true)}>
            Delete project
          </button>
        </div>
      </div>

      <Modal
        open={confirmOpen}
        onClose={() => {
          setConfirmOpen(false);
          setConfirmText('');
        }}
        title="Delete project"
        description={
          <>
            Type <code>{project.slug}</code> to confirm.
          </>
        }
      >
        <div className="stack">
          <input autoFocus value={confirmText} onChange={(e) => setConfirmText(e.target.value)} placeholder={project.slug} />
          <div className="modal-actions">
            <button className="btn btn-ghost" onClick={() => setConfirmOpen(false)}>
              Cancel
            </button>
            <button className="btn btn-danger" disabled={confirmText !== project.slug || deleting} onClick={() => void remove()}>
              {deleting ? 'Deleting…' : 'Delete forever'}
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
}
