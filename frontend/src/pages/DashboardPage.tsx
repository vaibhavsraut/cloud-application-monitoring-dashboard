import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Bar, BarChart, CartesianGrid, Legend, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis,
} from 'recharts';
import { alertApi, analyticsApi, serviceApi } from '../api/services';
import { apiErrorMessage } from '../api/client';
import type { Alert, AnalyticsSummary, MonitoredService, RequestSeriesResponse } from '../api/types';
import { PageHeader } from '../components/StatCard';
import { StatCard } from '../components/StatCard';
import { EmptyState, ErrorAlert, Loading, SeverityBadge, StatusBadge } from '../components/StatusBadge';
import { formatMs, formatNumber, formatTime, relativeTime } from '../utils/format';

const WINDOWS = [6, 24, 72, 168];

export default function DashboardPage() {
  const [hours, setHours] = useState(24);
  const [summary, setSummary] = useState<AnalyticsSummary | null>(null);
  const [series, setSeries] = useState<RequestSeriesResponse | null>(null);
  const [alerts, setAlerts] = useState<Alert[]>([]);
  const [services, setServices] = useState<MonitoredService[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [summaryData, seriesData, alertData, serviceData] = await Promise.all([
        analyticsApi.summary(hours),
        analyticsApi.requests(hours),
        alertApi.recent(),
        serviceApi.all(),
      ]);
      setSummary(summaryData);
      setSeries(seriesData);
      setAlerts(alertData);
      setServices(serviceData);
    } catch (err) {
      setError(apiErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [hours]);

  useEffect(() => {
    void load();
    const timer = window.setInterval(() => void load(), 30000);
    return () => window.clearInterval(timer);
  }, [load]);

  const chartData = (series?.points ?? []).map((p) => ({
    time: formatTime(p.bucket),
    requests: p.requests,
    errors: p.errors,
    latency: Math.round(p.averageMs),
  }));

  return (
    <div>
      <PageHeader
        title="Dashboard"
        subtitle="Live health, latency, errors and alerts across your registered applications."
        actions={
          <select
            className="form-select form-select-sm"
            style={{ width: 170 }}
            value={hours}
            onChange={(e) => setHours(Number(e.target.value))}
            aria-label="Time window"
          >
            {WINDOWS.map((h) => (
              <option key={h} value={h}>Last {h >= 24 ? `${h / 24} day${h > 24 ? 's' : ''}` : `${h} hours`}</option>
            ))}
          </select>
        }
      />
      <ErrorAlert message={error} onRetry={() => void load()} />
      {loading && !summary ? (
        <Loading label="Loading dashboard…" />
      ) : (
        summary && (
          <>
            <div className="row g-3 mb-4">
              <div className="col-6 col-xl-2">
                <StatCard label="Requests" value={formatNumber(summary.requests)} hint={`last ${summary.windowHours}h`} />
              </div>
              <div className="col-6 col-xl-2">
                <StatCard
                  label="Error rate"
                  value={`${formatNumber(summary.errorRatePercent, 2)}%`}
                  hint={`${formatNumber(summary.failedRequests)} failed requests`}
                  tone={summary.errorRatePercent > 5 ? 'bad' : 'good'}
                />
              </div>
              <div className="col-6 col-xl-2">
                <StatCard label="Avg latency" value={formatMs(summary.averageResponseTimeMs)} hint="mean response time" />
              </div>
              <div className="col-6 col-xl-2">
                <StatCard label="p95 latency" value={formatMs(summary.p95ResponseTimeMs)} hint="95th percentile" />
              </div>
              <div className="col-6 col-xl-2">
                <StatCard
                  label="Uptime"
                  value={summary.uptimePercent === null || summary.uptimePercent === undefined ? '—' : `${formatNumber(summary.uptimePercent, 2)}%`}
                  hint="health checks in window"
                  tone={(summary.uptimePercent ?? 100) >= 99 ? 'good' : (summary.uptimePercent ?? 100) >= 95 ? 'warn' : 'bad'}
                />
              </div>
              <div className="col-6 col-xl-2">
                <StatCard
                  label="Open alerts"
                  value={formatNumber(summary.openAlerts)}
                  hint={`${summary.acknowledgedAlerts} acknowledged`}
                  tone={summary.openAlerts > 0 ? 'bad' : 'good'}
                />
              </div>
            </div>

            <div className="row g-3 mb-4">
              <div className="col-lg-7">
                <div className="card h-100">
                  <div className="card-body">
                    <div className="d-flex justify-content-between align-items-center mb-2">
                      <h2 className="card-title-sm">Requests per hour</h2>
                      <span className="small text-secondary">bars = requests, red = 5xx errors</span>
                    </div>
                    <div className="chart-wrap">
                      <ResponsiveContainer>
                        <BarChart data={chartData} margin={{ top: 6, right: 8, left: -18, bottom: 0 }}>
                          <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="#e5e7eb" />
                          <XAxis dataKey="time" tick={{ fontSize: 11 }} interval="preserveStartEnd" />
                          <YAxis allowDecimals={false} tick={{ fontSize: 11 }} />
                          <Tooltip />
                          <Legend wrapperStyle={{ fontSize: 12 }} />
                          <Bar dataKey="requests" name="Requests" fill="#6366f1" radius={[3, 3, 0, 0]} />
                          <Bar dataKey="errors" name="Errors" fill="#f04438" radius={[3, 3, 0, 0]} />
                        </BarChart>
                      </ResponsiveContainer>
                    </div>
                  </div>
                </div>
              </div>
              <div className="col-lg-5">
                <div className="card h-100">
                  <div className="card-body">
                    <div className="d-flex justify-content-between align-items-center mb-2">
                      <h2 className="card-title-sm">Average response time</h2>
                      <span className="small text-secondary">milliseconds</span>
                    </div>
                    <div className="chart-wrap">
                      <ResponsiveContainer>
                        <LineChart data={chartData} margin={{ top: 6, right: 12, left: -18, bottom: 0 }}>
                          <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="#e5e7eb" />
                          <XAxis dataKey="time" tick={{ fontSize: 11 }} interval="preserveStartEnd" />
                          <YAxis tick={{ fontSize: 11 }} />
                          <Tooltip />
                          <Line type="monotone" dataKey="latency" name="Avg ms" stroke="#0ea5e9" strokeWidth={2} dot={false} />
                        </LineChart>
                      </ResponsiveContainer>
                    </div>
                  </div>
                </div>
              </div>
            </div>

            <div className="row g-3">
              <div className="col-lg-7">
                <div className="card h-100">
                  <div className="card-body">
                    <div className="d-flex justify-content-between align-items-center mb-3">
                      <h2 className="card-title-sm">Application health</h2>
                      <Link to="/applications" className="small text-decoration-none">Manage applications →</Link>
                    </div>
                    {services.length === 0 ? (
                      <EmptyState title="No applications registered yet" />
                    ) : (
                      <div className="table-responsive">
                        <table className="table table-sm align-middle mb-0">
                          <thead>
                            <tr>
                              <th>Application</th>
                              <th>Status</th>
                              <th>Last check</th>
                              <th className="text-end">Response</th>
                            </tr>
                          </thead>
                          <tbody>
                            {services.map((s) => (
                              <tr key={s.id}>
                                <td>
                                  <div className="fw-semibold">{s.name}</div>
                                  <div className="small text-secondary text-truncate" style={{ maxWidth: 260 }}>{s.baseUrl}{s.healthPath}</div>
                                </td>
                                <td><StatusBadge status={s.lastStatus} /></td>
                                <td className="small text-secondary">{relativeTime(s.lastCheckedAt)}</td>
                                <td className="text-end mono">{formatMs(s.lastResponseTimeMs)}</td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                    )}
                  </div>
                </div>
              </div>
              <div className="col-lg-5">
                <div className="card h-100">
                  <div className="card-body">
                    <div className="d-flex justify-content-between align-items-center mb-3">
                      <h2 className="card-title-sm">Recent alerts</h2>
                      <Link to="/alerts" className="small text-decoration-none">Alert center →</Link>
                    </div>
                    {alerts.length === 0 ? (
                      <EmptyState title="No alerts yet">
                        Alert rules create alerts when latency, error rate or availability crosses a threshold.
                      </EmptyState>
                    ) : (
                      <ul className="list-unstyled mb-0">
                        {alerts.slice(0, 6).map((a) => (
                          <li key={a.id} className="border-bottom pb-2 mb-2">
                            <div className="d-flex justify-content-between gap-2">
                              <div className="d-flex align-items-center gap-2">
                                <SeverityBadge severity={a.severity} />
                                <span className="small fw-semibold">{a.serviceName ?? 'All services'}</span>
                              </div>
                              <span className="small text-secondary text-nowrap">{relativeTime(a.triggeredAt)}</span>
                            </div>
                            <div className="small mt-1">{a.message}</div>
                            <span className={`badge mt-1 ${a.status === 'OPEN' ? 'text-bg-danger' : 'text-bg-secondary'}`}>{a.status}</span>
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
