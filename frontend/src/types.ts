// Mirrors the backend DTOs in web/dto/Dtos.java

export type DeploymentStatus = 'QUEUED' | 'EXTRACTING' | 'UPLOADING' | 'READY' | 'FAILED';

export interface Deployment {
  id: string;
  projectId: string;
  status: DeploymentStatus;
  active: boolean;
  /** Deployed without going live, and not promoted since. */
  previewOnly: boolean;
  sourceName: string | null;
  message: string | null;
  fileCount: number;
  totalBytes: number;
  errorMessage: string | null;
  previewUrl: string | null;
  s3WebsiteUrl: string | null;
  createdAt: string;
  finishedAt: string | null;
  durationMs: number | null;
}

export interface Project {
  id: string;
  name: string;
  slug: string;
  url: string;
  pathUrl: string;
  activeDeploymentId: string | null;
  latestDeployment: Deployment | null;
  deploymentCount: number;
  createdAt: string;
  updatedAt: string;
}

export interface DeploymentLogs {
  id: string;
  status: DeploymentStatus;
  logs: string;
}

export interface User {
  id: string;
  username: string;
}

export interface AuthStatus {
  user: User | null;
  firstRun: boolean;
  registrationOpen: boolean;
}

export interface ApiToken {
  id: string;
  name: string;
  hint: string;
  createdAt: string;
  expiresAt: string | null;
  lastUsedAt: string | null;
}

export interface SystemInfo {
  bucket: string;
  region: string;
  endpoint: string;
  storageReachable: boolean;
  baseDomain: string;
  appOrigin: string;
  websiteHosting: boolean;
  projectCount: number;
}

export const isInProgress = (status: DeploymentStatus) => status !== 'READY' && status !== 'FAILED';
