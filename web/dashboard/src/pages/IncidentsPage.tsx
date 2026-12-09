import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { ChevronLeft, ChevronRight, Search } from 'lucide-react';
import { listIncidents } from '../api/client';
import { useAuth } from '../context/AuthContext';
import type { IncidentSeverity, IncidentStatus, PagedIncidentResponse } from '../types/api';
import { formatDateTime, formatMetricValue, formatShortId } from '../utils/format';
import { Layout } from '../components/Layout';
import { KindBadge, SeverityBadge, StatusBadge } from '../components/ui/Badge';
import { Button } from '../components/ui/Button';
import { EmptyState, ErrorState, LoadingState } from '../components/ui/StateBlocks';

export function IncidentsPage() {
  const { authHeader, logout } = useAuth();
  const navigate = useNavigate();

  const [serviceInput, setServiceInput] = useState('');
  const [appliedService, setAppliedService] = useState('');
  const [status, setStatus] = useState<IncidentStatus | ''>('');
  const [severity, setSeverity] = useState<IncidentSeverity | ''>('');
  const [page, setPage] = useState(0);
  const pageSize = 20;

  const [result, setResult] = useState<PagedIncidentResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    if (!authHeader) return;
    setLoading(true);
    setError(null);
    try {
      const data = await listIncidents(
        authHeader,
        {
          service: appliedService,
          status,
          severity,
          page,
          size: pageSize,
        },
        logout,
      );
      setResult(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load incidents.');
    } finally {
      setLoading(false);
    }
  }, [authHeader, appliedService, status, severity, page, logout]);

  useEffect(() => {
    void load();
  }, [load]);

  function handleSearchSubmit(e: FormEvent) {
    e.preventDefault();
    setPage(0);
    setAppliedService(serviceInput.trim());
  }

  function handleReset() {
    setServiceInput('');
    setAppliedService('');
    setStatus('');
    setSeverity('');
    setPage(0);
  }

  return (
    <Layout
      title="Incidents"
      subtitle="Detected service anomalies ordered by most recent"
      onRefresh={() => void load()}
      refreshing={loading}
    >
      <div className="panel">
        <form className="filter-bar" onSubmit={handleSearchSubmit}>
          <div style={{ position: 'relative', display: 'flex', alignItems: 'center' }}>
            <Search
              size={14}
              style={{ position: 'absolute', left: 10, color: 'var(--text-muted)' }}
              aria-hidden="true"
            />
            <input
              type="text"
              className="input"
              style={{ paddingLeft: 30, width: 200 }}
              placeholder="Filter by service..."
              aria-label="Filter by service"
              value={serviceInput}
              onChange={(e) => setServiceInput(e.target.value)}
            />
          </div>

          <select
            className="select"
            aria-label="Filter by status"
            value={status}
            onChange={(e) => {
              setPage(0);
              setStatus(e.target.value as IncidentStatus | '');
            }}
          >
            <option value="">All statuses</option>
            <option value="OPEN">OPEN</option>
            <option value="CLOSED">CLOSED</option>
          </select>

          <select
            className="select"
            aria-label="Filter by severity"
            value={severity}
            onChange={(e) => {
              setPage(0);
              setSeverity(e.target.value as IncidentSeverity | '');
            }}
          >
            <option value="">All severities</option>
            <option value="CRITICAL">CRITICAL</option>
            <option value="WARNING">WARNING</option>
          </select>

          <Button type="submit" variant="secondary">
            Apply
          </Button>

          {(appliedService || status || severity) && (
            <Button type="button" variant="ghost" onClick={handleReset}>
              Reset
            </Button>
          )}
        </form>

        {loading && !result ? (
          <LoadingState message="Loading incidents..." />
        ) : error ? (
          <ErrorState message={error} onRetry={() => void load()} />
        ) : result && result.items.length === 0 ? (
          <EmptyState
            title="No matching incidents"
            description="Adjust your service, status, or severity filters to view other incidents."
          />
        ) : result ? (
          <>
            <div className="table-wrap">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>ID</th>
                    <th>Service</th>
                    <th>Type</th>
                    <th>Status</th>
                    <th>Severity</th>
                    <th>Observed</th>
                    <th>Opened</th>
                    <th>Resolved</th>
                  </tr>
                </thead>
                <tbody>
                  {result.items.map((inc) => (
                    <tr
                      key={inc.id}
                      className="clickable-row"
                      onClick={() => navigate(`/incidents/${inc.id}`)}
                    >
                      <td className="mono" title={inc.id}>
                        {formatShortId(inc.id)}
                      </td>
                      <td className="mono">{inc.service}</td>
                      <td>
                        <KindBadge kind={inc.kind} />
                      </td>
                      <td>
                        <StatusBadge status={inc.status} />
                      </td>
                      <td>
                        <SeverityBadge severity={inc.severity} />
                      </td>
                      <td className="mono">{formatMetricValue(inc.kind, inc.observedValue)}</td>
                      <td>{formatDateTime(inc.openedAt)}</td>
                      <td>{formatDateTime(inc.closedAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <div className="pagination-bar">
              <span>
                Page {result.page + 1} of {Math.max(1, result.totalPages)} ({result.totalElements}{' '}
                total)
              </span>
              <div style={{ display: 'flex', gap: 8 }}>
                <Button
                  variant="secondary"
                  disabled={result.page <= 0 || loading}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                >
                  <ChevronLeft size={14} />
                  <span>Previous</span>
                </Button>
                <Button
                  variant="secondary"
                  disabled={result.page + 1 >= result.totalPages || loading}
                  onClick={() => setPage((p) => p + 1)}
                >
                  <span>Next</span>
                  <ChevronRight size={14} />
                </Button>
              </div>
            </div>
          </>
        ) : null}
      </div>
    </Layout>
  );
}
