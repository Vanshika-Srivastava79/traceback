import type { AnomalyKind } from '../types/api';

export function formatShortId(id: string): string {
  return id.length > 8 ? id.slice(0, 8) : id;
}

export function formatDateTime(iso: string | null): string {
  if (!iso) {
    return '—';
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  return new Intl.DateTimeFormat('en-US', {
    month: 'short',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: false,
  }).format(date);
}

export function formatDuration(openedAt: string, closedAt: string | null): string {
  const start = new Date(openedAt).getTime();
  const end = closedAt ? new Date(closedAt).getTime() : Date.now();
  if (Number.isNaN(start) || Number.isNaN(end) || end < start) {
    return '—';
  }
  const totalMinutes = Math.round((end - start) / 60_000);
  if (totalMinutes < 1) {
    return '<1m';
  }
  if (totalMinutes < 60) {
    return `${totalMinutes}m`;
  }
  const hours = Math.floor(totalMinutes / 60);
  const mins = totalMinutes % 60;
  return mins === 0 ? `${hours}h` : `${hours}h ${mins}m`;
}

export function formatMetricValue(kind: AnomalyKind, value: number | null): string {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return 'Unavailable';
  }
  if (kind === 'ERROR_RATE') {
    return `${(value * 100).toFixed(2)}%`;
  }
  return `${value.toFixed(1)} ms`;
}

export function formatKindLabel(kind: AnomalyKind): string {
  return kind === 'ERROR_RATE' ? 'Error Rate' : 'Latency p95';
}
