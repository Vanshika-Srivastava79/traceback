import { useCallback, useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ArrowRight } from 'lucide-react';
import { listIncidents } from '../api/client';
import { useAuth } from '../context/AuthContext';
import type { IncidentResponse } from '../types/api';
import { formatDateTime, formatDuration, formatMetricValue } from '../utils/format';
import { Layout } from '../components/Layout';
import { KindBadge, SeverityBadge, StatusBadge } from '../components/ui/Badge';
import { EmptyState, ErrorState, LoadingState } from '../components/ui/StateBlocks';

interface OverviewData {
  totalCount: number;
  openCount: number;
  closedCount: number;
  criticalCount: number;
  recentSample: IncidentResponse[];
}

export function OverviewPage() {
  const { authHeader, logout } = useAuth();
  const navigate = useNavigate();
  const [data, setData] = useState<OverviewData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    if (!authHeader) return;
    setLoading(true);
    setError(null);
    try {
      const [allRes, openRes, closedRes, criticalRes] = await Promise.all([
        listIncidents(authHeader, { page: 0, size: 100 }, logout),
        listIncidents(authHeader, { status: 'OPEN', page: 0, size: 1 }, logout),
        listIncidents(authHeader, { status: 'CLOSED', page: 0, size: 1 }, logout),
        listIncidents(authHeader, { severity: 'CRITICAL', page: 0, size: 1 }, logout),
      ]);
      setData({
        totalCount: allRes.totalElements,
        openCount: openRes.totalElements,
        closedCount: closedRes.totalElements,
        criticalCount: criticalRes.totalElements,
        recentSample: allRes.items,
      });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load overview.');
    } finally {
      setLoading(false);
    }
  }, [authHeader, logout]);

  useEffect(() => {
    void load();
  }, [load]);

  const serviceBreakdown = countBy(data?.recentSample || [], (i) => i.service);
  const kindBreakdown = countBy(data?.recentSample || [], (i) =>
    i.kind === 'ERROR_RATE' ? 'Error Rate' : 'Latency p95',
  );
  const sampleTotal = data?.recentSample.length ?? 0;

  return (
    <Layout
      title="Overview"
      subtitle="Live summary from TraceBack incident detection"
      onRefresh={() => void load()}
      refreshing={loading}
    >
      {loading && !data ? (
        <div className="panel">
          <LoadingState message="Loading incident overview..." />
        </div>
      ) : error ? (
        <div className="panel">
          <ErrorState message={error} onRetry={() => void load()} />
        </div>
      ) : data ? (
        <>
          <section className="metrics-strip" aria-label="Incident summary metrics">
            <div className="metric-cell">
              <span className="metric-label">Total incidents</span>
              <span className="metric-value">{data.totalCount}</span>
              <span className="metric-hint">All recorded detections</span>
            </div>
            <div className="metric-cell">
              <span className="metric-label">Open incidents</span>
              <span className="metric-value" style={{ color: 'var(--status-open-text)' }}>
                {data.openCount}
              </span>
              <span className="metric-hint">Currently active</span>
            </div>
            <div className="metric-cell">
              <span className="metric-label">Critical severity</span>
              <span className="metric-value">{data.criticalCount}</span>
              <span className="metric-hint">Across all statuses</span>
            </div>
            <div className="metric-cell">
              <span className="metric-label">Resolved incidents</span>
              <span className="metric-value" style={{ color: 'var(--status-closed-text)' }}>
                {data.closedCount}
              </span>
              <span className="metric-hint">Auto-closed after recovery</span>
            </div>
          </section>

          {data.totalCount === 0 ? (
            <div className="panel">
              <EmptyState
                title="No incidents detected yet"
                description="TraceBack is monitoring completed-minute metrics. Incidents appear here when a service breaches baseline thresholds."
              />
            </div>
          ) : (
            <>
              <div className="grid-2">
                <section className="panel">
                  <div className="panel-header">
                    <h2 className="panel-title">Incidents by service</h2>
                    <span className="panel-subtitle">
                      {data.totalCount > sampleTotal
                        ? `Latest ${sampleTotal} of ${data.totalCount}`
                        : `${sampleTotal} total`}
                    </span>
                  </div>
                  <div className="panel-body">
                    <div className="bar-list">
                      {serviceBreakdown.map(([label, count]) => (
                        <div className="bar-row" key={label}>
                          <div className="bar-row-head">
                            <span className="mono">{label}</span>
                            <span>{count}</span>
                          </div>
                          <div className="bar-track">
                            <div
                              className="bar-fill"
                              style={{ width: `${Math.round((count / sampleTotal) * 100)}%` }}
                            />
                          </div>
                        </div>
                      ))}
                    </div>
                  </div>
                </section>

                <section className="panel">
                  <div className="panel-header">
                    <h2 className="panel-title">Incidents by anomaly type</h2>
                    <span className="panel-subtitle">
                      {data.totalCount > sampleTotal
                        ? `Latest ${sampleTotal} of ${data.totalCount}`
                        : `${sampleTotal} total`}
                    </span>
                  </div>
                  <div className="panel-body">
                    <div className="bar-list">
                      {kindBreakdown.map(([label, count]) => (
                        <div className="bar-row" key={label}>
                          <div className="bar-row-head">
                            <span>{label}</span>
                            <span>{count}</span>
                          </div>
                          <div className="bar-track">
                            <div
                              className="bar-fill"
                              style={{
                                width: `${Math.round((count / sampleTotal) * 100)}%`,
                                background: 'var(--text-primary)',
                              }}
                            />
                          </div>
                        </div>
                      ))}
                    </div>
                  </div>
                </section>
              </div>

              <section className="panel">
                <div className="panel-header">
                  <div>
                    <h2 className="panel-title">Recent incidents</h2>
                  </div>
                  <Link
                    to="/incidents"
                    style={{
                      display: 'inline-flex',
                      alignItems: 'center',
                      gap: 4,
                      fontSize: 13,
                      fontWeight: 500,
                      color: 'var(--accent-primary)',
                    }}
                  >
                    <span>View all</span>
                    <ArrowRight size={14} />
                  </Link>
                </div>
                <div className="table-wrap">
                  <table className="data-table">
                    <thead>
                      <tr>
                        <th>Service</th>
                        <th>Type</th>
                        <th>Status</th>
                        <th>Severity</th>
                        <th>Observed</th>
                        <th>Opened</th>
                        <th>Duration</th>
                      </tr>
                    </thead>
                    <tbody>
                      {data.recentSample.slice(0, 8).map((inc) => (
                        <tr
                          key={inc.id}
                          className="clickable-row"
                          onClick={() => navigate(`/incidents/${inc.id}`)}
                        >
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
                          <td>{formatDuration(inc.openedAt, inc.closedAt)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </section>
            </>
          )}
        </>
      ) : null}
    </Layout>
  );
}

function countBy<T>(items: T[], keyFn: (item: T) => string): Array<[string, number]> {
  const counts = new Map<string, number>();
  for (const item of items) {
    const key = keyFn(item);
    counts.set(key, (counts.get(key) ?? 0) + 1);
  }
  return Array.from(counts.entries()).sort((a, b) => b[1] - a[1]);
}
