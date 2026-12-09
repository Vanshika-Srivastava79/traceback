import { useState, type ReactNode } from 'react';
import { NavLink } from 'react-router-dom';
import { Activity, AlertTriangle, LogOut, Menu, RefreshCw, X } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { Button } from './ui/Button';

interface LayoutProps {
  title: string;
  subtitle?: string;
  onRefresh?: () => void;
  refreshing?: boolean;
  actions?: ReactNode;
  children: ReactNode;
}

export function Layout({
  title,
  subtitle,
  onRefresh,
  refreshing = false,
  actions,
  children,
}: LayoutProps) {
  const { user, logout } = useAuth();
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  return (
    <div className="app-shell">
      <aside className={`sidebar ${mobileMenuOpen ? 'mobile-open' : ''}`} aria-label="Sidebar">
        <div className="sidebar-brand">
          <span className="brand-mark">TB</span>
          <span>TraceBack</span>
          {mobileMenuOpen && (
            <button
              type="button"
              className="btn btn-ghost"
              style={{ marginLeft: 'auto', padding: 4 }}
              onClick={() => setMobileMenuOpen(false)}
              aria-label="Close navigation"
            >
              <X size={16} />
            </button>
          )}
        </div>

        <nav className="sidebar-nav">
          <div className="nav-section-label">Monitor</div>
          <NavLink
            to="/"
            end
            className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}
            onClick={() => setMobileMenuOpen(false)}
          >
            <Activity size={16} />
            <span>Overview</span>
          </NavLink>
          <NavLink
            to="/incidents"
            className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}
            onClick={() => setMobileMenuOpen(false)}
          >
            <AlertTriangle size={16} />
            <span>Incidents</span>
          </NavLink>
        </nav>

        <div className="sidebar-footer">
          <div className="user-pill">
            <span className="user-avatar">{(user || 'A').slice(0, 1).toUpperCase()}</span>
            <span className="user-name">{user || 'Admin'}</span>
          </div>
          <Button
            variant="ghost"
            onClick={logout}
            title="Sign out"
            aria-label="Sign out"
            style={{ padding: '5px 8px' }}
          >
            <LogOut size={15} />
          </Button>
        </div>
      </aside>

      <div className="main-area">
        <header className="topbar">
          <div className="topbar-left">
            <button
              type="button"
              className="mobile-menu-btn"
              onClick={() => setMobileMenuOpen((v) => !v)}
              aria-label="Open navigation"
            >
              <Menu size={18} />
            </button>
            <div>
              <h1 className="topbar-title">{title}</h1>
              {subtitle && (
                <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>{subtitle}</div>
              )}
            </div>
          </div>

          <div className="topbar-actions">
            {actions}
            {onRefresh && (
              <Button variant="secondary" onClick={onRefresh} loading={refreshing}>
                {!refreshing && <RefreshCw size={14} />}
                <span>Refresh</span>
              </Button>
            )}
          </div>
        </header>

        <main className="page-content">{children}</main>
      </div>
    </div>
  );
}
