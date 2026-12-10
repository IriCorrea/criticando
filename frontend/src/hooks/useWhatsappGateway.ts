import { useCallback, useEffect, useRef, useState } from "react";
import {
  ApiError,
  getWhatsappPairingQr,
  getWhatsappStatus,
  wakeWhatsappGateway,
} from "../api/client";
import type { WhatsappGatewayStatus } from "../api/client";

const STARTING_POLL_INTERVAL_MS = 4000;
const QR_PENDING_POLL_INTERVAL_MS = 6000;
const MAX_STARTING_POLL_ATTEMPTS = 45; // ~3 minutes cap while container boots
const MAX_QR_POLL_ATTEMPTS = 60; // ~6 minutes cap while user scans QR

export interface WhatsappGatewayState {
  status: WhatsappGatewayStatus | null;
  lastActivityAt: string | null;
  qrDataUrl: string | null;
  qrUpdatedAt: string | null;
  qrMessage: string | null;
  qrLoading: boolean;
  loading: boolean;
  waking: boolean;
  refreshing: boolean;
  polling: boolean;
  error: string | null;
  wake: () => Promise<void>;
  refresh: () => Promise<void>;
  refreshQr: () => Promise<void>;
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
  const [qrDataUrl, setQrDataUrl] = useState<string | null>(null);
  const [qrUpdatedAt, setQrUpdatedAt] = useState<string | null>(null);
  const [qrMessage, setQrMessage] = useState<string | null>(null);
  const [qrLoading, setQrLoading] = useState(false);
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

  const clearQr = useCallback(() => {
    setQrDataUrl(null);
    setQrUpdatedAt(null);
    setQrMessage(null);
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

  const fetchPairingQr = useCallback(
    async (silent = false) => {
      if (!token) return;
      if (!silent) {
        setQrLoading(true);
      }
      try {
        const qrResponse = await getWhatsappPairingQr(token);
        if (!mountedRef.current) return;
        setStatus(qrResponse.status);
        setQrMessage(qrResponse.message ?? null);
        if (qrResponse.qrAvailable && qrResponse.qrDataUrl && !qrResponse.connected) {
          setQrDataUrl(qrResponse.qrDataUrl);
          setQrUpdatedAt(qrResponse.updatedAt ?? null);
        } else {
          setQrDataUrl(null);
          setQrUpdatedAt(null);
        }
        setError(null);
      } catch (cause: unknown) {
        if (!silent) {
          handleError(cause, "Não foi possível obter o QR Code do gateway do WhatsApp.");
        } else if (cause instanceof ApiError && cause.status === 401) {
          onUnauthorized?.();
        }
      } finally {
        if (!silent && mountedRef.current) {
          setQrLoading(false);
        }
      }
    },
    [handleError, onUnauthorized, token],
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
      if (response.status === "QR_PENDING") {
        await fetchPairingQr(false);
      } else if (response.status !== "STARTING") {
        clearQr();
      }
    } catch (cause: unknown) {
      handleError(cause, "Não foi possível acordar o gateway do WhatsApp.");
    } finally {
      if (mountedRef.current) {
        setWaking(false);
      }
    }
  }, [clearQr, fetchPairingQr, handleError, token]);

  const refresh = useCallback(async () => {
    if (!token) return;
    setRefreshing(true);
    setError(null);

    try {
      const response = await getWhatsappStatus(token);
      if (!mountedRef.current) return;
      setStatus(response.status);
      setLastActivityAt(response.lastActivityAt ?? null);
      if (response.status === "QR_PENDING") {
        await fetchPairingQr(false);
      } else {
        clearQr();
      }
      if (response.status !== "STARTING" && response.status !== "QR_PENDING") {
        pollAttemptsRef.current = 0;
      }
    } catch (cause: unknown) {
      handleError(cause, "Não foi possível consultar o status do gateway do WhatsApp.");
    } finally {
      if (mountedRef.current) {
        setRefreshing(false);
      }
    }
  }, [clearQr, fetchPairingQr, handleError, token]);

  const refreshQr = useCallback(async () => {
    await fetchPairingQr(false);
  }, [fetchPairingQr]);

  // Initial check + single auto-wake when entering /admin with gateway SLEEPING
  useEffect(() => {
    if (!token) {
      setStatus(null);
      setLastActivityAt(null);
      clearQr();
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

        if (response.status === "QR_PENDING") {
          await fetchPairingQr(false);
          return;
        }

        if (response.status === "SLEEPING" && autoWakeOnMount && !autoWokeRef.current) {
          autoWokeRef.current = true;
          setWaking(true);
          try {
            const wakeResponse = await wakeWhatsappGateway(token);
            if (cancelled || !mountedRef.current) return;
            setStatus(wakeResponse.status);
            setLastActivityAt(wakeResponse.lastActivityAt ?? null);
            if (wakeResponse.status === "QR_PENDING") {
              await fetchPairingQr(false);
            }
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
  }, [autoWakeOnMount, clearQr, fetchPairingQr, handleError, token]);

  // Automatically fetch QR whenever status transitions into QR_PENDING without a QR loaded yet
  useEffect(() => {
    if (token && status === "QR_PENDING" && !qrDataUrl && !qrLoading) {
      void fetchPairingQr(false);
    }
    if (status === "READY" || status === "SLEEPING") {
      clearQr();
    }
  }, [clearQr, fetchPairingQr, qrDataUrl, qrLoading, status, token]);

  // Lightweight polling while gateway is STARTING or waiting for QR pairing (QR_PENDING)
  const polling = Boolean(token && (status === "STARTING" || status === "QR_PENDING"));

  useEffect(() => {
    if (!polling || !token || !status) return;

    pollAttemptsRef.current = 0;
    const isQrPending = status === "QR_PENDING";
    const intervalMs = isQrPending ? QR_PENDING_POLL_INTERVAL_MS : STARTING_POLL_INTERVAL_MS;
    const maxAttempts = isQrPending ? MAX_QR_POLL_ATTEMPTS : MAX_STARTING_POLL_ATTEMPTS;

    const timerId = window.setInterval(() => {
      if (pollAttemptsRef.current >= maxAttempts) {
        window.clearInterval(timerId);
        return;
      }
      pollAttemptsRef.current += 1;

      if (isQrPending) {
        void fetchPairingQr(true);
        return;
      }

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
    }, intervalMs);

    return () => {
      window.clearInterval(timerId);
    };
  }, [fetchPairingQr, onUnauthorized, polling, status, token]);

  return {
    status,
    lastActivityAt,
    qrDataUrl,
    qrUpdatedAt,
    qrMessage,
    qrLoading,
    loading,
    waking,
    refreshing,
    polling,
    error,
    wake,
    refresh,
    refreshQr,
  };
}
