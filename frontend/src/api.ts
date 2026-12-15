import type { ApiToken, AuthStatus, Deployment, DeploymentLogs, Project, SystemInfo, User } from './types';

export class ApiError extends Error {
  readonly status: number;

  constructor(message: string, status: number) {
    super(message);
    this.status = status;
  }
}

const OFFLINE = 'Cannot reach the server. Is the backend running on port 8085?';

const UNAUTHORIZED = 'minis3:unauthorized';

/** Runs `callback` whenever a request is refused because the session is gone. Returns an unsubscribe function. */
export function onUnauthorized(callback: () => void): () => void {
  window.addEventListener(UNAUTHORIZED, callback);
  return () => window.removeEventListener(UNAUTHORIZED, callback);
}

/** A 401 from /auth/* is just a wrong password, not a lost session. */
function checkSession(path: string, status: number) {
  if (status === 401 && !path.startsWith('/auth/')) window.dispatchEvent(new Event(UNAUTHORIZED));
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' };
  if (typeof init.body === 'string') headers['Content-Type'] = 'application/json';

  let res: Response;
  try {
    res = await fetch(`/api${path}`, { ...init, headers: { ...headers, ...(init.headers as Record<string, string>) } });
  } catch {
    throw new ApiError(OFFLINE, 0);
  }
  checkSession(path, res.status);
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
function upload(projectId: string, archive: Blob, fileName: string, message: string, live: boolean,
                onProgress?: (fraction: number) => void): Promise<Deployment> {
  return new Promise((resolve, reject) => {
    const form = new FormData();
    form.append('file', archive, fileName);
    if (message.trim()) form.append('message', message.trim());
    form.append('live', String(live));

    const xhr = new XMLHttpRequest();
    xhr.open('POST', `/api/projects/${projectId}/deployments`);
    xhr.setRequestHeader('Accept', 'application/json');
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable) onProgress?.(e.loaded / e.total);
    };
    xhr.onload = () => {
      checkSession('/projects', xhr.status);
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
  authStatus: () => request<AuthStatus>('/auth/status'),
  login: (username: string, password: string) =>
    request<User>('/auth/login', { method: 'POST', body: JSON.stringify({ username, password }) }),
  register: (username: string, password: string) =>
    request<User>('/auth/register', { method: 'POST', body: JSON.stringify({ username, password }) }),
  logout: () => request<void>('/auth/logout', { method: 'POST' }),

  listTokens: () => request<ApiToken[]>('/tokens'),
  createToken: (name: string, expiresInDays: number | null) =>
    request<{ token: ApiToken; secret: string }>('/tokens', {
      method: 'POST',
      body: JSON.stringify({ name, expiresInDays }),
    }),
  revokeToken: (id: string) => request<void>(`/tokens/${id}`, { method: 'DELETE' }),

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
