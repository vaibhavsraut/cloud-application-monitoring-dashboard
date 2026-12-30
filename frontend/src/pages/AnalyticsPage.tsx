import { useCallback, useEffect, useState } from 'react';
import {
  Bar, CartesianGrid, ComposedChart, Legend, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis,
} from 'recharts';
import { apiErrorMessage } from '../api/client';
import { analyticsApi, metricApi } from '../api/services';
import type { AnalyticsSummary, EndpointStats, RequestSeriesResponse, UptimeResponse } from '../api/types';
import { PageHeader, StatCard } from '../components/StatCard';
import { EmptyState, ErrorAlert, Loading } from '../components/StatusBadge';
import { formatDay, formatMs, formatNumber, formatTime } from '../utils/format';

const HOUR_WINDOWS = [6, 24, 72, 168, 720];
const DAY_WINDOWS = [7, 14, 30];
const LINE_COLORS = ['#6366f1', '#0ea5e9', '#12b76a', '#f79009', '#f04438', '#8b5cf6', '#14b8a6'];

export default function AnalyticsPage() {
  const [hours, setHours] = useState(24);
  const [days, setDays] = useState(14);
  const [summary, setSummary] = useState<AnalyticsSummary | null>(null);
  const [series, setSeries] = useState<RequestSeriesResponse | null>(null);
  const [uptime, setUptime] = useState<UptimeResponse | null>(null);
  const [endpointStats, setEndpointStats] = useState<EndpointStats[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [summaryData, seriesData, uptimeData, statsData] = await Promise.all([
        analyticsApi.summary(hours),
        analyticsApi.requests(hours),
        analyticsApi.uptime(days),
        metricApi.endpointStats(undefined, hours),
      ]);
      setSummary(summaryData);
      setSeries(seriesData);
      setUptime(uptimeData);
      setEndpointStats(statsData);
    } catch (err) {
      setError(apiErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [hours, days]);

  useEffect(() => {
    void load();
  }, [load]);

  const requestData = (series?.points ?? []).map((p) => ({
    time: formatTime(p.bucket),
    requests: p.requests,
    errors: p.errors,
    avgMs: Math.round(p.averageMs),
  }));

  const uptimeData = (() => {
    if (!uptime) return [];
    const dayList = uptime.services[0]?.days ?? [];
    return dayList.map((row, index) => {
      const point: Record<string, string | number | null> = { day: formatDay(row.day) };
      uptime.services.forEach((service) => {
        const dayRow = service.days[index];
        point[service.serviceName] = dayRow && dayRow.totalChecks > 0 ? dayRow.uptimePercent : null;
      });
      return point;
    });
  })();

  return (
    <div>
      <PageHeader
        title="Analytics"
        subtitle="Trends for request volume, latency, error rate and availability. Windows are selected below."
        actions={
          <div className="d-flex gap-2">
            <select className="form-select form-select-sm" style={{ width: 160 }} value={hours} onChange={(e) => setHours(Number(e.target.value))} aria-label="Metrics window">
              {HOUR_WINDOWS.map((h) => <option key={h} value={h}>Metrics: last {h >= 24 ? `${h / 24}d` : `${h}h`}</option>)}
            </select>
            <select className="form-select form-select-sm" style={{ width: 160 }} value={days} onChange={(e) => setDays(Number(e.target.value))} aria-label="Uptime window">
              {DAY_WINDOWS.map((d) => <option key={d} value={d}>Uptime: last {d} days</option>)}
            </select>
          </div>
        }
      />
      <ErrorAlert message={error} onRetry={() => void load()} />
      {loading && !summary ? (
        <Loading label="Computing analytics…" />
      ) : (
        summary && (
          <>
            <div className="row g-3 mb-4">
              <div className="col-6 col-lg-3 col-xl-2">
                <StatCard
                  label="Availability (window)"
                  value={summary.uptimePercent === null || summary.uptimePercent === undefined ? '—' : `${formatNumber(summary.uptimePercent, 2)}%`}
                  hint={`${summary.servicesUp} up · ${summary.servicesSlow} slow · ${summary.servicesDown} down`}
                  tone={(summary.uptimePercent ?? 100) >= 99 ? 'good' : (summary.uptimePercent ?? 100) >= 95 ? 'warn' : 'bad'}
                />
              </div>
              <div className="col-6 col-lg-3 col-xl-2">
                <StatCard label="Applications" value={`${summary.enabledServices}/${summary.totalServices}`} hint="enabled / total" />
              </div>
              <div className="col-6 col-lg-3 col-xl-2">
                <StatCard label="Requests" value={formatNumber(summary.requests)} hint={`last ${summary.windowHours}h`} />
              </div>
              <div className="col-6 col-lg-3 col-xl-2">
                <StatCard label="Avg / p95 latency" value={`${formatMs(summary.averageResponseTimeMs)} / ${formatMs(summary.p95ResponseTimeMs)}`} />
              </div>
              <div className="col-6 col-lg-3 col-xl-2">
                <StatCard label="Error rate" value={`${formatNumber(summary.errorRatePercent, 2)}%`} hint={`${formatNumber(summary.failedRequests)} failed requests`} tone={summary.errorRatePercent > 5 ? 'bad' : 'good'} />
              </div>
              <div className="col-6 col-lg-3 col-xl-2">
                <StatCard label="Error events" value={formatNumber(summary.errorEvents)} hint={`${formatNumber(summary.errorOccurrences)} occurrences`} />
              </div>
            </div>

            <div className="row g-3 mb-4">
              <div className="col-xl-7">
                <div className="card h-100">
                  <div className="card-body">
                    <div className="d-flex justify-content-between align-items-center mb-2 flex-wrap gap-2">
                      <h2 className="card-title-sm">Request volume, errors and latency per hour</h2>
                      <span className="small text-secondary">last {summary.windowHours} hours</span>
                    </div>
                    <div className="chart-wrap">
                      <ResponsiveContainer>
                        <ComposedChart data={requestData} margin={{ top: 6, right: 8, left: -14, bottom: 0 }}>
                          <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="#e5e7eb" />
                          <XAxis dataKey="time" tick={{ fontSize: 11 }} interval="preserveStartEnd" />
                          <YAxis yAxisId="left" allowDecimals={false} tick={{ fontSize: 11 }} />
                          <YAxis yAxisId="right" orientation="right" tick={{ fontSize: 11 }} unit="ms" />
                          <Tooltip />
                          <Legend wrapperStyle={{ fontSize: 12 }} />
                          <Bar yAxisId="left" dataKey="requests" name="Requests" fill="#6366f1" radius={[3, 3, 0, 0]} />
                          <Bar yAxisId="left" dataKey="errors" name="Errors" fill="#f04438" radius={[3, 3, 0, 0]} />
                          <Line yAxisId="right" type="monotone" dataKey="avgMs" name="Avg latency (ms)" stroke="#0ea5e9" strokeWidth={2} dot={false} />
                        </ComposedChart>
                      </ResponsiveContainer>
                    </div>
                  </div>
                </div>
              </div>
              <div className="col-xl-5">
                <div className="card h-100">
                  <div className="card-body">
                    <div className="d-flex justify-content-between align-items-center mb-2 flex-wrap gap-2">
                      <h2 className="card-title-sm">Daily uptime per application</h2>
                      <span className="small text-secondary">UTC days · % of checks not DOWN</span>
                    </div>
                    {uptime && uptime.services.length > 0 ? (
                      <div className="chart-wrap">
                        <ResponsiveContainer>
                          <LineChart data={uptimeData} margin={{ top: 6, right: 10, left: -16, bottom: 0 }}>
                            <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="#e5e7eb" />
                            <XAxis dataKey="day" tick={{ fontSize: 11 }} />
                            <YAxis domain={[0, 100]} tick={{ fontSize: 11 }} unit="%" />
                            <Tooltip />
                            <Legend wrapperStyle={{ fontSize: 11 }} />
                            {uptime.services.map((service, index) => (
                              <Line
                                key={service.serviceId}
                                type="monotone"
                                dataKey={service.serviceName}
                                stroke={LINE_COLORS[index % LINE_COLORS.length]}
                                strokeWidth={2}
                                dot={{ r: 2 }}
                                connectNulls
                              />
                            ))}
                          </LineChart>
                        </ResponsiveContainer>
                      </div>
                    ) : (
                      <EmptyState title="No uptime data yet" />
                    )}
                  </div>
                </div>
              </div>
            </div>

            <div className="row g-3">
              <div className="col-xl-5">
                <div className="card h-100">
                  <div className="card-body">
                    <h2 className="card-title-sm mb-3">Uptime summary — last {uptime?.days ?? days} days</h2>
                    {!uptime || uptime.services.length === 0 ? (
                      <EmptyState title="No applications" />
                    ) : (
                      <div className="table-responsive">
                        <table className="table table-sm mb-0">
                          <thead>
                            <tr>
                              <th>Application</th>
                              <th className="text-end">Uptime</th>
                              <th className="text-end">Checks</th>
                              <th className="text-end">Up</th>
                              <th className="text-end">Slow</th>
                              <th className="text-end">Down</th>
                            </tr>
                          </thead>
                          <tbody>
                            {uptime.services.map((s) => {
                              const total = s.days.reduce((sum, d) => sum + d.totalChecks, 0);
                              const up = s.days.reduce((sum, d) => sum + d.upChecks, 0);
                              const slow = s.days.reduce((sum, d) => sum + d.slowChecks, 0);
                              const down = s.days.reduce((sum, d) => sum + d.downChecks, 0);
                              return (
                                <tr key={s.serviceId}>
                                  <td className="fw-semibold">{s.serviceName}</td>
                                  <td className={`text-end mono ${s.uptimePercent >= 99 ? 'text-success' : s.uptimePercent >= 95 ? 'text-warning-emphasis' : 'text-danger'}`}>
                                    {total === 0 ? '—' : `${formatNumber(s.uptimePercent, 2)}%`}
                                  </td>
                                  <td className="text-end">{formatNumber(total)}</td>
                                  <td className="text-end text-success">{formatNumber(up)}</td>
                                  <td className="text-end text-warning-emphasis">{formatNumber(slow)}</td>
                                  <td className="text-end text-danger">{formatNumber(down)}</td>
                                </tr>
                              );
                            })}
                          </tbody>
                        </table>
                      </div>
                    )}
                  </div>
                </div>
              </div>
              <div className="col-xl-7">
                <div className="card h-100">
                  <div className="card-body">
                    <h2 className="card-title-sm mb-3">Endpoint latency ranking — last {summary.windowHours} hours</h2>
                    {endpointStats.length === 0 ? (
                      <EmptyState title="No request metrics in this window" />
                    ) : (
                      <div className="table-responsive">
                        <table className="table table-sm mb-0">
                          <thead>
                            <tr>
                              <th>Endpoint</th>
                              <th>Application</th>
                              <th className="text-end">Requests</th>
                              <th className="text-end">Errors</th>
                              <th className="text-end">Avg</th>
                              <th className="text-end">p95</th>
                            </tr>
                          </thead>
                          <tbody>
                            {endpointStats.map((row) => (
                              <tr key={`${row.serviceId}-${row.endpoint}`}>
                                <td className="mono">{row.endpoint}</td>
                                <td className="small">{row.serviceName}</td>
                                <td className="text-end">{formatNumber(row.requests)}</td>
                                <td className={`text-end ${row.errors > 0 ? 'text-danger fw-semibold' : ''}`}>{formatNumber(row.errors)}</td>
                                <td className="text-end mono">{formatMs(row.averageMs)}</td>
                                <td className="text-end mono">{formatMs(row.p95Ms)}</td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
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
