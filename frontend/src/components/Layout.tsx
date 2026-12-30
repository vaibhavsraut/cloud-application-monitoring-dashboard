import { NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';

const NAV_ITEMS = [
  { to: '/', label: 'Dashboard', icon: '▦', end: true },
  { to: '/applications', label: 'Applications', icon: '◉' },
  { to: '/latency', label: 'Latency', icon: '◷' },
  { to: '/errors', label: 'Errors', icon: '⚠' },
  { to: '/logs', label: 'Logs', icon: '≡' },
  { to: '/alerts', label: 'Alerts', icon: '🔔' },
  { to: '/analytics', label: 'Analytics', icon: '↗' },
];

export default function Layout() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();

  const handleLogout = () => {
    logout();
    navigate('/login');
  };

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <div className="brand">
          <div className="brand-mark">CM</div>
          <div>
            <div className="brand-title">Cloud Monitor</div>
            <div className="brand-sub">Application monitoring</div>
          </div>
        </div>
        <nav className="nav flex-column gap-1">
          {NAV_ITEMS.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.end}
              className={({ isActive }) => `side-link ${isActive ? 'active' : ''}`}
            >
              <span aria-hidden="true" className="side-icon">{item.icon}</span>
              {item.label}
            </NavLink>
          ))}
        </nav>
        <div className="sidebar-footer">
          <div className="small text-uppercase text-secondary-emphasis">Signed in as</div>
          <div className="fw-semibold text-white">{user?.username}</div>
          <div className="d-flex align-items-center justify-content-between mt-2">
            <span className={`badge ${user?.role === 'ADMIN' ? 'text-bg-primary' : 'text-bg-secondary'}`}>{user?.role}</span>
            <button type="button" className="btn btn-sm btn-outline-light" onClick={handleLogout}>
              Sign out
            </button>
          </div>
        </div>
      </aside>
      <main className="main-area">
        <div className="content-wrap">
          <Outlet />
        </div>
      </main>
    </div>
  );
}
