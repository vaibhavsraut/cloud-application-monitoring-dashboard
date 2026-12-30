import { useCallback, useEffect, useState } from 'react';
import { apiErrorMessage } from '../api/client';
import { errorApi, serviceApi } from '../api/services';
import type { ErrorEvent, MonitoredService, PageResponse } from '../api/types';
import { PageHeader } from '../components/StatCard';
import { EmptyState, ErrorAlert, Loading, Pagination } from '../components/StatusBadge';
import { formatDateTime, formatNumber, relativeTime } from '../utils/format';

const WINDOWS: Array<{ label: string; hours: number | null }> = [
  { label: 'Last 24 hours', hours: 24 },
  { label: 'Last 3 days', hours: 72 },
  { label: 'Last 7 days', hours: 168 },
  { label: 'All time', hours: null },
];

export default function ErrorsPage() {
  const [services, setServices] = useState<MonitoredService[]>([]);
  const [serviceId, setServiceId] = useState<number | undefined>(undefined);
  const [hours, setHours] = useState<number | null>(168);
  const [q, setQ] = useState('');
  const [search, setSearch] = useState('');
  const [minOccurrences, setMinOccurrences] = useState<string>('');
  const [sort, setSort] = useState<'lastSeen' | 'occurrenceCount' | 'firstSeen'>('lastSeen');
  const [direction, setDirection] = useState<'asc' | 'desc'>('desc');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<PageResponse<ErrorEvent> | null>(null);
  const [selected, setSelected] = useState<ErrorEvent | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    serviceApi.all().then(setServices).catch((err) => setError(apiErrorMessage(err)));
  }, []);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const from = hours === null ? undefined : new Date(Date.now() - hours * 3600_000).toISOString();
      const min = minOccurrences === '' ? undefined : Number(minOccurrences);
      setData(await errorApi.list({ page, size: 10, serviceId, from, q: search, minOccurrences: min, sort, direction }));
    } catch (err) {
      setError(apiErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [page, serviceId, hours, search, minOccurrences, sort, direction]);

  useEffect(() => {
    void load();
  }, [load]);

  const sortButton = (field: 'lastSeen' | 'occurrenceCount' | 'firstSeen', label: string) => (
    <th
      role="button"
      onClick={() => {
        if (sort === field) setDirection(direction === 'asc' ? 'desc' : 'asc');
        else { setSort(field); setDirection('desc'); }
        setPage(0);
      }}
    >
      {label}{sort === field ? (direction === 'asc' ? ' ▲' : ' ▼') : ''}
    </th>
  );

  return (
    <div>
      <PageHeader
        title="Error monitoring"
        subtitle="Errors are grouped by fingerprint: same application, exception type and normalized message."
      />
      <ErrorAlert message={error} onRetry={() => void load()} />

      <form
        className="filter-bar mb-3 row g-2 align-items-end"
        onSubmit={(e) => { e.preventDefault(); setPage(0); setSearch(q.trim()); }}
      >
        <div className="col-sm-6 col-lg-3">
          <label className="form-label small fw-semibold" htmlFor="err-service">Application</label>
          <select id="err-service" className="form-select form-select-sm" value={serviceId ?? ''} onChange={(e) => { setServiceId(e.target.value ? Number(e.target.value) : undefined); setPage(0); }}>
            <option value="">All applications</option>
            {services.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
          </select>
        </div>
        <div className="col-sm-6 col-lg-2">
          <label className="form-label small fw-semibold" htmlFor="err-hours">Last seen</label>
          <select id="err-hours" className="form-select form-select-sm" value={hours ?? ''} onChange={(e) => { setHours(e.target.value === '' ? null : Number(e.target.value)); setPage(0); }}>
            {WINDOWS.map((w) => <option key={w.label} value={w.hours ?? ''}>{w.label}</option>)}
          </select>
        </div>
        <div className="col-sm-6 col-lg-2">
          <label className="form-label small fw-semibold" htmlFor="err-min">Min occurrences</label>
          <input id="err-min" type="number" min={1} className="form-control form-control-sm" placeholder="any" value={minOccurrences} onChange={(e) => { setMinOccurrences(e.target.value); setPage(0); }} />
        </div>
        <div className="col-sm-6 col-lg-3">
          <label className="form-label small fw-semibold" htmlFor="err-q">Search message or type</label>
          <input id="err-q" className="form-control form-control-sm" placeholder="e.g. timeout" value={q} onChange={(e) => setQ(e.target.value)} />
        </div>
        <div className="col-lg-2 d-flex gap-2">
          <button type="submit" className="btn btn-sm btn-primary flex-grow-1">Filter</button>
          <button
            type="button"
            className="btn btn-sm btn-outline-secondary"
            onClick={() => { setQ(''); setSearch(''); setMinOccurrences(''); setServiceId(undefined); setHours(168); setPage(0); }}
          >
            Reset
          </button>
        </div>
      </form>

      <div className="card">
        <div className="card-body p-0">
          {loading ? (
            <div className="px-3"><Loading /></div>
          ) : !data || data.content.length === 0 ? (
            <EmptyState title="No error events match these filters">
              Errors arrive through <span className="mono">POST /api/errors</span>. The demo seed has a few groups to explore.
            </EmptyState>
          ) : (
            <div className="table-responsive">
              <table className="table mb-0">
                <thead>
                  <tr>
                    <th>Exception and message</th>
                    <th>Application</th>
                    {sortButton('occurrenceCount', 'Occurrences')}
                    {sortButton('firstSeen', 'First seen')}
                    {sortButton('lastSeen', 'Last seen')}
                    <th />
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((e) => (
                    <tr key={e.id}>
                      <td style={{ maxWidth: 460 }}>
                        <div className="fw-semibold mono text-danger-emphasis">{e.exceptionType}</div>
                        <div className="small text-truncate" title={e.message}>{e.message}</div>
                      </td>
                      <td className="small">{e.serviceName}</td>
                      <td><span className="badge text-bg-dark">{formatNumber(e.occurrenceCount)}×</span></td>
                      <td className="small text-nowrap">{formatDateTime(e.firstSeen)}</td>
                      <td className="small text-nowrap">
                        {relativeTime(e.lastSeen)}
                        <div className="text-secondary" style={{ fontSize: '0.72rem' }}>{formatDateTime(e.lastSeen)}</div>
                      </td>
                      <td className="text-end">
                        <button type="button" className="btn btn-sm btn-outline-primary" onClick={() => setSelected(e)}>Details</button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>
      {data && <Pagination page={data.page} totalPages={data.totalPages} totalElements={data.totalElements} onPageChange={setPage} />}

      {selected && (
        <div className="modal d-block" tabIndex={-1} role="dialog" aria-modal="true" style={{ background: 'rgba(15, 23, 42, 0.5)' }}>
          <div className="modal-dialog modal-lg modal-dialog-centered modal-dialog-scrollable">
            <div className="modal-content">
              <div className="modal-header">
                <h5 className="modal-title">Error group #{selected.id}</h5>
                <button type="button" className="btn-close" aria-label="Close" onClick={() => setSelected(null)} />
              </div>
              <div className="modal-body">
                <dl className="row small mb-3">
                  <dt className="col-sm-3">Exception</dt>
                  <dd className="col-sm-9 mono">{selected.exceptionType}</dd>
                  <dt className="col-sm-3">Message</dt>
                  <dd className="col-sm-9">{selected.message}</dd>
                  <dt className="col-sm-3">Application</dt>
                  <dd className="col-sm-9">{selected.serviceName}</dd>
                  <dt className="col-sm-3">Fingerprint</dt>
                  <dd className="col-sm-9 mono">{selected.fingerprint}</dd>
                  <dt className="col-sm-3">Occurrences</dt>
                  <dd className="col-sm-9">{formatNumber(selected.occurrenceCount)}</dd>
                  <dt className="col-sm-3">First seen</dt>
                  <dd className="col-sm-9">{formatDateTime(selected.firstSeen)}</dd>
                  <dt className="col-sm-3">Last seen</dt>
                  <dd className="col-sm-9">{formatDateTime(selected.lastSeen)}</dd>
                </dl>
                <div className="fw-semibold small mb-2">Stack trace snippet</div>
                {selected.stackTraceSnippet
                  ? <pre className="stack-trace mb-0">{selected.stackTraceSnippet}</pre>
                  : <div className="text-secondary small">No stack trace was reported for this error.</div>}
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
