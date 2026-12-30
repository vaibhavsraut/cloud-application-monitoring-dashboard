import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { apiErrorMessage } from '../api/client';
import { serviceApi } from '../api/services';
import type { CheckResult, MonitoredService, PageResponse, ServiceRequest } from '../api/types';
import { useAuth } from '../auth/AuthContext';
import { PageHeader } from '../components/StatCard';
import { EmptyState, ErrorAlert, Loading, Pagination, StatusBadge } from '../components/StatusBadge';
import { formatDateTime, formatMs, relativeTime } from '../utils/format';

const EMPTY_FORM: ServiceRequest = {
  name: '',
  baseUrl: '',
  healthPath: '/health',
  checkIntervalSeconds: 60,
  slowThresholdMs: 1000,
  expectedStatus: 200,
  enabled: true,
};

function ServiceFormModal({
  service,
  onClose,
  onSaved,
}: {
  service: MonitoredService | null;
  onClose: () => void;
  onSaved: (message: string) => void;
}) {
  const [form, setForm] = useState<ServiceRequest>(() =>
    service
      ? {
          name: service.name,
          baseUrl: service.baseUrl,
          healthPath: service.healthPath,
          checkIntervalSeconds: service.checkIntervalSeconds,
          slowThresholdMs: service.slowThresholdMs,
          expectedStatus: service.expectedStatus,
          enabled: service.enabled,
        }
      : EMPTY_FORM,
  );
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const update = <K extends keyof ServiceRequest>(key: K, value: ServiceRequest[K]) =>
    setForm((current) => ({ ...current, [key]: value }));

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    setError(null);
    setSaving(true);
    try {
      if (service) {
        await serviceApi.update(service.id, form);
        onSaved(`Application "${form.name}" updated.`);
      } else {
        await serviceApi.create(form);
        onSaved(`Application "${form.name}" registered. The scheduler will check it on its interval.`);
      }
    } catch (err) {
      setError(apiErrorMessage(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="modal d-block" tabIndex={-1} role="dialog" aria-modal="true" style={{ background: 'rgba(15, 23, 42, 0.5)' }}>
      <div className="modal-dialog modal-lg modal-dialog-centered modal-dialog-scrollable">
        <form className="modal-content" onSubmit={handleSubmit} noValidate>
          <div className="modal-header">
            <h5 className="modal-title">{service ? `Edit ${service.name}` : 'Register application'}</h5>
            <button type="button" className="btn-close" aria-label="Close" onClick={onClose} />
          </div>
          <div className="modal-body">
            {error && <div className="alert alert-danger py-2 small">{error}</div>}
            <div className="row g-3">
              <div className="col-md-6">
                <label className="form-label" htmlFor="svc-name">Name</label>
                <input id="svc-name" className="form-control" value={form.name} onChange={(e) => update('name', e.target.value)} required maxLength={100} />
              </div>
              <div className="col-md-6">
                <label className="form-label" htmlFor="svc-url">Base URL</label>
                <input id="svc-url" className="form-control" placeholder="http://localhost:8080" value={form.baseUrl} onChange={(e) => update('baseUrl', e.target.value)} required />
              </div>
              <div className="col-md-6">
                <label className="form-label" htmlFor="svc-path">Health path</label>
                <input id="svc-path" className="form-control" placeholder="/health" value={form.healthPath} onChange={(e) => update('healthPath', e.target.value)} required />
              </div>
              <div className="col-md-6">
                <label className="form-label" htmlFor="svc-expected">Expected HTTP status</label>
                <input id="svc-expected" type="number" className="form-control" min={100} max={599} value={form.expectedStatus} onChange={(e) => update('expectedStatus', Number(e.target.value))} />
              </div>
              <div className="col-md-4">
                <label className="form-label" htmlFor="svc-interval">Check interval (seconds)</label>
                <input id="svc-interval" type="number" className="form-control" min={10} max={86400} value={form.checkIntervalSeconds} onChange={(e) => update('checkIntervalSeconds', Number(e.target.value))} />
              </div>
              <div className="col-md-4">
                <label className="form-label" htmlFor="svc-slow">Slow threshold (ms)</label>
                <input id="svc-slow" type="number" className="form-control" min={50} max={60000} value={form.slowThresholdMs} onChange={(e) => update('slowThresholdMs', Number(e.target.value))} />
              </div>
              <div className="col-md-4 d-flex align-items-end">
                <div className="form-check mb-2">
                  <input id="svc-enabled" type="checkbox" className="form-check-input" checked={form.enabled} onChange={(e) => update('enabled', e.target.checked)} />
                  <label className="form-check-label" htmlFor="svc-enabled">Enabled (scheduler polls it)</label>
                </div>
              </div>
            </div>
            <div className="alert alert-light border small mt-3 mb-0">
              The health checker calls <span className="mono">baseUrl + healthPath</span>. A 2xx response equal to the expected status
              is <strong>UP</strong>; a response slower than the slow threshold is <strong>SLOW</strong>; any other result is <strong>DOWN</strong>.
            </div>
          </div>
          <div className="modal-footer">
            <button type="button" className="btn btn-outline-secondary" onClick={onClose}>Cancel</button>
            <button type="submit" className="btn btn-primary" disabled={saving}>{saving ? 'Saving…' : service ? 'Save changes' : 'Register application'}</button>
          </div>
        </form>
      </div>
    </div>
  );
}

function HistoryModal({ service, onClose }: { service: MonitoredService; onClose: () => void }) {
  const [page, setPage] = useState(0);
  const [data, setData] = useState<PageResponse<CheckResult> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let active = true;
    setLoading(true);
    serviceApi
      .checks(service.id, { page, size: 10 })
      .then((result) => {
        if (active) {
          setData(result);
          setError(null);
        }
      })
      .catch((err) => active && setError(apiErrorMessage(err)))
      .finally(() => active && setLoading(false));
    return () => {
      active = false;
    };
  }, [service.id, page]);

  return (
    <div className="modal d-block" tabIndex={-1} role="dialog" aria-modal="true" style={{ background: 'rgba(15, 23, 42, 0.5)' }}>
      <div className="modal-dialog modal-xl modal-dialog-centered modal-dialog-scrollable">
        <div className="modal-content">
          <div className="modal-header">
            <div>
              <h5 className="modal-title">Health check history — {service.name}</h5>
              <div className="small text-secondary mono">{service.baseUrl}{service.healthPath}</div>
            </div>
            <button type="button" className="btn-close" aria-label="Close" onClick={onClose} />
          </div>
          <div className="modal-body">
            <ErrorAlert message={error} />
            {loading ? (
              <Loading />
            ) : data && data.content.length === 0 ? (
              <EmptyState title="No checks recorded yet">Use “Check now” to run the first health check.</EmptyState>
            ) : (
              data && (
                <>
                  <div className="table-responsive">
                    <table className="table table-sm">
                      <thead>
                        <tr>
                          <th>Checked at</th>
                          <th>Status</th>
                          <th>HTTP</th>
                          <th className="text-end">Response time</th>
                          <th>Detail</th>
                        </tr>
                      </thead>
                      <tbody>
                        {data.content.map((c) => (
                          <tr key={c.id}>
                            <td className="small text-nowrap">{formatDateTime(c.checkedAt)}</td>
                            <td><StatusBadge status={c.status} /></td>
                            <td className="mono">{c.statusCode ?? '—'}</td>
                            <td className="text-end mono">{formatMs(c.responseTimeMs)}</td>
                            <td className="small text-secondary">{c.errorMessage ?? '—'}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                  <Pagination page={data.page} totalPages={data.totalPages} totalElements={data.totalElements} onPageChange={setPage} />
                </>
              )
            )}
          </div>
        </div>
      </div>
    </div>
  );
}

export default function ApplicationsPage() {
  const { isAdmin } = useAuth();
  const [page, setPage] = useState(0);
  const [q, setQ] = useState('');
  const [search, setSearch] = useState('');
  const [sort, setSort] = useState('name');
  const [direction, setDirection] = useState<'asc' | 'desc'>('asc');
  const [data, setData] = useState<PageResponse<MonitoredService> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<MonitoredService | null>(null);
  const [history, setHistory] = useState<MonitoredService | null>(null);
  const [busyId, setBusyId] = useState<number | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setData(await serviceApi.list({ page, size: 10, q: search, sort, direction }));
    } catch (err) {
      setError(apiErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [page, search, sort, direction]);

  useEffect(() => {
    void load();
  }, [load]);

  useEffect(() => {
    if (!notice) return undefined;
    const timer = window.setTimeout(() => setNotice(null), 5000);
    return () => window.clearTimeout(timer);
  }, [notice]);

  const runCheck = async (service: MonitoredService) => {
    setBusyId(service.id);
    setError(null);
    try {
      const result = await serviceApi.checkNow(service.id);
      setNotice(`${service.name}: ${result.status}${result.statusCode ? ` (HTTP ${result.statusCode})` : ''} in ${result.responseTimeMs} ms.`);
      await load();
    } catch (err) {
      setError(apiErrorMessage(err));
    } finally {
      setBusyId(null);
    }
  };

  const remove = async (service: MonitoredService) => {
    if (!window.confirm(`Delete "${service.name}"? Its checks, metrics, errors, logs and alerts are deleted too.`)) {
      return;
    }
    setError(null);
    try {
      await serviceApi.remove(service.id);
      setNotice(`Application "${service.name}" deleted.`);
      if (data && data.content.length === 1 && page > 0) {
        setPage(page - 1);
      } else {
        await load();
      }
    } catch (err) {
      setError(apiErrorMessage(err));
    }
  };

  const changeSort = (field: string) => {
    if (sort === field) {
      setDirection(direction === 'asc' ? 'desc' : 'asc');
    } else {
      setSort(field);
      setDirection('asc');
    }
    setPage(0);
  };

  const sortMark = (field: string) => (sort === field ? (direction === 'asc' ? ' ▲' : ' ▼') : '');

  return (
    <div>
      <PageHeader
        title="Applications"
        subtitle="Register services and endpoints, then let the scheduler check them or run a check on demand."
        actions={
          isAdmin ? (
            <button type="button" className="btn btn-primary" onClick={() => { setEditing(null); setFormOpen(true); }}>
              + Register application
            </button>
          ) : (
            <span className="badge text-bg-secondary align-self-center">Read-only role (VIEWER)</span>
          )
        }
      />
      {notice && <div className="alert alert-success py-2">{notice}</div>}
      <ErrorAlert message={error} onRetry={() => void load()} />

      <div className="filter-bar mb-3 d-flex flex-wrap gap-2 align-items-center">
        <form
          className="d-flex gap-2 flex-grow-1"
          style={{ maxWidth: 420 }}
          onSubmit={(e) => { e.preventDefault(); setPage(0); setSearch(q.trim()); }}
        >
          <input className="form-control form-control-sm" placeholder="Search by name or URL" value={q} onChange={(e) => setQ(e.target.value)} aria-label="Search applications" />
          <button type="submit" className="btn btn-sm btn-outline-primary">Search</button>
          {search && (
            <button type="button" className="btn btn-sm btn-outline-secondary" onClick={() => { setQ(''); setSearch(''); setPage(0); }}>Clear</button>
          )}
        </form>
        <span className="small text-secondary ms-auto">Sort: {sort} ({direction})</span>
      </div>

      <div className="card">
        <div className="card-body p-0">
          {loading ? (
            <div className="px-3"><Loading /></div>
          ) : !data || data.content.length === 0 ? (
            <EmptyState title="No applications found">
              {search ? 'Try a different search text.' : 'Register your first application to start monitoring it.'}
            </EmptyState>
          ) : (
            <div className="table-responsive">
              <table className="table mb-0">
                <thead>
                  <tr>
                    <th role="button" onClick={() => changeSort('name')}>Application{sortMark('name')}</th>
                    <th role="button" onClick={() => changeSort('lastStatus')}>Status{sortMark('lastStatus')}</th>
                    <th role="button" onClick={() => changeSort('lastCheckedAt')}>Last check{sortMark('lastCheckedAt')}</th>
                    <th className="text-end" role="button" onClick={() => changeSort('lastResponseTimeMs')}>Response{sortMark('lastResponseTimeMs')}</th>
                    <th className="text-end">Interval / slow at</th>
                    <th>Enabled</th>
                    <th className="text-end">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((s) => (
                    <tr key={s.id}>
                      <td>
                        <div className="fw-semibold">{s.name}</div>
                        <div className="small text-secondary mono text-truncate" style={{ maxWidth: 300 }}>{s.baseUrl}{s.healthPath}</div>
                      </td>
                      <td>
                        <StatusBadge status={s.lastStatus} />
                        {s.lastCheckedAt && <div className="small text-secondary mt-1">{relativeTime(s.lastCheckedAt)}</div>}
                      </td>
                      <td className="small text-nowrap">{formatDateTime(s.lastCheckedAt)}</td>
                      <td className="text-end mono">{formatMs(s.lastResponseTimeMs)}</td>
                      <td className="text-end small text-secondary">{s.checkIntervalSeconds}s / {s.slowThresholdMs} ms</td>
                      <td>{s.enabled ? <span className="badge text-bg-success">Yes</span> : <span className="badge text-bg-secondary">No</span>}</td>
                      <td className="text-end">
                        <div className="btn-group btn-group-sm">
                          {isAdmin && (
                            <button type="button" className="btn btn-outline-primary" disabled={busyId === s.id} onClick={() => void runCheck(s)}>
                              {busyId === s.id ? 'Checking…' : 'Check now'}
                            </button>
                          )}
                          <button type="button" className="btn btn-outline-secondary" onClick={() => setHistory(s)}>History</button>
                          {isAdmin && (
                            <>
                              <button type="button" className="btn btn-outline-secondary" onClick={() => { setEditing(s); setFormOpen(true); }}>Edit</button>
                              <button type="button" className="btn btn-outline-danger" onClick={() => void remove(s)}>Delete</button>
                            </>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>
      {data && (
        <Pagination page={data.page} totalPages={data.totalPages} totalElements={data.totalElements} onPageChange={setPage} />
      )}

      {formOpen && (
        <ServiceFormModal
          service={editing}
          onClose={() => setFormOpen(false)}
          onSaved={(message) => {
            setFormOpen(false);
            setNotice(message);
            void load();
          }}
        />
      )}
      {history && <HistoryModal service={history} onClose={() => setHistory(null)} />}
    </div>
  );
}
