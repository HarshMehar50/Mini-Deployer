import { useRef, useState, type DragEvent } from 'react';
import { FileArchive, FolderUp, UploadCloud, X } from 'lucide-react';
import { api, errorText } from '../api';
import {
  filesFromDrop,
  filesFromFolderInput,
  prepareArchive,
  type PickedFile,
  type PreparedArchive,
} from '../lib/archive';
import { formatBytes } from '../lib/format';
import type { Deployment } from '../types';
import { useToast } from './Toast';

type Phase = { kind: 'idle' } | { kind: 'preparing' } | { kind: 'ready'; archive: PreparedArchive } | { kind: 'uploading'; progress: number };

export function DeployDropzone({ projectId, onDeployed }: { projectId: string; onDeployed: (d: Deployment) => void }) {
  const toast = useToast();
  const [phase, setPhase] = useState<Phase>({ kind: 'idle' });
  const [dragging, setDragging] = useState(false);
  const [message, setMessage] = useState('');
  const [live, setLive] = useState(true);
  const zipInput = useRef<HTMLInputElement>(null);
  const folderInput = useRef<HTMLInputElement>(null);
  const dragDepth = useRef(0);

  const accept = async (files: PickedFile[]) => {
    if (files.length === 0) return;
    setPhase({ kind: 'preparing' });
    try {
      setPhase({ kind: 'ready', archive: await prepareArchive(files) });
    } catch (err) {
      setPhase({ kind: 'idle' });
      toast.error(errorText(err));
    }
  };

  const onDrop = async (e: DragEvent) => {
    e.preventDefault();
    dragDepth.current = 0;
    setDragging(false);
    if (phase.kind === 'uploading') return;
    await accept(await filesFromDrop(e.dataTransfer.items));
  };

  const deploy = async () => {
    if (phase.kind !== 'ready') return;
    const { archive } = phase;
    setPhase({ kind: 'uploading', progress: 0 });
    try {
      const d = await api.deploy(projectId, archive.blob, archive.name, message, live, (p) =>
        setPhase({ kind: 'uploading', progress: p }),
      );
      setPhase({ kind: 'idle' });
      setMessage('');
      setLive(true);
      onDeployed(d);
    } catch (err) {
      setPhase({ kind: 'ready', archive });
      toast.error(errorText(err));
    }
  };

  if (phase.kind === 'ready' || phase.kind === 'uploading') {
    const archive = phase.kind === 'ready' ? phase.archive : null;
    return (
      <div className="card deploy-ready">
        <div className="deploy-file">
          <div className="file-icon">
            <FileArchive size={18} />
          </div>
          <div className="grow">
            <div className="strong">{archive?.name ?? 'Uploading…'}</div>
            {archive && (
              <div className="muted small">
                {formatBytes(archive.blob.size)}
                {archive.fileCount != null && ` · ${archive.fileCount} files zipped in your browser`}
              </div>
            )}
          </div>
          {phase.kind === 'ready' && (
            <button className="icon-btn" aria-label="Remove file" onClick={() => setPhase({ kind: 'idle' })}>
              <X size={16} />
            </button>
          )}
        </div>

        {phase.kind === 'uploading' ? (
          <div className="progress-wrap">
            <div className="progress">
              <div className="progress-bar" style={{ width: `${Math.round(phase.progress * 100)}%` }} />
            </div>
            <span className="muted small mono">{Math.round(phase.progress * 100)}%</span>
          </div>
        ) : (
          <>
            <div className="deploy-actions">
              <input
                className="grow"
                value={message}
                maxLength={200}
                placeholder="Describe this deployment (optional)"
                onChange={(e) => setMessage(e.target.value)}
                onKeyDown={(e) => e.key === 'Enter' && void deploy()}
              />
              <button className="btn btn-primary" onClick={() => void deploy()}>
                <UploadCloud size={16} /> {live ? 'Deploy' : 'Deploy preview'}
              </button>
            </div>
            <label className="checkbox small">
              <input type="checkbox" checked={live} onChange={(e) => setLive(e.target.checked)} />
              <span>
                Go live when ready
                {!live && <span className="muted"> · you'll get a preview link and can promote it later</span>}
              </span>
            </label>
          </>
        )}
      </div>
    );
  }

  return (
    <div
      className={`dropzone ${dragging ? 'dropzone-active' : ''}`}
      onDragEnter={(e) => {
        e.preventDefault();
        dragDepth.current++;
        setDragging(true);
      }}
      onDragOver={(e) => e.preventDefault()}
      onDragLeave={() => {
        dragDepth.current--;
        if (dragDepth.current <= 0) setDragging(false);
      }}
      onDrop={(e) => void onDrop(e)}
    >
      <div className="dropzone-icon">
        <UploadCloud size={22} />
      </div>
      {phase.kind === 'preparing' ? (
        <p className="strong">Preparing files…</p>
      ) : (
        <>
          <p className="strong">Drop your build folder or a .zip here</p>
          <p className="muted small">
            Run <code>npm run build</code> and drop the <code>dist/</code> or <code>build/</code> folder. It must contain an{' '}
            <code>index.html</code>.
          </p>
          <div className="row gap-sm">
            <button className="btn btn-secondary btn-sm" onClick={() => folderInput.current?.click()}>
              <FolderUp size={14} /> Choose folder
            </button>
            <button className="btn btn-secondary btn-sm" onClick={() => zipInput.current?.click()}>
              <FileArchive size={14} /> Choose .zip
            </button>
          </div>
        </>
      )}
      <input
        ref={zipInput}
        type="file"
        accept=".zip,application/zip"
        hidden
        onChange={(e) => {
          const f = e.target.files?.[0];
          e.target.value = '';
          if (f) void accept([{ path: f.name, file: f }]);
        }}
      />
      <input
        ref={(el) => {
          folderInput.current = el;
          el?.setAttribute('webkitdirectory', '');
        }}
        type="file"
        multiple
        hidden
        onChange={(e) => {
          const list = e.target.files;
          if (list) void accept(filesFromFolderInput(list));
          e.target.value = '';
        }}
      />
    </div>
  );
}
