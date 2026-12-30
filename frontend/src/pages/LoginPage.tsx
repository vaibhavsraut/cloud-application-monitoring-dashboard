import { useState, type FormEvent } from 'react';
import { Navigate, useNavigate, useSearchParams } from 'react-router-dom';
import { apiErrorMessage } from '../api/client';
import { useAuth } from '../auth/AuthContext';

export default function LoginPage() {
  const { user, login } = useAuth();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  if (user) {
    return <Navigate to="/" replace />;
  }

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      await login(username.trim(), password);
      navigate('/', { replace: true });
    } catch (err) {
      setError(apiErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="login-page">
      <div className="card login-card">
        <div className="card-body p-4">
          <div className="d-flex align-items-center gap-2 mb-3">
            <div className="brand-mark">CM</div>
            <div>
              <div className="fw-bold" style={{ fontSize: '1.1rem' }}>Cloud Monitor</div>
              <div className="text-secondary" style={{ fontSize: '0.8rem' }}>Application monitoring dashboard</div>
            </div>
          </div>
          {searchParams.get('expired') && !error && (
            <div className="alert alert-warning py-2 small">Your session has expired. Please sign in again.</div>
          )}
          {error && <div className="alert alert-danger py-2 small">{error}</div>}
          <form onSubmit={handleSubmit} noValidate>
            <div className="mb-3">
              <label className="form-label fw-semibold" htmlFor="username">Username</label>
              <input
                id="username"
                className="form-control"
                autoComplete="username"
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                required
              />
            </div>
            <div className="mb-3">
              <label className="form-label fw-semibold" htmlFor="password">Password</label>
              <input
                id="password"
                type="password"
                className="form-control"
                autoComplete="current-password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                required
              />
            </div>
            <button type="submit" className="btn btn-primary w-100" disabled={submitting}>
              {submitting ? 'Signing in…' : 'Sign in'}
            </button>
          </form>
          <div className="demo-box mt-4">
            <div className="fw-semibold mb-1">Demo accounts (seed data)</div>
            <div>Admin: <span className="mono">admin</span> / <span className="mono">admin123</span> — full access</div>
            <div>Viewer: <span className="mono">viewer</span> / <span className="mono">viewer123</span> — read only</div>
          </div>
        </div>
      </div>
    </div>
  );
}
