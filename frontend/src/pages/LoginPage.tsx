import { useState, type FormEvent } from 'react';
import { api, errorText } from '../api';
import { Logo } from '../components/Logo';
import { useDocumentTitle } from '../lib/hooks';
import type { User } from '../types';

interface Props {
  /** No account exists yet: this is first-time setup. */
  firstRun: boolean;
  registrationOpen: boolean;
  onLoggedIn: (user: User) => void;
}

export function LoginPage({ firstRun, registrationOpen, onLoggedIn }: Props) {
  const [registering, setRegistering] = useState(firstRun);
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  useDocumentTitle(registering ? 'Create account' : 'Log in');

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      onLoggedIn(await (registering ? api.register(username, password) : api.login(username, password)));
    } catch (err) {
      setError(errorText(err));
      setBusy(false);
    }
  };

  return (
    <div className="auth-page">
      <form className="card auth-card stack" onSubmit={submit}>
        <div className="brand">
          <Logo />
          <span>miniS3</span>
        </div>
        <div>
          <h2>{registering ? 'Create your account' : 'Log in'}</h2>
          {firstRun && (
            <p className="muted small">This is the first account on this server. It will own any existing projects.</p>
          )}
        </div>
        <label className="field">
          <span>Username</span>
          <input
            autoFocus
            required
            autoComplete="username"
            autoCapitalize="none"
            value={username}
            onChange={(e) => setUsername(e.target.value)}
          />
        </label>
        <label className="field">
          <span>Password</span>
          <input
            type="password"
            required
            minLength={registering ? 8 : undefined}
            autoComplete={registering ? 'new-password' : 'current-password'}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
          {registering && <small className="muted">At least 8 characters.</small>}
        </label>
        {error && <p className="form-error">{error}</p>}
        <button className="btn btn-primary" disabled={busy || !username.trim() || !password}>
          {registering ? 'Create account' : 'Log in'}
        </button>
        {registrationOpen && !firstRun && (
          <button
            type="button"
            className="btn btn-ghost btn-sm"
            onClick={() => {
              setRegistering(!registering);
              setError(null);
            }}
          >
            {registering ? 'I already have an account' : 'Create an account'}
          </button>
        )}
      </form>
    </div>
  );
}
