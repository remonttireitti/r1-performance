import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import {
  login as apiLogin,
  setTokenProvider,
  setUnauthorizedHandler,
  type User,
} from '../lib/api';

const TOKEN_KEY = 'r1mitari.token';
const EXPIRY_KEY = 'r1mitari.expiresAt';
const USER_KEY = 'r1mitari.user';

export interface AuthContextValue {
  user: User | null;
  token: string | null;
  isAuthenticated: boolean;
  isInitializing: boolean;
  login: (email: string, password: string) => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

function readStoredToken(): string | null {
  try {
    return window.localStorage.getItem(TOKEN_KEY);
  } catch {
    return null;
  }
}

function readStoredUser(): User | null {
  try {
    const raw = window.localStorage.getItem(USER_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as User;
    return parsed && typeof parsed.email === 'string' ? parsed : null;
  } catch {
    return null;
  }
}

function readStoredExpiry(): string | null {
  try {
    return window.localStorage.getItem(EXPIRY_KEY);
  } catch {
    return null;
  }
}

function clearStorage(): void {
  try {
    window.localStorage.removeItem(TOKEN_KEY);
    window.localStorage.removeItem(EXPIRY_KEY);
    window.localStorage.removeItem(USER_KEY);
  } catch {
    /* storage unavailable – ignore */
  }
}

export function AuthProvider({ children }: { children: ReactNode }): JSX.Element {
  const [token, setToken] = useState<string | null>(() => readStoredToken());
  const [user, setUser] = useState<User | null>(() => readStoredUser());
  const [isInitializing, setIsInitializing] = useState(true);

  const logout = useCallback(() => {
    clearStorage();
    setToken(null);
    setUser(null);
  }, []);

  // Provide the token to the API client and auto-log-out on 401 responses.
  useEffect(() => {
    setTokenProvider(() => token);
    setUnauthorizedHandler(() => logout());
  }, [token, logout]);

  // Drop an expired token on startup.
  useEffect(() => {
    const expiry = readStoredExpiry();
    if (expiry) {
      const expiresAt = new Date(expiry).getTime();
      if (Number.isFinite(expiresAt) && expiresAt <= Date.now()) {
        clearStorage();
        setToken(null);
        setUser(null);
      }
    }
    setIsInitializing(false);
  }, []);

  const login = useCallback(async (email: string, password: string) => {
    const result = await apiLogin(email, password);
    try {
      window.localStorage.setItem(TOKEN_KEY, result.token);
      window.localStorage.setItem(EXPIRY_KEY, result.expiresAt);
      window.localStorage.setItem(USER_KEY, JSON.stringify(result.user));
    } catch {
      /* storage unavailable – session stays in memory only */
    }
    setToken(result.token);
    setUser(result.user);
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      token,
      isAuthenticated: Boolean(token),
      isInitializing,
      login,
      logout,
    }),
    [user, token, isInitializing, login, logout],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return ctx;
}
