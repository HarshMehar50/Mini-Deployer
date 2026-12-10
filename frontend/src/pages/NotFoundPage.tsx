import { Link } from 'react-router';

export function NotFoundPage() {
  return (
    <div className="empty">
      <p className="strong">Page not found</p>
      <p className="muted small">There is nothing at this address.</p>
      <Link to="/" className="btn btn-secondary btn-sm">
        Back to projects
      </Link>
    </div>
  );
}
