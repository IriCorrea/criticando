import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError, getWhatsappStatus, wakeWhatsappGateway } from "../api/client";
import type { WhatsappGatewayStatus } from "../api/client";

const STARTING_POLL_INTERVAL_MS = 4000;
const MAX_POLL_ATTEMPTS = 45; // ~3 minutes cap for lightweight polling

export interface WhatsappGatewayState {
  status: WhatsappGatewayStatus | null;
  lastActivityAt: string | null;
  loading: boolean;
  waking: boolean;
  refreshing: boolean;
  polling: boolean;
  error: string | null;
  wake: () => Promise<void>;
  refresh: () => Promise<void>;
}

interface UseWhatsappGatewayOptions {
  token: string | null;
  autoWakeOnMount?: boolean;
  onUnauthorized?: () => void;
}

export function useWhatsappGateway({
  token,
  autoWakeOnMount = true,
  onUnauthorized,
}: UseWhatsappGatewayOptions): WhatsappGatewayState {
  const [status, setStatus] = useState<WhatsappGatewayStatus | null>(null);
  const [lastActivityAt, setLastActivityAt] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [waking, setWaking] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const autoWokeRef = useRef(false);
  const pollAttemptsRef = useRef(0);
  const mountedRef = useRef(true);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  const handleError = useCallback(
    (cause: unknown, fallbackMessage: string) => {
      if (!mountedRef.current) return;
      if (cause instanceof ApiError) {
        if (cause.status === 401) {
          onUnauthorized?.();
          return;
        }
        setError(cause.message || fallbackMessage);
      } else {
        setError(fallbackMessage);
      }
    },
    [onUnauthorized],
  );

  const wake = useCallback(async () => {
    if (!token) return;
    setWaking(true);
    setError(null);
    pollAttemptsRef.current = 0;

    try {
      const response = await wakeWhatsappGateway(token);
      if (!mountedRef.current) return;
      setStatus(response.status);
      setLastActivityAt(response.lastActivityAt ?? null);
    } catch (cause: unknown) {
      handleError(cause, "Não foi possível acordar o gateway do WhatsApp.");
    } finally {
      if (mountedRef.current) {
        setWaking(false);
      }
    }
  }, [handleError, token]);

  const refresh = useCallback(async () => {
    if (!token) return;
    setRefreshing(true);
    setError(null);

    try {
      const response = await getWhatsappStatus(token);
      if (!mountedRef.current) return;
      setStatus(response.status);
      setLastActivityAt(response.lastActivityAt ?? null);
      if (response.status !== "STARTING") {
        pollAttemptsRef.current = 0;
      }
    } catch (cause: unknown) {
      handleError(cause, "Não foi possível consultar o status do gateway do WhatsApp.");
    } finally {
      if (mountedRef.current) {
        setRefreshing(false);
      }
    }
  }, [handleError, token]);

  // Initial check + single auto-wake when entering /admin with gateway SLEEPING
  useEffect(() => {
    if (!token) {
      setStatus(null);
      setLastActivityAt(null);
      setError(null);
      autoWokeRef.current = false;
      return;
    }

    let cancelled = false;
    setLoading(true);
    setError(null);

    getWhatsappStatus(token)
      .then(async (response) => {
        if (cancelled || !mountedRef.current) return;
        setStatus(response.status);
        setLastActivityAt(response.lastActivityAt ?? null);

        if (response.status === "SLEEPING" && autoWakeOnMount && !autoWokeRef.current) {
          autoWokeRef.current = true;
          setWaking(true);
          try {
            const wakeResponse = await wakeWhatsappGateway(token);
            if (cancelled || !mountedRef.current) return;
            setStatus(wakeResponse.status);
            setLastActivityAt(wakeResponse.lastActivityAt ?? null);
          } catch (wakeCause: unknown) {
            if (!cancelled) {
              handleError(wakeCause, "Não foi possível acordar o gateway do WhatsApp.");
            }
          } finally {
            if (!cancelled && mountedRef.current) {
              setWaking(false);
            }
          }
        }
      })
      .catch((cause: unknown) => {
        if (!cancelled) {
          handleError(cause, "Não foi possível consultar o status do gateway do WhatsApp.");
        }
      })
      .finally(() => {
        if (!cancelled && mountedRef.current) {
          setLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [autoWakeOnMount, handleError, token]);

  // Lightweight polling while gateway is STARTING
  const polling = Boolean(token && status === "STARTING");

  useEffect(() => {
    if (!polling || !token) return;

    const timerId = window.setInterval(() => {
      if (pollAttemptsRef.current >= MAX_POLL_ATTEMPTS) {
        window.clearInterval(timerId);
        return;
      }
      pollAttemptsRef.current += 1;

      getWhatsappStatus(token)
        .then((response) => {
          if (!mountedRef.current) return;
          setStatus(response.status);
          setLastActivityAt(response.lastActivityAt ?? null);
          setError(null);
          if (response.status !== "STARTING") {
            pollAttemptsRef.current = 0;
          }
        })
        .catch((cause: unknown) => {
          if (cause instanceof ApiError && cause.status === 401) {
            onUnauthorized?.();
          }
        });
    }, STARTING_POLL_INTERVAL_MS);

    return () => {
      window.clearInterval(timerId);
    };
  }, [onUnauthorized, polling, token]);

  return {
    status,
    lastActivityAt,
    loading,
    waking,
    refreshing,
    polling,
    error,
    wake,
    refresh,
  };
}
