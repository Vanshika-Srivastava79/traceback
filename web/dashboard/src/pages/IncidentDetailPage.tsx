import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { AlertCircle, ArrowLeft, Info, Sparkles } from 'lucide-react';
import { getIncident, investigateIncident } from '../api/client';
import { useAuth } from '../context/AuthContext';
import type { IncidentResponse, InvestigationResponse } from '../types/api';
import {
  formatDateTime,
  formatDuration,
  formatKindLabel,
  formatMetricValue,
} from '../utils/format';
import { Layout } from '../components/Layout';
import {
  ConfidenceBadge,
  KindBadge,
  SeverityBadge,
  StatusBadge,
} from '../components/ui/Badge';
import { Button } from '../components/ui/Button';
import { ErrorState, LoadingState } from '../components/ui/StateBlocks';

export function IncidentDetailPage() {
  const { id } = useParams<{ id: string }>();
  const { authHeader, logout } = useAuth();

  const [incident, setIncident] = useState<IncidentResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [investigation, setInvestigation] = useState<InvestigationResponse | null>(null);
  const [investigating, setInvestigating] = useState(false);
  const [investigationError, setInvestigationError] = useState<string | null>(null);

  const loadIncident = useCallback(async () => {
    if (!authHeader || !id) return;
    setLoading(true);
    setError(null);
    try {
      const data = await getIncident(authHeader, id, logout);
      setIncident(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load incident.');
    } finally {
      setLoading(false);
    }
  }, [authHeader, id, logout]);

  useEffect(() => {
    void loadIncident();
  }, [loadIncident]);

  async function handleInvestigate() {
    if (!authHeader || !id || investigating) return;
    setInvestigating(true);
    setInvestigationError(null);
    try {
      const result = await investigateIncident(authHeader, id, logout);
      setInvestigation(result);
    } catch (err) {
      setInvestigationError(
        err instanceof Error ? err.message : 'Failed to run AI investigation.',
      );
    } finally {
      setInvestigating(false);
    }
  }

  return (
    <Layout
      title={incident ? `Incident ${incident.service}` : 'Incident detail'}
      subtitle={id ? `ID: ${id}` : undefined}
      onRefresh={() => void loadIncident()}
      refreshing={loading}
      actions={
        <Link to="/incidents" className="btn btn-ghost">
          <ArrowLeft size={14} />
          <span>Back to incidents</span>
        </Link>
      }
    >
      {loading && !incident ? (
        <div className="panel">
          <LoadingState message="Loading incident details..." />
        </div>
      ) : error ? (
        <div className="panel">
          <ErrorState message={error} onRetry={() => void loadIncident()} />
        </div>
      ) : incident ? (
        <>
          {/* Section 1: Summary */}
          <section className="panel">
            <div className="panel-header">
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
                <h2 className="panel-title">Incident summary</h2>
                <StatusBadge status={incident.status} />
                <SeverityBadge severity={incident.severity} />
                <KindBadge kind={incident.kind} />
              </div>
              <span className="mono" style={{ color: 'var(--text-muted)' }}>
                {incident.id}
              </span>
            </div>
            <div className="panel-body">
              <div className="kv-grid">
                <div className="kv-item">
                  <span className="kv-label">Service</span>
                  <span className="kv-value mono">{incident.service}</span>
                </div>
                <div className="kv-item">
                  <span className="kv-label">Anomaly type</span>
                  <span className="kv-value">{formatKindLabel(incident.kind)}</span>
                </div>
                <div className="kv-item">
                  <span className="kv-label">Opened at</span>
                  <span className="kv-value">{formatDateTime(incident.openedAt)}</span>
                </div>
                <div className="kv-item">
                  <span className="kv-label">Resolved at</span>
                  <span className="kv-value">{formatDateTime(incident.closedAt)}</span>
                </div>
                <div className="kv-item">
                  <span className="kv-label">Duration</span>
                  <span className="kv-value">
                    {formatDuration(incident.openedAt, incident.closedAt)}
                  </span>
                </div>
              </div>
            </div>
          </section>

          {/* Section 2: Technical Evidence */}
          <section className="panel">
            <div className="panel-header">
              <h2 className="panel-title">Technical metrics</h2>
              <span className="panel-subtitle">Frozen opening baseline vs. observed minute</span>
            </div>
            <div className="panel-body">
              <div className="kv-grid">
                <div className="kv-item">
                  <span className="kv-label">Observed value (opening minute)</span>
                  <span className="kv-value mono">
                    {formatMetricValue(incident.kind, incident.observedValue)}
                  </span>
                </div>
                <div className="kv-item">
                  <span className="kv-label">Baseline mean</span>
                  <span className="kv-value mono">
                    {formatMetricValue(incident.kind, incident.baselineMean)}
                  </span>
                </div>
                <div className="kv-item">
                  <span className="kv-label">Baseline std dev</span>
                  <span className="kv-value mono">
                    {formatMetricValue(incident.kind, incident.baselineStd)}
                  </span>
                </div>
              </div>
            </div>
          </section>

          {/* Section 3: AI Investigation */}
          <section className="panel">
            <div className="panel-header">
              <div>
                <h2 className="panel-title">AI investigation</h2>
                <span className="panel-subtitle">
                  Manual root-cause analysis using redacted incident evidence
                </span>
              </div>
              <Button
                variant="primary"
                onClick={() => void handleInvestigate()}
                loading={investigating}
                disabled={investigating}
              >
                {!investigating && <Sparkles size={14} aria-hidden="true" />}
                <span>{investigation ? 'Refresh investigation' : 'Run AI Investigation'}</span>
              </Button>
            </div>

            <div className="panel-body" style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
              <div className="advisory-banner">
                <Info size={15} aria-hidden="true" />
                <span>
                  Advisory output only. Verify suggested causes and fixes against service logs and
                  metrics before acting.
                </span>
              </div>

              {investigationError && (
                <div className="alert-banner" role="alert">
                  <AlertCircle size={15} aria-hidden="true" />
                  <span>{investigationError}</span>
                </div>
              )}

              {investigating && (
                <LoadingState message="Analyzing redacted logs and metrics with AI service..." />
              )}

              {!investigating && !investigation && !investigationError && (
                <div style={{ color: 'var(--text-secondary)', fontSize: 13.5 }}>
                  Click <strong>Run AI Investigation</strong> to inspect this incident or load a
                  previously cached diagnosis.
                </div>
              )}

              {!investigating && investigation && (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
                    <ConfidenceBadge confidence={investigation.confidence} />
                    {investigation.cached && <span className="badge badge-neutral">CACHED</span>}
                    <span className="badge badge-neutral mono">{investigation.model}</span>
                    <span style={{ fontSize: 12, color: 'var(--text-muted)' }}>
                      Generated {formatDateTime(investigation.createdAt)}
                    </span>
                  </div>

                  {investigation.unsure && (
                    <div className="advisory-banner">
                      <AlertCircle size={15} aria-hidden="true" />
                      <span>
                        The AI model flagged low certainty (<code>unsure=true</code>) based on the
                        available evidence.
                      </span>
                    </div>
                  )}

                  <div>
                    <div className="kv-label">Likely cause</div>
                    <div style={{ fontWeight: 600, fontSize: 15, marginTop: 2 }}>
                      {investigation.cause}
                    </div>
                  </div>

                  <div>
                    <div className="kv-label">Explanation</div>
                    <p style={{ margin: '4px 0 0', color: 'var(--text-primary)' }}>
                      {investigation.explanation}
                    </p>
                  </div>

                  <div>
                    <div className="kv-label">Suggested fix</div>
                    <p style={{ margin: '4px 0 0', color: 'var(--text-primary)' }}>
                      {investigation.fix}
                    </p>
                  </div>

                  <div>
                    <div className="kv-label" style={{ marginBottom: 6 }}>
                      Evidence references ({investigation.evidence.length})
                    </div>
                    {investigation.evidence.length === 0 ? (
                      <div style={{ fontSize: 13, color: 'var(--text-muted)' }}>
                        No specific evidence references cited.
                      </div>
                    ) : (
                      <div className="table-wrap" style={{ border: '1px solid var(--border-subtle)', borderRadius: 'var(--radius-md)' }}>
                        <table className="data-table">
                          <thead>
                            <tr>
                              <th>Type</th>
                              <th>Reference</th>
                              <th>Note</th>
                            </tr>
                          </thead>
                          <tbody>
                            {investigation.evidence.map((ev, idx) => (
                              <tr key={`${ev.ref}-${idx}`}>
                                <td>
                                  <span className="badge badge-neutral">{ev.type}</span>
                                </td>
                                <td className="mono">{ev.ref}</td>
                                <td>{ev.note}</td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                    )}
                  </div>
                </div>
              )}
            </div>
          </section>
        </>
      ) : null}
    </Layout>
  );
}
