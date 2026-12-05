import { useEffect, useState } from "react";
import { getWhatsappStatus } from "../api/client";
import type { WhatsappGatewayStatus } from "../api/client";

export interface WhatsappGatewaySlotProps {
  token: string | null;
  className?: string;
}

const STATUS_BADGE_MAP: Record<
  WhatsappGatewayStatus,
  { label: string; badgeClass: string }
> = {
  READY: {
    label: "WhatsApp Conectado",
    badgeClass: "bg-success-bg text-success-ink",
  },
  STARTING: {
    label: "WhatsApp Iniciando...",
    badgeClass: "bg-warning-bg text-warning-ink",
  },
  SLEEPING: {
    label: "WhatsApp Dormindo",
    badgeClass: "bg-parchment text-subtle",
  },
};

/**
 * Modular slot for the WhatsApp Gateway status & wake-up controls.
 * Stage 4B keeps the compact status badge in the Figma topbar/mobile slot;
 * Stage 4C will expand this component with auto-wake, manual wake trigger,
 * polling, and detailed gateway lifecycle feedback.
 */
export function WhatsappGatewaySlot({ token, className = "" }: WhatsappGatewaySlotProps) {
  const [status, setStatus] = useState<WhatsappGatewayStatus | null>(null);
  const [unavailable, setUnavailable] = useState(false);

  useEffect(() => {
    if (!token) return;

    let active = true;
    setUnavailable(false);

    getWhatsappStatus(token)
      .then((result) => {
        if (active) {
          setStatus(result.status);
        }
      })
      .catch(() => {
        if (active) {
          setUnavailable(true);
        }
      });

    return () => {
      active = false;
    };
  }, [token]);

  const badge = status ? STATUS_BADGE_MAP[status] : null;
  const label = badge
    ? badge.label
    : unavailable
      ? "Gateway WhatsApp"
      : "Consultando WhatsApp...";
  const badgeClass = badge ? badge.badgeClass : "bg-parchment text-subtle";

  return (
    <div
      data-slot="whatsapp-gateway"
      aria-live="polite"
      className={`inline-flex h-[34px] items-center justify-center rounded-full px-3 text-[12px] font-normal leading-[18px] whitespace-nowrap ${badgeClass} ${className}`}
      title="Status do gateway do WhatsApp (controles completos na Etapa 4C)"
    >
      {label}
    </div>
  );
}
