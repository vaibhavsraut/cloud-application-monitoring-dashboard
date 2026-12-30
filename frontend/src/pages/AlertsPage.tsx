import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { apiErrorMessage } from '../api/client';
import { alertApi, serviceApi } from '../api/services';
import type { Alert, AlertRule, AlertRuleRequest, MonitoredService, PageResponse, RuleType } from '../api/types';
import { useAuth } from '../auth/AuthContext';
import { PageHeader } from '../components/StatCard';
import { EmptyState, ErrorAlert, Loading, Pagination, SeverityBadge } from '../components/StatusBadge';
import { formatDateTime, formatNumber, relativeTime } from '../utils/format';

const RULE_TYPES: Array<{ value: RuleType; label: string; hint: string; thresholdLabel: string }> = [
  { value: 'LATENCY', label: 'Latency above threshold', hint: 'Fires when a health check response time is above the threshold in milliseconds.', thresholdLabel: 'Threshold (ms)' },
  { value: 'ERROR_RATE', label: 'Error rate above threshold', hint: 'Fires when the percentage of 5xx responses in the window is above the threshold.', thresholdLabel: 'Threshold (percent)' },
  { value: 'SERVICE_DOWN', label: 'Service is down', hint: 'Fires when a health check result is DOWN. Threshold is not used (set 1).', thresholdLabel: 'Threshold (unused)' },
];

const SEVERITIES = ['INFO', 'WARNING', 'CRITICAL'];

