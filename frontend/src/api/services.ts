import client from './client';
import type {
  Alert, AlertRule, AlertRuleRequest, AnalyticsSummary, CheckResult, EndpointStats, ErrorEvent, LatencyTimeSeries, LogEntry,
  LoginResponse, MetricsSummary, MonitoredService, PageResponse, RequestSeriesResponse, ServiceRequest, SlowEndpointResponse,
  UptimeResponse, UserResponse,
} from './types';

export interface PageParams {
  page?: number;
  size?: number;
  sort?: string;
  direction?: 'asc' | 'desc';
}

function clean(params: Record<string, unknown>): Record<string, unknown> {
  const result: Record<string, unknown> = {};
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') {
      result[key] = value;
    }
  });
  return result;
}

export const authApi = {
  login: (username: string, password: string) =>
    client.post<LoginResponse>('/api/auth/login', { username, password }).then((r) => r.data),
  me: () => client.get<UserResponse>('/api/auth/me').then((r) => r.data),
};

export const serviceApi = {
  list: (params: PageParams & { q?: string; enabled?: boolean }) =>
    client.get<PageResponse<MonitoredService>>('/api/services', { params: clean({ ...params }) }).then((r) => r.data),
  all: () => client.get<MonitoredService[]>('/api/services/all').then((r) => r.data),
  get: (id: number) => client.get<MonitoredService>(`/api/services/${id}`).then((r) => r.data),
  create: (body: ServiceRequest) => client.post<MonitoredService>('/api/services', body).then((r) => r.data),
  update: (id: number, body: ServiceRequest) => client.put<MonitoredService>(`/api/services/${id}`, body).then((r) => r.data),
  remove: (id: number) => client.delete<void>(`/api/services/${id}`),
  checkNow: (id: number) => client.post<CheckResult>(`/api/services/${id}/check`).then((r) => r.data),
  checks: (id: number, params: PageParams) =>
    client.get<PageResponse<CheckResult>>(`/api/services/${id}/checks`, { params: clean({ ...params }) }).then((r) => r.data),
};

export const metricApi = {
  summary: (serviceId: number | undefined, hours: number) =>
    client.get<MetricsSummary>('/api/metrics/summary', { params: clean({ serviceId, hours }) }).then((r) => r.data),
  endpointStats: (serviceId: number | undefined, hours: number) =>
    client.get<EndpointStats[]>('/api/metrics/endpoint-stats', { params: clean({ serviceId, hours }) }).then((r) => r.data),
  slowEndpoints: (serviceId: number | undefined, hours: number, thresholdMs: number) =>
    client.get<SlowEndpointResponse>('/api/metrics/slow-endpoints', { params: clean({ serviceId, hours, thresholdMs }) }).then((r) => r.data),
  timeseries: (serviceId: number | undefined, endpoint: string | undefined, hours: number) =>
    client.get<LatencyTimeSeries>('/api/metrics/timeseries', { params: clean({ serviceId, endpoint, hours }) }).then((r) => r.data),
  endpoints: (serviceId: number | undefined) =>
    client.get<string[]>('/api/metrics/endpoints', { params: clean({ serviceId }) }).then((r) => r.data),
};

export interface ErrorQuery extends PageParams {
  serviceId?: number;
  minOccurrences?: number;
  from?: string;
  q?: string;
}

export const errorApi = {
  list: (params: ErrorQuery) =>
    client.get<PageResponse<ErrorEvent>>('/api/errors', { params: clean({ ...params }) }).then((r) => r.data),
};

export interface LogQuery extends PageParams {
  serviceId?: number;
  level?: string;
  from?: string;
  to?: string;
  q?: string;
}

export const logApi = {
  list: (params: LogQuery) =>
    client.get<PageResponse<LogEntry>>('/api/logs', { params: clean({ ...params }) }).then((r) => r.data),
};

export const alertApi = {
  list: (params: PageParams & { status?: string; serviceId?: number }) =>
    client.get<PageResponse<Alert>>('/api/alerts', { params: clean({ ...params }) }).then((r) => r.data),
  recent: () => client.get<Alert[]>('/api/alerts/recent').then((r) => r.data),
  acknowledge: (id: number) => client.post<Alert>(`/api/alerts/${id}/acknowledge`).then((r) => r.data),
  rules: () => client.get<AlertRule[]>('/api/alert-rules').then((r) => r.data),
  createRule: (body: AlertRuleRequest) => client.post<AlertRule>('/api/alert-rules', body).then((r) => r.data),
  updateRule: (id: number, body: AlertRuleRequest) => client.put<AlertRule>(`/api/alert-rules/${id}`, body).then((r) => r.data),
  deleteRule: (id: number) => client.delete<void>(`/api/alert-rules/${id}`),
};

export const analyticsApi = {
  summary: (hours: number) => client.get<AnalyticsSummary>('/api/analytics/summary', { params: { hours } }).then((r) => r.data),
  uptime: (days: number) => client.get<UptimeResponse>('/api/analytics/uptime', { params: { days } }).then((r) => r.data),
  requests: (hours: number) => client.get<RequestSeriesResponse>('/api/analytics/requests', { params: { hours } }).then((r) => r.data),
};
