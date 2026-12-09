import type {
  ApiErrorResponse,
  IncidentFilters,
  IncidentResponse,
  InvestigationResponse,
  PagedIncidentResponse,
} from '../types/api';

const BASE_URL = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/$/, '');

export class ApiError extends Error {
  readonly status: number;
  readonly details: string[];

  constructor(status: number, message: string, details: string[] = []) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.details = details;
  }
}

export function encodeBasicAuth(username: string, password: string): string {
  const bytes = new TextEncoder().encode(`${username}:${password}`);
  let binary = '';
  for (const byte of bytes) {
    binary += String.fromCharCode(byte);
  }
  return `Basic ${btoa(binary)}`;
}

async function requestJson<T>(
  path: string,
  authHeader: string,
  init: RequestInit = {},
  onUnauthorized?: () => void,
): Promise<T> {
  let response: Response;
  try {
    response = await fetch(`${BASE_URL}${path}`, {
      ...init,
      headers: {
        Accept: 'application/json',
        Authorization: authHeader,
        ...(init.headers || {}),
      },
    });
  } catch {
    throw new ApiError(0, 'Unable to reach TraceBack API. Check that the backend is running.');
  }

  if (response.status === 401) {
    onUnauthorized?.();
    throw new ApiError(401, 'Invalid username or password.');
  }

  if (!response.ok) {
    let message = `Request failed with HTTP ${response.status}`;
    let details: string[] = [];
    try {
      const errBody = (await response.json()) as Partial<ApiErrorResponse>;
      if (errBody.message) {
        message = errBody.message;
      }
      if (Array.isArray(errBody.details)) {
        details = errBody.details;
      }
    } catch {
      // Ignore non-JSON error payloads
    }
    throw new ApiError(response.status, message, details);
  }

  return (await response.json()) as T;
}

export async function verifyCredentials(username: string, password: string): Promise<string> {
  const authHeader = encodeBasicAuth(username, password);
  await requestJson<PagedIncidentResponse>('/api/v1/incidents?page=0&size=1', authHeader);
  return authHeader;
}

export async function listIncidents(
  authHeader: string,
  filters: IncidentFilters = {},
  onUnauthorized?: () => void,
): Promise<PagedIncidentResponse> {
  const params = new URLSearchParams();
  if (filters.service && filters.service.trim()) {
    params.set('service', filters.service.trim());
  }
  if (filters.status) {
    params.set('status', filters.status);
  }
  if (filters.severity) {
    params.set('severity', filters.severity);
  }
  params.set('page', String(filters.page ?? 0));
  params.set('size', String(filters.size ?? 20));

  return requestJson<PagedIncidentResponse>(
    `/api/v1/incidents?${params.toString()}`,
    authHeader,
    { method: 'GET' },
    onUnauthorized,
  );
}

export async function getIncident(
  authHeader: string,
  id: string,
  onUnauthorized?: () => void,
): Promise<IncidentResponse> {
  return requestJson<IncidentResponse>(
    `/api/v1/incidents/${encodeURIComponent(id)}`,
    authHeader,
    { method: 'GET' },
    onUnauthorized,
  );
}

export async function investigateIncident(
  authHeader: string,
  id: string,
  onUnauthorized?: () => void,
): Promise<InvestigationResponse> {
  return requestJson<InvestigationResponse>(
    `/api/v1/incidents/${encodeURIComponent(id)}/investigate`,
    authHeader,
    { method: 'POST' },
    onUnauthorized,
  );
}
