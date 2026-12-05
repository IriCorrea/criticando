import { createContext, useContext, useMemo, useState } from "react";
import type { ReactNode } from "react";

const SESSION_STORAGE_KEY = "criticando.google-id-token";

export interface SessionUser {
  name: string;
  email: string | null;
  picture: string | null;
}

interface SessionContextValue {
  token: string | null;
  user: SessionUser | null;
  isAuthenticated: boolean;
  signIn: (token: string) => void;
  signOut: () => void;
}

const SessionContext = createContext<SessionContextValue | null>(null);

function getStoredToken(): string | null {
  return window.localStorage.getItem(SESSION_STORAGE_KEY);
}

function decodeDisplayUser(token: string | null): SessionUser | null {
  if (!token) return null;

  try {
    const [, payloadSegment] = token.split(".");
    if (!payloadSegment) {
      return { name: "Narrador", email: null, picture: null };
    }

    const base64 = payloadSegment.replace(/-/g, "+").replace(/_/g, "/");
    const padded = base64.padEnd(base64.length + ((4 - (base64.length % 4)) % 4), "=");
    const binary = window.atob(padded);
    const bytes = Uint8Array.from(binary, (char) => char.charCodeAt(0));
    const json = new TextDecoder().decode(bytes);
    const claims = JSON.parse(json) as {
      given_name?: string;
      name?: string;
      email?: string;
      picture?: string;
    };

    const name =
      claims.given_name?.trim() ||
      claims.name?.trim() ||
      claims.email?.split("@")[0] ||
      "Narrador";

    return {
      name,
      email: claims.email ?? null,
      picture: claims.picture ?? null,
    };
  } catch {
    return { name: "Narrador", email: null, picture: null };
  }
}

export function SessionProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(getStoredToken);

  const value = useMemo<SessionContextValue>(
    () => ({
      token,
      user: decodeDisplayUser(token),
      isAuthenticated: token !== null,
      signIn: (idToken) => {
        window.localStorage.setItem(SESSION_STORAGE_KEY, idToken);
        setToken(idToken);
      },
      signOut: () => {
        window.localStorage.removeItem(SESSION_STORAGE_KEY);
        setToken(null);
      },
    }),
    [token],
  );

  return <SessionContext.Provider value={value}>{children}</SessionContext.Provider>;
}

export function useSession(): SessionContextValue {
  const context = useContext(SessionContext);
  if (!context) {
    throw new Error("useSession must be used within a SessionProvider");
  }
  return context;
}
