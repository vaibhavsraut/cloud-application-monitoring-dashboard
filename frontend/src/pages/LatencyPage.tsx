import { useCallback, useEffect, useState } from 'react';
import {
  Area, AreaChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis,
} from 'recharts';
import { apiErrorMessage } from '../api/client';
import { metricApi, serviceApi } from '../api/services';
import type { EndpointStats, LatencyTimeSeries, MetricsSummary, MonitoredService, SlowEndpointResponse } from '../api/types';
import { PageHeader, StatCard } from '../components/StatCard';
import { EmptyState, ErrorAlert, Loading } from '../components/StatusBadge';
import { formatMs, formatNumber, formatTime } from '../utils/format';

const WINDOWS = [6, 24, 72, 168];

export default function LatencyPage() {
  const [services, setServices] = useState<MonitoredService[]>([]);
  const [serviceId, setServiceId] = useState<number | undefined>(undefined);
  const [hours, setHours] = useState(24);
  const [endpoints, setEndpoints] = useState<string[]>([]);
  const [endpoint, setEndpoint] = useState('');
  const [thresholdMs, setThresholdMs] = useState(300);
  const [summary, setSummary] = useState<MetricsSummary | null>(null);
  const [stats, setStats] = useState<EndpointStats[]>([]);
  const [slow, setSlow] = useState<SlowEndpointResponse | null>(null);
  const [series, setSeries] = useState<LatencyTimeSeries | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    serviceApi.all().then(setServices).catch((err) => setError(apiErrorMessage(err)));
  }, []);

  useEffect(() => {
    setEndpoint('');
    metricApi.endpoints(serviceId).then(setEndpoints).catch(() => setEndpoints([]));
  }, [serviceId]);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [summaryData, statsData, slowData, seriesData] = await Promise.all([
        metricApi.summary(serviceId, hours),
        metricApi.endpointStats(serviceId, hours),
        metricApi.slowEndpoints(serviceId, hours, thresholdMs),
        metricApi.timeseries(serviceId, endpoint || undefined, hours),
      ]);
      setSummary(summaryData);
      setStats(statsData);
      setSlow(slowData);
      setSeries(seriesData);
    } catch (err) {
      setError(apiErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [serviceId, hours, endpoint, thresholdMs]);

  useEffect(() => {
    void load();
  }, [load]);

  const chartData = (series?.points ?? []).map((p) => ({
    time: formatTime(p.timestamp),
    avgMs: Math.round(p.value),
    requests: p.requests,
    errors: p.errors,
  }));

  return (
    <div>
      <PageHeader
        title="API latency"
        subtitle="Recorded request latency per endpoint (demo seed data plus any metrics posted to /api/metrics)."
        actions={
          <select className="form-select form-select-sm" style={{ width: 160 }} value={hours} onChange={(e) => setHours(Number(e.target.value))} aria-label="Time window">
            {WINDOWS.map((h) => <option key={h} value={h}>Last {h >= 24 ? `${h / 24} day${h > 24 ? 's' : ''}` : `${h} hours`}</option>)}
          </select>
        }
      />
      <ErrorAlert message={error} onRetry={() => void load()} />

      <div className="filter-bar mb-3 row g-2 align-items-end">
        <div className="col-sm-4 col-lg-3">
          <label className="form-label small fw-semibold" htmlFor="lat-service">Application</label>
          <select id="lat-service" className="form-select form-select-sm" value={serviceId ?? ''} onChange={(e) => setServiceId(e.target.value ? Number(e.target.value) : undefined)}>
            <option value="">All applications</option>
            {services.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
          </select>
        </div>
        <div className="col-sm-4 col-lg-3">
          <label className="form-label small fw-semibold" htmlFor="lat-endpoint">Endpoint</label>
          <select id="lat-endpoint" className="form-select form-select-sm" value={endpoint} onChange={(e) => setEndpoint(e.target.value)}>
            <option value="">All endpoints</option>
            {endpoints.map((ep) => <option key={ep} value={ep}>{ep}</option>)}
          </select>
        </div>
        <div className="col-sm-4 col-lg-3">
          <label className="form-label small fw-semibold" htmlFor="lat-threshold">Slow endpoint threshold (ms)</label>
          <input id="lat-threshold" type="number" min={1} className="form-control form-control-sm" value={thresholdMs} onChange={(e) => setThresholdMs(Math.max(1, Number(e.target.value) || 1))} />
        </div>
        <div className="col-lg-3 small text-secondary">
          Bucket size: <span className="fw-semibold">{series?.bucket ?? '—'}</span> (30m for windows up to 12h, 60m above)
        </div>
      </div>

      {loading && !summary ? (
        <Loading />
      ) : (
        summary && (
          <>
            <div className="row g-3 mb-4">
              <div className="col-6 col-lg-2"><StatCard label="Requests" value={formatNumber(summary.totalRequests)} /></div>
              <div className="col-6 col-lg-2"><StatCard label="Error rate" value={`${formatNumber(summary.errorRate, 2)}%`} hint={`${formatNumber(summary.totalErrors)} 5xx`} tone={summary.errorRate > 5 ? 'bad' : 'good'} /></div>
              <div className="col-6 col-lg-2"><StatCard label="Average" value={formatMs(summary.averageMs)} /></div>
              <div className="col-6 col-lg-2"><StatCard label="p50" value={formatMs(summary.p50Ms)} /></div>
              <div className="col-6 col-lg-2"><StatCard label="p95" value={formatMs(summary.p95Ms)} /></div>
              <div className="col-6 col-lg-2"><StatCard label="Max" value={formatMs(summary.maxMs)} /></div>
            </div>

            <div className="card mb-4">
              <div className="card-body">
                <div className="d-flex justify-content-between align-items-center mb-2 flex-wrap gap-2">
                  <h2 className="card-title-sm">Average response time over time</h2>
                  <span className="small text-secondary">{endpoint || 'All endpoints'}{serviceId ? ' · selected application' : ' · all applications'}</span>
                </div>
                <div className="chart-wrap">
                  <ResponsiveContainer>
                    <AreaChart data={chartData} margin={{ top: 6, right: 12, left: -12, bottom: 0 }}>
                      <defs>
                        <linearGradient id="latencyFill" x1="0" y1="0" x2="0" y2="1">
                          <stop offset="5%" stopColor="#0ea5e9" stopOpacity={0.35} />
                          <stop offset="95%" stopColor="#0ea5e9" stopOpacity={0.02} />
                        </linearGradient>
                      </defs>
                      <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="#e5e7eb" />
                      <XAxis dataKey="time" tick={{ fontSize: 11 }} interval="preserveStartEnd" />
                      <YAxis tick={{ fontSize: 11 }} unit=" ms" />
                      <Tooltip />
                      <Legend wrapperStyle={{ fontSize: 12 }} />
                      <Area type="monotone" dataKey="avgMs" name="Avg ms" stroke="#0ea5e9" strokeWidth={2} fill="url(#latencyFill)" />
                    </AreaChart>
                  </ResponsiveContainer>
                </div>
              </div>
            </div>

            <div className="row g-3">
              <div className="col-xl-7">
                <div className="card h-100">
                  <div className="card-body">
                    <h2 className="card-title-sm mb-3">Latency by endpoint</h2>
                    {stats.length === 0 ? (
                      <EmptyState title="No request metrics in this window" />
                    ) : (
                      <div className="table-responsive">
                        <table className="table table-sm mb-0">
                          <thead>
                            <tr>
                              <th>Application / endpoint</th>
                              <th className="text-end">Requests</th>
                              <th className="text-end">Errors</th>
                              <th className="text-end">Avg</th>
                              <th className="text-end">p50</th>
                              <th className="text-end">p95</th>
                              <th className="text-end">Max</th>
                            </tr>
                          </thead>
                          <tbody>
                            {stats.map((row) => (
                              <tr key={`${row.serviceId}-${row.endpoint}`}>
                                <td>
                                  <div className="mono">{row.endpoint}</div>
                                  <div className="small text-secondary">{row.serviceName}</div>
                                </td>
                                <td className="text-end">{formatNumber(row.requests)}</td>
                                <td className={`text-end ${row.errors > 0 ? 'text-danger fw-semibold' : ''}`}>{formatNumber(row.errors)}</td>
                                <td className="text-end mono">{formatMs(row.averageMs)}</td>
                                <td className="text-end mono">{formatMs(row.p50Ms)}</td>
                                <td className={`text-end mono ${row.p95Ms >= thresholdMs ? 'text-danger fw-semibold' : ''}`}>{formatMs(row.p95Ms)}</td>
                                <td className="text-end mono">{formatMs(row.maxMs)}</td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                    )}
                  </div>
                </div>
              </div>
              <div className="col-xl-5">
                <div className="card h-100">
                  <div className="card-body">
                    <h2 className="card-title-sm mb-3">Slow endpoints (p95 or avg ≥ {formatMs(slow?.thresholdMs ?? thresholdMs)})</h2>
                    {!slow || slow.endpoints.length === 0 ? (
                      <EmptyState title="No slow endpoints in this window">Lower the threshold or select a longer time window.</EmptyState>
                    ) : (
                      <ul className="list-group list-group-flush">
                        {slow.endpoints.map((ep) => (
                          <li key={`${ep.serviceId}-${ep.endpoint}`} className="list-group-item px-0 d-flex justify-content-between align-items-center gap-2">
                            <div>
                              <div className="mono fw-semibold">{ep.endpoint}</div>
                              <div className="small text-secondary">{ep.serviceName} · {ep.requests} requests · {ep.errors} errors</div>
                            </div>
                            <div className="text-end">
                              <div className="fw-semibold text-danger">{formatMs(ep.p95Ms)} p95</div>
                              <div className="small text-secondary">avg {formatMs(ep.averageMs)}</div>
                            </div>
                          </li>
                        ))}
                      </ul>
                    )}
                  </div>
                </div>
              </div>
            </div>
          </>
        )
      )}
    </div>
  );
}
