import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link } from 'react-router';
import { ArrowLeft, Trash2 } from 'lucide-react';
import { api, errorText } from '../api';
import { CopyButton } from '../components/CopyButton';
import { useSystem } from '../components/Layout';
import { useToast } from '../components/Toast';
import { fullDate, timeAgo } from '../lib/format';
import { useDocumentTitle } from '../lib/hooks';
import type { ApiToken } from '../types';

export function TokensPage() {
  useDocumentTitle('API tokens');
  const toast = useToast();
  const system = useSystem();
  const [tokens, setTokens] = useState<ApiToken[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [name, setName] = useState('');
  const [days, setDays] = useState('90');
  const [busy, setBusy] = useState(false);
  const [secret, setSecret] = useState<string | null>(null);

  const load = useCallback(() => {
    api
      .listTokens()
      .then((t) => {
        setTokens(t);
        setError(null);
      })
      .catch((e) => setError(errorText(e)));
  }, []);
  useEffect(load, [load]);

  const create = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    try {
      const created = await api.createToken(name.trim(), days ? Number(days) : null);
      setSecret(created.secret);
      setName('');
      load();
    } catch (err) {
      toast.error(errorText(err));
    } finally {
      setBusy(false);
    }
  };

  const revoke = async (t: ApiToken) => {
    if (!window.confirm(`Revoke "${t.name}"? Anything using it stops working immediately.`)) return;
    try {
      await api.revokeToken(t.id);
      toast.success('Token revoked');
      load();
    } catch (err) {
      toast.error(errorText(err));
    }
  };

  const example = `curl -H "Authorization: Bearer $MINIS3_TOKEN" -F "file=@site.zip" ${
    system?.appOrigin ?? 'http://localhost:8085'
  }/api/projects/<project-id>/deployments`;

  return (
    <>
      <Link to="/" className="back-link muted small">
        <ArrowLeft size={14} /> Projects
      </Link>
      <div className="page-head">
        <div>
          <h1>API tokens</h1>
          <p className="muted">Let scripts and CI deploy as you. A token can access all of your projects.</p>
        </div>
      </div>

      <div className="stack-lg">
        {secret && (
          <div className="card settings-body">
            <h3>Copy your new token now</h3>
            <p className="muted small">You won't be able to see it again.</p>
            <div className="row gap-sm">
              <code className="secret">{secret}</code>
              <CopyButton text={secret} label="Copy token" />
            </div>
            <div>
              <button className="btn btn-secondary btn-sm" onClick={() => setSecret(null)}>
                Done
              </button>
            </div>
          </div>
        )}

        <form className="card token-form" onSubmit={create}>
          <label className="field grow">
            <span>Name</span>
            <input value={name} maxLength={100} placeholder="GitHub Actions" onChange={(e) => setName(e.target.value)} />
          </label>
          <label className="field">
            <span>Expires</span>
            <select value={days} onChange={(e) => setDays(e.target.value)}>
              <option value="30">In 30 days</option>
              <option value="90">In 90 days</option>
              <option value="365">In 1 year</option>
              <option value="">Never</option>
            </select>
          </label>
          <button className="btn btn-primary" disabled={busy || !name.trim()}>
            Create token
          </button>
        </form>

        {error && <p className="form-error">{error}</p>}
        {tokens && tokens.length > 0 && (
          <ul className="deployments card">
            {tokens.map((t) => (
              <li key={t.id} className="deployment">
                <div className="deployment-row token-row">
                  <span className="strong truncate">{t.name}</span>
                  <span className="mono muted grow">{t.hint}…</span>
                  <span className="muted small hide-sm">{t.lastUsedAt ? `Used ${timeAgo(t.lastUsedAt)}` : 'Never used'}</span>
                  <span className="muted small" title={fullDate(t.expiresAt)}>
                    {expiry(t)}
                  </span>
                  <button
                    className="icon-btn icon-btn-danger"
                    title="Revoke token"
                    aria-label={`Revoke ${t.name}`}
                    onClick={() => void revoke(t)}
                  >
                    <Trash2 size={15} />
                  </button>
                </div>
              </li>
            ))}
          </ul>
        )}
        {tokens?.length === 0 && <p className="muted center">No tokens yet.</p>}

        <div className="stack">
          <p className="muted small">Deploy a zip from the command line:</p>
          <pre className="logs">{example}</pre>
        </div>
      </div>
    </>
  );
}

function expiry(t: ApiToken): string {
  if (!t.expiresAt) return 'No expiry';
  const expired = new Date(t.expiresAt).getTime() <= Date.now();
  return expired ? 'Expired' : `Expires ${new Date(t.expiresAt).toLocaleDateString()}`;
}