function RuleFormModal({
  rule,
  services,
  onClose,
  onSaved,
}: {
  rule: AlertRule | null;
  services: MonitoredService[];
  onClose: () => void;
  onSaved: (message: string) => void;
}) {
  const [form, setForm] = useState<AlertRuleRequest>(() => ({
    name: rule?.name ?? '',
    serviceId: rule?.serviceId ?? null,
    ruleType: rule?.ruleType ?? 'LATENCY',
    thresholdValue: rule?.thresholdValue ?? 500,
    windowMinutes: rule?.windowMinutes ?? 5,
    severity: rule?.severity ?? 'WARNING',
    enabled: rule?.enabled ?? true,
  }));
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const update = <K extends keyof AlertRuleRequest>(key: K, value: AlertRuleRequest[K]) =>
    setForm((current) => ({ ...current, [key]: value }));

  const typeInfo = RULE_TYPES.find((t) => t.value === form.ruleType) ?? RULE_TYPES[0];

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    setError(null);
    setSaving(true);
    try {
      if (rule) {
        await alertApi.updateRule(rule.id, form);
        onSaved(`Rule "${form.name}" updated.`);
      } else {
        await alertApi.createRule(form);
        onSaved(`Rule "${form.name}" created.`);
      }
    } catch (err) {
      setError(apiErrorMessage(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="modal d-block" tabIndex={-1} role="dialog" aria-modal="true" style={{ background: 'rgba(15, 23, 42, 0.5)' }}>
      <form className="modal-dialog modal-dialog-centered modal-dialog-scrollable" onSubmit={handleSubmit} noValidate>
        <div className="modal-content">
          <div className="modal-header">
            <h5 className="modal-title">{rule ? `Edit rule: ${rule.name}` : 'Create alert rule'}</h5>
            <button type="button" className="btn-close" aria-label="Close" onClick={onClose} />
          </div>
          <div className="modal-body">
            {error && <div className="alert alert-danger py-2 small">{error}</div>}
            <div className="mb-3">
              <label className="form-label" htmlFor="rule-name">Rule name</label>
              <input id="rule-name" className="form-control" value={form.name} onChange={(e) => update('name', e.target.value)} required maxLength={120} />
            </div>
            <div className="row g-3">
              <div className="col-md-6">
                <label className="form-label" htmlFor="rule-type">Condition</label>
                <select id="rule-type" className="form-select" value={form.ruleType} onChange={(e) => update('ruleType', e.target.value as RuleType)}>
                  {RULE_TYPES.map((t) => <option key={t.value} value={t.value}>{t.label}</option>)}
                </select>
              </div>
              <div className="col-md-6">
                <label className="form-label" htmlFor="rule-service">Application</label>
                <select id="rule-service" className="form-select" value={form.serviceId ?? ''} onChange={(e) => update('serviceId', e.target.value ? Number(e.target.value) : null)}>
                  <option value="">All applications</option>
                  {services.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
                </select>
              </div>
              <div className="col-md-4">
                <label className="form-label" htmlFor="rule-threshold">{typeInfo.thresholdLabel}</label>
                <input id="rule-threshold" type="number" step="0.01" min={0} className="form-control" value={form.thresholdValue} disabled={form.ruleType === 'SERVICE_DOWN'} onChange={(e) => update('thresholdValue', Number(e.target.value))} />
              </div>
              <div className="col-md-4">
                <label className="form-label" htmlFor="rule-window">Window (minutes)</label>
                <input id="rule-window" type="number" min={1} max={1440} className="form-control" value={form.windowMinutes} onChange={(e) => update('windowMinutes', Number(e.target.value))} />
              </div>
              <div className="col-md-4">
                <label className="form-label" htmlFor="rule-severity">Severity</label>
                <select id="rule-severity" className="form-select" value={form.severity} onChange={(e) => update('severity', e.target.value)}>
                  {SEVERITIES.map((s) => <option key={s} value={s}>{s}</option>)}
                </select>
              </div>
            </div>
            <div className="form-check mt-3">
              <input id="rule-enabled" type="checkbox" className="form-check-input" checked={form.enabled} onChange={(e) => update('enabled', e.target.checked)} />
              <label className="form-check-label" htmlFor="rule-enabled">Enabled</label>
            </div>
            <div className="alert alert-light border small mt-3 mb-0">
              {typeInfo.hint} The window is also used to prevent duplicate open alerts: one rule and application
              produces at most one open alert per window.
            </div>
          </div>
          <div className="modal-footer">
            <button type="button" className="btn btn-outline-secondary" onClick={onClose}>Cancel</button>
            <button type="submit" className="btn btn-primary" disabled={saving}>{saving ? 'Saving…' : rule ? 'Save changes' : 'Create rule'}</button>
          </div>
        </div>
      </form>
    </div>
  );
}

export default function AlertsPage() {
  const { isAdmin } = useAuth();
  const [tab, setTab] = useState<'feed' | 'rules'>('feed');
  const [services, setServices] = useState<MonitoredService[]>([]);
  const [rules, setRules] = useState<AlertRule[]>([]);
  const [feed, setFeed] = useState<PageResponse<Alert> | null>(null);
  const [status, setStatus] = useState<string>('OPEN');
  const [serviceId, setServiceId] = useState<number | undefined>(undefined);
  const [page, setPage] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<number | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<AlertRule | null>(null);

  const loadServices = useCallback(async () => {
    try {
      setServices(await serviceApi.all());
    } catch (err) {
      setError(apiErrorMessage(err));
    }
  }, []);

  const loadFeed = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setFeed(await alertApi.list({ page, size: 10, status: status || undefined, serviceId }));
    } catch (err) {
      setError(apiErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [page, status, serviceId]);

  const loadRules = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setRules(await alertApi.rules());
    } catch (err) {
      setError(apiErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadServices();
  }, [loadServices]);

  useEffect(() => {
    if (tab === 'feed') void loadFeed();
    else void loadRules();
  }, [tab, loadFeed, loadRules]);

  useEffect(() => {
    if (!notice) return undefined;
    const timer = window.setTimeout(() => setNotice(null), 5000);
    return () => window.clearTimeout(timer);
  }, [notice]);

  const acknowledge = async (alert: Alert) => {
    setBusyId(alert.id);
    setError(null);
    try {
      await alertApi.acknowledge(alert.id);
      setNotice(`Alert #${alert.id} acknowledged.`);
      await loadFeed();
    } catch (err) {
      setError(apiErrorMessage(err));
      await loadFeed();
    } finally {
      setBusyId(null);
    }
  };

  const deleteRule = async (rule: AlertRule) => {
    if (!window.confirm(`Delete rule "${rule.name}" and its alerts?`)) return;
    setError(null);
    try {
      await alertApi.deleteRule(rule.id);
      setNotice(`Rule "${rule.name}" deleted.`);
      await loadRules();
    } catch (err) {
      setError(apiErrorMessage(err));
    }
  };

  return (
    <div>
      <PageHeader
        title="Alerts"
        subtitle="Alert feed for threshold rules: latency, error rate and service availability."
        actions={
          tab === 'rules' && isAdmin ? (
            <button type="button" className="btn btn-primary align-self-center" onClick={() => { setEditing(null); setFormOpen(true); }}>+ Create rule</button>
          ) : undefined
        }
      />
      {notice && <div className="alert alert-success py-2">{notice}</div>}
      <ErrorAlert message={error} onRetry={() => { if (tab === 'feed') void loadFeed(); else void loadRules(); }} />

      <ul className="nav nav-tabs mb-3">
        <li className="nav-item">
          <button type="button" className={`nav-link ${tab === 'feed' ? 'active' : ''}`} onClick={() => { setTab('feed'); setPage(0); }}>Alert feed</button>
        </li>
        <li className="nav-item">
          <button type="button" className={`nav-link ${tab === 'rules' ? 'active' : ''}`} onClick={() => setTab('rules')}>Alert rules</button>
        </li>
      </ul>

      {tab === 'feed' ? (
        <>
          <div className="filter-bar mb-3 row g-2 align-items-end">
            <div className="col-sm-6 col-lg-3">
              <label className="form-label small fw-semibold" htmlFor="alert-status">Status</label>
              <select id="alert-status" className="form-select form-select-sm" value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }}>
                <option value="OPEN">Open</option>
                <option value="ACKNOWLEDGED">Acknowledged</option>
                <option value="">All</option>
              </select>
            </div>
            <div className="col-sm-6 col-lg-3">
              <label className="form-label small fw-semibold" htmlFor="alert-service">Application</label>
              <select id="alert-service" className="form-select form-select-sm" value={serviceId ?? ''} onChange={(e) => { setServiceId(e.target.value ? Number(e.target.value) : undefined); setPage(0); }}>
                <option value="">All applications</option>
                {services.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
              </select>
            </div>
            <div className="col-lg-6 small text-secondary text-lg-end">
              {feed ? `${formatNumber(feed.totalElements)} alert${feed.totalElements === 1 ? '' : 's'} in this view` : ''}
            </div>
          </div>

          <div className="card">
            <div className="card-body p-0">
              {loading ? (
                <div className="px-3"><Loading /></div>
              ) : !feed || feed.content.length === 0 ? (
                <EmptyState title="No alerts in this view">
                  Rules fire when the scheduler records a slow or DOWN check, or when metrics show a high error rate.
                </EmptyState>
              ) : (
                <div className="table-responsive">
                  <table className="table mb-0">
                    <thead>
                      <tr>
                        <th>Alert</th>
                        <th>Rule</th>
                        <th>Application</th>
                        <th>Severity</th>
                        <th>Triggered</th>
                        <th>Status</th>
                        <th className="text-end">Action</th>
                      </tr>
                    </thead>
                    <tbody>
                      {feed.content.map((a) => (
                        <tr key={a.id}>
                          <td style={{ maxWidth: 360 }}>
                            <div className="fw-semibold small">{a.message}</div>
                            <div className="small text-secondary mono">#{a.id} · value {formatNumber(a.metricValue, 2)}</div>
                          </td>
                          <td className="small">
                            <div>{a.ruleName}</div>
                            <div className="text-secondary" style={{ fontSize: '0.74rem' }}>{a.ruleType}</div>
                          </td>
                          <td className="small">{a.serviceName ?? 'All applications'}</td>
                          <td><SeverityBadge severity={a.severity} /></td>
                          <td className="small text-nowrap">
                            {relativeTime(a.triggeredAt)}
                            <div className="text-secondary" style={{ fontSize: '0.72rem' }}>{formatDateTime(a.triggeredAt)}</div>
                          </td>
                          <td>
                            <span className={`badge ${a.status === 'OPEN' ? 'text-bg-danger' : 'text-bg-secondary'}`}>{a.status}</span>
                            {a.acknowledgedBy && (
                              <div className="small text-secondary mt-1">
                                by {a.acknowledgedBy} · {formatDateTime(a.acknowledgedAt)}
                              </div>
                            )}
                          </td>
                          <td className="text-end">
                            {a.status === 'OPEN' && isAdmin ? (
                              <button type="button" className="btn btn-sm btn-outline-success" disabled={busyId === a.id} onClick={() => void acknowledge(a)}>
                                {busyId === a.id ? 'Saving…' : 'Acknowledge'}
                              </button>
                            ) : a.status === 'OPEN' ? (
                              <span className="small text-secondary">Admin only</span>
                            ) : (
                              <span className="small text-secondary">—</span>
                            )}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          </div>
          {feed && <Pagination page={feed.page} totalPages={feed.totalPages} totalElements={feed.totalElements} onPageChange={setPage} />}
        </>
      ) : (
        <div className="card">
          <div className="card-body p-0">
            {loading ? (
              <div className="px-3"><Loading /></div>
            ) : rules.length === 0 ? (
              <EmptyState title="No alert rules yet" />
            ) : (
              <div className="table-responsive">
                <table className="table mb-0">
                  <thead>
                    <tr>
                      <th>Rule</th>
                      <th>Condition</th>
                      <th>Application</th>
                      <th className="text-end">Threshold</th>
                      <th className="text-end">Window</th>
                      <th>Severity</th>
                      <th>Enabled</th>
                      {isAdmin && <th className="text-end">Actions</th>}
                    </tr>
                  </thead>
                  <tbody>
                    {rules.map((r) => (
                      <tr key={r.id}>
                        <td className="fw-semibold">{r.name}</td>
                        <td className="small">{RULE_TYPES.find((t) => t.value === r.ruleType)?.label ?? r.ruleType}</td>
                        <td className="small">{r.serviceName ?? 'All applications'}</td>
                        <td className="text-end mono">
                          {r.ruleType === 'SERVICE_DOWN' ? '—' : r.ruleType === 'LATENCY' ? `${formatNumber(r.thresholdValue, 0)} ms` : `${formatNumber(r.thresholdValue, 2)}%`}
                        </td>
                        <td className="text-end small">{r.windowMinutes} min</td>
                        <td><SeverityBadge severity={r.severity} /></td>
                        <td>{r.enabled ? <span className="badge text-bg-success">Yes</span> : <span className="badge text-bg-secondary">No</span>}</td>
                        {isAdmin && (
                          <td className="text-end">
                            <div className="btn-group btn-group-sm">
                              <button type="button" className="btn btn-outline-secondary" onClick={() => { setEditing(r); setFormOpen(true); }}>Edit</button>
                              <button type="button" className="btn btn-outline-danger" onClick={() => void deleteRule(r)}>Delete</button>
                            </div>
                          </td>
                        )}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      )}

      {formOpen && (
        <RuleFormModal
          rule={editing}
          services={services}
          onClose={() => setFormOpen(false)}
          onSaved={(message) => {
            setFormOpen(false);
            setNotice(message);
            void loadRules();
          }}
        />
      )}
    </div>
  );
}
