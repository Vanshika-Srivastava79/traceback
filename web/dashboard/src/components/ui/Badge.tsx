import type {
  AnomalyKind,
  ConfidenceLevel,
  IncidentSeverity,
  IncidentStatus,
} from '../../types/api';
import { formatKindLabel } from '../../utils/format';

export function StatusBadge({ status }: { status: IncidentStatus }) {
  return (
    <span className={`badge ${status === 'OPEN' ? 'badge-open' : 'badge-closed'}`}>
      {status}
    </span>
  );
}

export function SeverityBadge({ severity }: { severity: IncidentSeverity }) {
  return (
    <span className={`badge ${severity === 'CRITICAL' ? 'badge-critical' : 'badge-warning'}`}>
      {severity}
    </span>
  );
}

export function KindBadge({ kind }: { kind: AnomalyKind }) {
  return <span className="badge badge-neutral">{formatKindLabel(kind)}</span>;
}

export function ConfidenceBadge({ confidence }: { confidence: ConfidenceLevel }) {
  const cls =
    confidence === 'HIGH'
      ? 'badge-closed'
      : confidence === 'MEDIUM'
        ? 'badge-warning'
        : 'badge-open';
  return <span className={`badge ${cls}`}>{confidence} CONFIDENCE</span>;
}
