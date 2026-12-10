import type { Deployment, DeploymentLogs, Project, SystemInfo } from './types';

export class ApiError extends Error {
  readonly status: number;

  constructor(message: string, status: number) {
    super(message);
    this.status = status;
  }
}

const OFFLINE = 'Cannot reach the server. Is the backend running on port 8080?';

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' };
  if (typeof init.body === 'string') headers['Content-Type'] = 'application/json';

  let res: Response;
  try {
    res = await fetch(`/api${path}`, { ...init, headers: { ...headers, ...(init.headers as Record<string, string>) } });
  } catch {
    throw new ApiError(OFFLINE, 0);
  }
  if (!res.ok) throw new ApiError(await errorMessage(res), res.status);
  if (res.status === 204) return undefined as T;
  return (await res.json()) as T;
}

async function errorMessage(res: Response): Promise<string> {
  const text = await res.text().catch(() => '');
  try {
    const body = JSON.parse(text) as { detail?: string; title?: string };
    return body.detail || body.title || `Request failed (${res.status})`;
  } catch {
    // The Vite proxy answers 5xx with a non-JSON body when the backend is down.
    return res.status >= 500 ? OFFLINE : `Request failed (${res.status})`;
  }
}

/** Uses XHR instead of fetch so we can report upload progress. */
function upload(projectId: string, archive: Blob, fileName: string, message: string,
                onProgress?: (fraction: number) => void): Promise<Deployment> {
  return new Promise((resolve, reject) => {
    const form = new FormData();
    form.append('file', archive, fileName);
    if (message.trim()) form.append('message', message.trim());

    const xhr = new XMLHttpRequest();
    xhr.open('POST', `/api/projects/${projectId}/deployments`);
    xhr.setRequestHeader('Accept', 'application/json');
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable) onProgress?.(e.loaded / e.total);
    };
    xhr.onload = () => {
      let body: unknown = null;
      try {
        body = JSON.parse(xhr.responseText);
      } catch {
        /* non-JSON response */
      }
      if (xhr.status >= 200 && xhr.status < 300) {
        resolve(body as Deployment);
      } else {
        const detail = (body as { detail?: string } | null)?.detail;
        reject(new ApiError(detail ?? (xhr.status >= 500 ? OFFLINE : `Upload failed (${xhr.status})`), xhr.status));
      }
    };
    xhr.onerror = () => reject(new ApiError(OFFLINE, 0));
    xhr.send(form);
  });
}

export const api = {
  system: () => request<SystemInfo>('/system'),

  listProjects: () => request<Project[]>('/projects'),
  getProject: (id: string) => request<Project>(`/projects/${id}`),
  createProject: (name: string, slug?: string) =>
    request<Project>('/projects', { method: 'POST', body: JSON.stringify({ name, slug: slug || null }) }),
  renameProject: (id: string, name: string) =>
    request<Project>(`/projects/${id}`, { method: 'PATCH', body: JSON.stringify({ name }) }),
  deleteProject: (id: string) => request<void>(`/projects/${id}`, { method: 'DELETE' }),

  listDeployments: (projectId: string) => request<Deployment[]>(`/projects/${projectId}/deployments`),
  getLogs: (deploymentId: string) => request<DeploymentLogs>(`/deployments/${deploymentId}/logs`),
  promote: (projectId: string, deploymentId: string) =>
    request<Project>(`/projects/${projectId}/deployments/${deploymentId}/promote`, { method: 'POST' }),
  deleteDeployment: (deploymentId: string) => request<void>(`/deployments/${deploymentId}`, { method: 'DELETE' }),

  deploy: upload,
};

export const errorText = (e: unknown) => (e instanceof Error ? e.message : 'Something went wrong');
