export type HealthStatus = 'UP' | 'DOWN' | 'SLOW';
export type AlertStatus = 'OPEN' | 'ACKNOWLEDGED';
export type RuleType = 'LATENCY' | 'ERROR_RATE' | 'SERVICE_DOWN';
export type LogLevel = 'TRACE' | 'DEBUG' | 'INFO' | 'WARN' | 'ERROR';
export type Role = 'ADMIN' | 'VIEWER';

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
  sort?: string | null;
}

export interface ErrorResponse {
  timestamp: string;
  status: number;
  error: string;
  message: string;
  path: string;
  fieldErrors?: Record<string, string>;
}

export interface LoginResponse {
  token: string;
  tokenType: string;
  expiresInSeconds: number;
  username: string;
  role: Role;
}

export interface UserResponse {
  id: number;
  username: string;
  role: Role;
}

export interface MonitoredService {
  id: number;
  name: string;
  baseUrl: string;
  healthPath: string;
  checkIntervalSeconds: number;
  slowThresholdMs: number;
  expectedStatus: number;
  enabled: boolean;
  lastStatus?: HealthStatus | null;
  lastCheckedAt?: string | null;
  lastResponseTimeMs?: number | null;
  createdAt: string;
  updatedAt: string;
}

export interface ServiceRequest {
  name: string;
  baseUrl: string;
  healthPath: string;
  checkIntervalSeconds: number;
  slowThresholdMs: number;
  expectedStatus: number;
  enabled: boolean;
}

export interface CheckResult {
  id: number;
  serviceId: number;
  serviceName: string;
  status: HealthStatus;
  statusCode?: number | null;
  responseTimeMs: number;
  errorMessage?: string | null;
  checkedAt: string;
}

export interface MetricsSummary {
  totalRequests: number;
  totalErrors: number;
  errorRate: number;
  averageMs: number;
  p50Ms: number;
  p95Ms: number;
  maxMs: number;
  windowHours: number;
}

export interface EndpointStats {
  serviceId: number;
  serviceName: string;
  endpoint: string;
  requests: number;
  errors: number;
  averageMs: number;
  p50Ms: number;
  p95Ms: number;
  maxMs: number;
}

export interface SlowEndpointResponse {
  endpoints: EndpointStats[];
  thresholdMs: number;
}

export interface TimeSeriesPoint {
  timestamp: string;
  value: number;
  requests: number;
  errors: number;
}

export interface LatencyTimeSeries {
  bucket: string;
  points: TimeSeriesPoint[];
}

export interface ErrorEvent {
  id: number;
  serviceId: number;
  serviceName: string;
  fingerprint: string;
  exceptionType: string;
  message: string;
  stackTraceSnippet?: string | null;
  occurrenceCount: number;
  firstSeen: string;
  lastSeen: string;
}

export interface LogEntry {
  id: number;
  serviceId: number;
  serviceName: string;
  level: LogLevel;
  loggerName: string;
  message: string;
  loggedAt: string;
}

export interface AlertRule {
  id: number;
  name: string;
  serviceId?: number | null;
  serviceName?: string | null;
  ruleType: RuleType;
  thresholdValue: number;
  windowMinutes: number;
  severity: string;
  enabled: boolean;
  createdAt: string;
}

export interface AlertRuleRequest {
  name: string;
  serviceId: number | null;
  ruleType: RuleType;
  thresholdValue: number;
  windowMinutes: number;
  severity: string;
  enabled: boolean;
}

export interface Alert {
  id: number;
  ruleId: number;
  ruleName: string;
  ruleType: RuleType;
  serviceId?: number | null;
  serviceName?: string | null;
  message: string;
  metricValue: number;
  severity: string;
  status: AlertStatus;
  triggeredAt: string;
  acknowledgedAt?: string | null;
  acknowledgedBy?: string | null;
}

export interface AnalyticsSummary {
  totalServices: number;
  enabledServices: number;
  servicesUp: number;
  servicesDown: number;
  servicesSlow: number;
  windowHours: number;
  requests: number;
  failedRequests: number;
  errorRatePercent: number;
  averageResponseTimeMs: number;
  p95ResponseTimeMs: number;
  uptimePercent?: number | null;
  errorEvents: number;
  errorOccurrences: number;
  openAlerts: number;
  acknowledgedAlerts: number;
}

export interface DailyUptimeRow {
  day: string;
  totalChecks: number;
  upChecks: number;
  slowChecks: number;
  downChecks: number;
  uptimePercent: number;
}

export interface ServiceUptime {
  serviceId: number;
  serviceName: string;
  days: DailyUptimeRow[];
  uptimePercent: number;
}

export interface UptimeResponse {
  days: number;
  services: ServiceUptime[];
}

export interface RequestSeriesPoint {
  bucket: string;
  requests: number;
  errors: number;
  averageMs: number;
}

export interface RequestSeriesResponse {
  hours: number;
  points: RequestSeriesPoint[];
}
