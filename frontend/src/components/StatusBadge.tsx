import type { DeploymentStatus } from '../types';

const LABELS: Record<DeploymentStatus, string> = {
  QUEUED: 'Queued',
  EXTRACTING: 'Extracting',
  UPLOADING: 'Uploading',
  READY: 'Ready',
  FAILED: 'Error',
};

const TONE: Record<DeploymentStatus, string> = {
  QUEUED: 'pending',
  EXTRACTING: 'building',
  UPLOADING: 'building',
  READY: 'ready',
  FAILED: 'error',
};

export function StatusBadge({ status }: { status: DeploymentStatus }) {
  return (
    <span className={`status status-${TONE[status]}`}>
      <span className="dot" />
      {LABELS[status]}
    </span>
  );
}

export function StatusDot({ status }: { status: DeploymentStatus | null }) {
  return <span className={`dot status-${status ? TONE[status] : 'none'}`} />;
}
