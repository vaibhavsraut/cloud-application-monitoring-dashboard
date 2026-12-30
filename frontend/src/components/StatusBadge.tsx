import type { ReactNode } from 'react';
import type { HealthStatus } from '../api/types';

export function StatusBadge({ status }: { status?: HealthStatus | null }) {
  if (!status) {
    return <span className="badge text-bg-secondary">UNKNOWN</span>;
  }
  const cls = status === 'UP' ? 'text-bg-success' : status === 'SLOW' ? 'text-bg-warning' : 'text-bg-danger';
  return <span className={`badge ${cls}`}>{status}</span>;
}

export function LevelBadge({ level }: { level: string }) {
  const map: Record<string, string> = {
    ERROR: 'text-bg-danger',
    WARN: 'text-bg-warning',
    INFO: 'text-bg-info',
    DEBUG: 'text-bg-secondary',
    TRACE: 'text-bg-light border',
  };
  return <span className={`badge ${map[level] ?? 'text-bg-secondary'}`}>{level}</span>;
}

export function SeverityBadge({ severity }: { severity: string }) {
  const cls = severity === 'CRITICAL' ? 'text-bg-danger' : severity === 'WARNING' ? 'text-bg-warning' : 'text-bg-info';
  return <span className={`badge ${cls}`}>{severity}</span>;
}

export function Loading({ label = 'Loading…' }: { label?: string }) {
  return (
    <div className="d-flex align-items-center gap-2 text-secondary py-4">
      <span className="spinner-border spinner-border-sm" aria-hidden="true" />
      <span>{label}</span>
    </div>
  );
}

export function ErrorAlert({ message, onRetry }: { message: string | null; onRetry?: () => void }) {
  if (!message) {
    return null;
  }
  return (
    <div className="alert alert-danger d-flex justify-content-between align-items-center" role="alert">
      <span>{message}</span>
      {onRetry && (
        <button type="button" className="btn btn-sm btn-outline-danger" onClick={onRetry}>
          Retry
        </button>
      )}
    </div>
  );
}

export function EmptyState({ title, children }: { title: string; children?: ReactNode }) {
  return (
    <div className="text-center text-secondary py-5">
      <div className="fw-semibold">{title}</div>
      {children && <div className="small mt-1">{children}</div>}
    </div>
  );
}

interface PaginationProps {
  page: number;
  totalPages: number;
  totalElements: number;
  onPageChange: (page: number) => void;
}

export function Pagination({ page, totalPages, totalElements, onPageChange }: PaginationProps) {
  if (totalElements === 0) {
    return null;
  }
  const from = page * 10 + 1;
  return (
    <div className="d-flex justify-content-between align-items-center mt-3 flex-wrap gap-2">
      <span className="small text-secondary">
        Page {totalPages === 0 ? 0 : page + 1} of {totalPages} · {totalElements.toLocaleString()} records
      </span>
      <div className="btn-group">
        <button type="button" className="btn btn-sm btn-outline-secondary" disabled={page <= 0} onClick={() => onPageChange(page - 1)}>
          Previous
        </button>
        <button type="button" className="btn btn-sm btn-outline-secondary" disabled={page + 1 >= totalPages} onClick={() => onPageChange(page + 1)}>
          Next
        </button>
      </div>
      <span className="visually-hidden">Records start at {from}</span>
    </div>
  );
}
