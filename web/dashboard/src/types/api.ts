export type AnomalyKind = 'ERROR_RATE' | 'LATENCY_P95';
export type IncidentStatus = 'OPEN' | 'CLOSED';
export type IncidentSeverity = 'WARNING' | 'CRITICAL';
export type ConfidenceLevel = 'HIGH' | 'MEDIUM' | 'LOW';

export interface IncidentResponse {
  id: string;
  service: string;
  kind: AnomalyKind;
  status: IncidentStatus;
  severity: IncidentSeverity;
  openedAt: string;
  closedAt: string | null;
  baselineMean: number;
  baselineStd: number;
  observedValue: number | null;
}

export interface PagedIncidentResponse {
  items: IncidentResponse[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface EvidenceRef {
  type: string;
  ref: string;
  note: string;
}

export interface InvestigationResponse {
  id: string;
  incidentId: string;
  createdAt: string;
  cause: string;
  explanation: string;
  evidence: EvidenceRef[];
  fix: string;
  confidence: ConfidenceLevel;
  unsure: boolean;
  model: string;
  cached: boolean;
}

export interface ApiErrorResponse {
  status: number;
  error: string;
  message: string;
  details: string[];
  timestamp: string;
}

export interface IncidentFilters {
  service?: string;
  status?: IncidentStatus | '';
  severity?: IncidentSeverity | '';
  page?: number;
  size?: number;
}
