import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { apiErrorMessage } from '../api/client';
import { logApi, serviceApi } from '../api/services';
import type { LogEntry, LogLevel, MonitoredService, PageResponse } from '../api/types';
import { PageHeader } from '../components/StatCard';
import { EmptyState, ErrorAlert, LevelBadge, Loading, Pagination } from '../components/StatusBadge';
import { formatDateTime, toIsoFromLocalInput } from '../utils/format';

const LEVELS: LogLevel[] = ['TRACE', 'DEBUG', 'INFO', 'WARN', 'ERROR'];

export default function LogsPage() {
  const [services, setServices] = useState<MonitoredService[]>([]);
  const [serviceId, setServiceId] = useState<number | undefined>(undefined);
  const [level, setLevel] = useState<string>('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [q, setQ] = useState('');
  const [search, setSearch] = useState('');
  const [sort, setSort] = useState('loggedAt');
  const [direction, setDirection] = useState<'asc' | 'desc'>('desc');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<PageResponse<LogEntry> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    serviceApi.all().then(setServices).catch((err) => setError(apiErrorMessage(err)));
  }, []);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setData(await logApi.list({
        page, size: 25, serviceId, level: level || undefined,
        from: toIsoFromLocalInput(from), to: toIsoFromLocalInput(to),
        q: search, sort, direction,
      }));
    } catch (err) {
      setError(apiErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [page, serviceId, level, from, to, search, sort, direction]);

  useEffect(() => {
    void load();
  }, [load]);

  const applyFilters = (event: FormEvent) => {
    event.preventDefault();
    setPage(0);
    setSearch(q.trim());
  };

  const reset = () => {
    setServiceId(undefined);
    setLevel('');
    setFrom('');
    setTo('');
    setQ('');
    setSearch('');
    setSort('loggedAt');
    setDirection('desc');
    setPage(0);
  };

  return (
    <div>
      <PageHeader
        title="Log viewer"
        subtitle="Search ingested log lines by application, level, time range and text."
        actions={<button type="button" className="btn btn-sm btn-outline-primary align-self-center" onClick={() => void load()}>Refresh</button>}
      />
      <ErrorAlert message={error} onRetry={() => void load()} />

      <form className="filter-bar mb-3" onSubmit={applyFilters}>
        <div className="row g-2 align-items-end">
          <div className="col-sm-6 col-lg-2">
            <label className="form-label small fw-semibold" htmlFor="log-service">Application</label>
            <select id="log-service" className="form-select form-select-sm" value={serviceId ?? ''} onChange={(e) => { setServiceId(e.target.value ? Number(e.target.value) : undefined); setPage(0); }}>
              <option value="">All</option>
              {services.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
            </select>
          </div>
          <div className="col-sm-6 col-lg-2">
            <label className="form-label small fw-semibold" htmlFor="log-level">Level</label>
            <select id="log-level" className="form-select form-select-sm" value={level} onChange={(e) => { setLevel(e.target.value); setPage(0); }}>
              <option value="">All levels</option>
              {LEVELS.map((l) => <option key={l} value={l}>{l}</option>)}
            </select>
          </div>
          <div className="col-sm-6 col-lg-2">
            <label className="form-label small fw-semibold" htmlFor="log-from">From</label>
            <input id="log-from" type="datetime-local" className="form-control form-control-sm" value={from} onChange={(e) => setFrom(e.target.value)} />
          </div>
          <div className="col-sm-6 col-lg-2">
            <label className="form-label small fw-semibold" htmlFor="log-to">To</label>
            <input id="log-to" type="datetime-local" className="form-control form-control-sm" value={to} onChange={(e) => setTo(e.target.value)} />
          </div>
          <div className="col-sm-8 col-lg-2">
            <label className="form-label small fw-semibold" htmlFor="log-q">Search text</label>
            <input id="log-q" className="form-control form-control-sm" placeholder="message or logger" value={q} onChange={(e) => setQ(e.target.value)} />
          </div>
          <div className="col-sm-4 col-lg-2 d-flex gap-2">
            <button type="submit" className="btn btn-sm btn-primary flex-grow-1">Apply</button>
            <button type="button" className="btn btn-sm btn-outline-secondary" onClick={reset}>Reset</button>
          </div>
        </div>
      </form>

      <div className="card">
        <div className="card-body p-0">
          {loading ? (
            <div className="px-3"><Loading /></div>
          ) : !data || data.content.length === 0 ? (
            <EmptyState title="No log lines match these filters" />
          ) : (
            <div className="table-responsive">
              <table className="table table-sm log-table mb-0">
                <thead>
                  <tr>
                    <th>
                      <button
                        type="button"
                        className="btn btn-link btn-sm p-0 text-decoration-none text-uppercase fw-semibold"
                        style={{ fontSize: '0.74rem', letterSpacing: '0.04em' }}
                        onClick={() => { if (sort === 'loggedAt') setDirection(direction === 'asc' ? 'desc' : 'asc'); else { setSort('loggedAt'); setDirection('desc'); } setPage(0); }}
                      >
                        Time {sort === 'loggedAt' ? (direction === 'asc' ? '▲' : '▼') : ''}
                      </button>
                    </th>
                    <th>Level</th>
                    <th>Application</th>
                    <th>Logger</th>
                    <th>Message</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((log) => (
                    <tr key={log.id}>
                      <td className="mono text-nowrap small">{formatDateTime(log.loggedAt)}</td>
                      <td><LevelBadge level={log.level} /></td>
                      <td className="small text-nowrap">{log.serviceName}</td>
                      <td className="mono small text-secondary">{log.loggerName}</td>
                      <td style={{ wordBreak: 'break-word' }}>{log.message}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>
      {data && <Pagination page={data.page} totalPages={data.totalPages} totalElements={data.totalElements} onPageChange={setPage} />}
    </div>
  );
}
