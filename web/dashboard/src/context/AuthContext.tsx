import { createContext, useCallback, useContext, useState, type ReactNode } from 'react';
import { verifyCredentials } from '../api/client';

interface AuthState {
  username: string;
  authHeader: string;
}

interface AuthContextValue {
  user: string | null;
  authHeader: string | null;
  isAuthenticated: boolean;
  login: (username: string, password: string) => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

/**
 * Stores HTTP Basic credentials strictly in memory for the current tab session.
 * Passwords are never persisted to localStorage or sessionStorage.
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [auth, setAuth] = useState<AuthState | null>(null);

  const login = useCallback(async (username: string, password: string) => {
    const trimmed = username.trim();
    const header = await verifyCredentials(trimmed, password);
    setAuth({ username: trimmed, authHeader: header });
  }, []);

  const logout = useCallback(() => {
    setAuth(null);
  }, []);

  return (
    <AuthContext.Provider
      value={{
        user: auth?.username ?? null,
        authHeader: auth?.authHeader ?? null,
        isAuthenticated: auth !== null,
        login,
        logout,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return ctx;
}
