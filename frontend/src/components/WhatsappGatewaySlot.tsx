import { useEffect, useRef, useState } from "react";
import type { WhatsappGatewayState } from "../hooks/useWhatsappGateway";
import { AlertCircleIcon, PowerIcon, RefreshIcon } from "./Icons";

export interface WhatsappGatewaySlotProps {
  gateway: WhatsappGatewayState;
  className?: string;
}

function formatLastActivity(isoDate: string | null): string | null {
  if (!isoDate) return null;
  const parsed = new Date(isoDate);
  if (Number.isNaN(parsed.getTime())) return null;

  return new Intl.DateTimeFormat("pt-BR", {
    day: "2-digit",
    month: "short",
    hour: "2-digit",
    minute: "2-digit",
  }).format(parsed);
}

function getBadgeAppearance(gateway: WhatsappGatewayState) {
  if (gateway.status === "QR_PENDING") {
    return {
      label: "Aguardando QR Code",
      pillClass: "bg-[#fef3c7] text-[#92400e] border border-[#f59e0b]/40 hover:border-[#d97706]",
      dotClass: "bg-[#d97706] animate-pulse",
      showDot: true,
      heading: "Pareamento pendente (QR Code)",
      description:
        "Abra o WhatsApp no celular → Dispositivos conectados → Conectar dispositivo e escaneie o QR Code abaixo.",
    };
  }

  if (gateway.waking || gateway.status === "STARTING") {
    return {
      label: "Acordando gateway...",
      pillClass: "bg-parchment text-ink border border-transparent hover:border-line",
      dotClass: "bg-[#d9822b] animate-pulse",
      showDot: true,
      heading: "Gateway iniciando",
      description:
        "O container do WhatsApp está acordando. Atualizamos o status automaticamente a cada poucos segundos.",
    };
  }

  if (gateway.status === "READY") {
    return {
      label: "WhatsApp Conectado",
      pillClass: "bg-success-bg text-success-ink border border-transparent hover:border-success-ink/30",
      dotClass: "bg-success-ink",
      showDot: false,
      heading: "WhatsApp pronto para envios",
      description:
        "Figurinhas WebP e anúncios das conquistas estão prontos para serem disparados no grupo.",
    };
  }

  if (gateway.status === "SLEEPING") {
    return {
      label: "Gateway dormindo",
      pillClass: "bg-error-bg text-error-ink border border-transparent hover:border-error-ink/30",
      dotClass: "bg-error-ink",
      showDot: false,
      heading: "Gateway em modo econômico",
      description:
        "O container hiberna após 3 horas sem uso para manter o custo próximo a zero. Acorde-o antes de enviar figurinhas.",
    };
  }

  if (gateway.error) {
    return {
      label: "Gateway desconectado",
      pillClass: "bg-error-bg text-error-ink border border-transparent hover:border-error-ink/30",
      dotClass: "bg-error-ink",
      showDot: false,
      heading: "Gateway indisponível",
      description: gateway.error,
    };
  }

  return {
    label: "Consultando gateway...",
    pillClass: "bg-parchment text-subtle border border-transparent",
    dotClass: "bg-[#d9822b] animate-pulse",
    showDot: true,
    heading: "Verificando conexão",
    description: "Consultando o estado atual do container do gateway do WhatsApp.",
  };
}

/**
 * Interactive WhatsApp Gateway status pill + popover panel.
 * Integrates with GET /api/admin/whatsapp/status, POST /api/admin/whatsapp/wake,
 * and GET /api/admin/whatsapp/qr reflecting SLEEPING, STARTING, QR_PENDING, and READY states.
 */
export function WhatsappGatewaySlot({
  gateway,
  className = "",
}: WhatsappGatewaySlotProps) {
  const [open, setOpen] = useState(false);
  const containerRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!open) return;

    function handlePointerDown(event: MouseEvent) {
      if (
        containerRef.current &&
        !containerRef.current.contains(event.target as Node)
      ) {
        setOpen(false);
      }
    }

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        setOpen(false);
      }
    }

    document.addEventListener("mousedown", handlePointerDown);
    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("mousedown", handlePointerDown);
      document.removeEventListener("keydown", handleKeyDown);
    };
  }, [open]);

  const appearance = getBadgeAppearance(gateway);
  const formattedActivity = formatLastActivity(gateway.lastActivityAt);
  const isQrPending = gateway.status === "QR_PENDING";
  const canWake =
    !gateway.waking &&
    !gateway.loading &&
    gateway.status !== "READY" &&
    gateway.status !== "STARTING" &&
    gateway.status !== "QR_PENDING";

  return (
    <div ref={containerRef} data-slot="whatsapp-gateway" className={`relative inline-block ${className}`}>
      <button
        type="button"
        onClick={() => setOpen((prev) => !prev)}
        aria-expanded={open}
        aria-haspopup="dialog"
        aria-live="polite"
        className={`inline-flex h-[34px] items-center gap-2 rounded-full px-3 text-[12px] font-normal leading-[18px] whitespace-nowrap transition-colors ${appearance.pillClass}`}
      >
        {appearance.showDot && (
          <span
            aria-hidden="true"
            className={`h-2 w-2 shrink-0 rounded-full ${appearance.dotClass}`}
          />
        )}
        <span>{appearance.label}</span>
      </button>

      {open && (
        <div
          role="dialog"
          aria-label="Status do Gateway WhatsApp"
          className="absolute left-0 top-[calc(100%+8px)] z-40 flex w-[320px] max-w-[calc(100vw-40px)] flex-col gap-3 rounded-[12px] border border-line bg-surface p-4 shadow-paper"
        >
          <div className="flex items-start justify-between gap-2">
            <div className="flex flex-col gap-1">
              <span className="text-[11px] font-semibold uppercase tracking-wide text-accent">
                Gateway WhatsApp
              </span>
              <p className="text-[14px] font-semibold leading-[20px] text-ink">
                {appearance.heading}
              </p>
            </div>
            {gateway.status && (
              <span className="rounded-full bg-parchment px-2.5 py-0.5 font-mono text-[11px] text-subtle">
                {gateway.status}
              </span>
            )}
          </div>

          <p className="text-[12px] font-normal leading-[18px] text-muted">
            {appearance.description}
          </p>

          {isQrPending && (
            <div className="flex flex-col items-center gap-2 rounded-[10px] border border-line bg-white p-3">
              {gateway.qrDataUrl ? (
                <img
                  src={gateway.qrDataUrl}
                  alt="QR Code para pareamento do WhatsApp"
                  className="h-[220px] w-[220px] rounded-[6px] object-contain"
                />
              ) : (
                <p className="py-6 text-center text-[12px] text-subtle">
                  {gateway.qrLoading
                    ? "Carregando QR Code..."
                    : gateway.qrMessage || "Aguardando geração do QR Code..."}
                </p>
              )}
            </div>
          )}

          {formattedActivity && (
            <p className="text-[12px] font-normal leading-[18px] text-subtle">
              Última atividade:{" "}
              <span className="font-mono text-ink">{formattedActivity}</span>
            </p>
          )}

          {gateway.error && gateway.status !== null && (
            <div
              role="alert"
              className="flex items-start gap-2 rounded-[8px] bg-error-bg p-2.5 text-[12px] leading-[17px] text-error-ink"
            >
              <AlertCircleIcon className="mt-0.5 h-4 w-4 shrink-0" />
              <span>{gateway.error}</span>
            </div>
          )}

          <div className="flex flex-col gap-2 pt-1">
            {canWake && (
              <button
                type="button"
                onClick={() => void gateway.wake()}
                disabled={gateway.waking}
                className="inline-flex h-[42px] w-full items-center justify-center gap-2 rounded-[8px] bg-accent px-4 text-[13px] font-semibold leading-[18px] text-surface transition-colors hover:bg-accent-hover disabled:cursor-not-allowed disabled:opacity-60"
              >
                <PowerIcon className="h-[16px] w-[16px]" />
                <span>{gateway.waking ? "Acordando..." : "Acordar gateway"}</span>
              </button>
            )}

            <button
              type="button"
              onClick={() => void (isQrPending ? gateway.refreshQr() : gateway.refresh())}
              disabled={gateway.refreshing || gateway.qrLoading || gateway.loading}
              className="inline-flex h-[42px] w-full items-center justify-center gap-2 rounded-[8px] border border-line bg-nav px-4 text-[13px] font-semibold leading-[18px] text-accent transition-colors hover:border-accent disabled:cursor-not-allowed disabled:opacity-60"
            >
              <RefreshIcon
                className={`h-[16px] w-[16px] ${gateway.refreshing || gateway.qrLoading ? "animate-spin" : ""}`}
              />
              <span>
                {isQrPending
                  ? gateway.qrLoading
                    ? "Atualizando QR..."
                    : "Atualizar QR Code"
                  : gateway.refreshing
                    ? "Verificando..."
                    : "Verificar conexão"}
              </span>
            </button>
          </div>
        </div>
      )}
    </div>
  );
}

/**
 * Contextual inline bar rendered inside the narrator workspace whenever
 * the WhatsApp gateway is SLEEPING, STARTING, QR_PENDING, or returning an error.
 * Hidden automatically when READY to preserve the clean Figma desktop/mobile view.
 */
export function WhatsappGatewayBanner({ gateway }: { gateway: WhatsappGatewayState }) {
  if (gateway.loading || gateway.status === "READY") {
    return null;
  }

  if (gateway.status === null && !gateway.error && !gateway.waking) {
    return null;
  }

  const isQrPending = gateway.status === "QR_PENDING";
  const isStarting = !isQrPending && (gateway.waking || gateway.status === "STARTING");
  const isSleeping = gateway.status === "SLEEPING" && !gateway.waking;
  const formattedActivity = formatLastActivity(gateway.lastActivityAt);

  return (
    <section
      aria-live="polite"
      className={`flex flex-col justify-between gap-4 rounded-[12px] border p-4 sm:flex-row sm:items-center ${
        isQrPending
          ? "border-[#f59e0b]/40 bg-[#fffbeb] shadow-paper"
          : isStarting
            ? "border-line bg-surface shadow-paper"
            : "border-error-ink/20 bg-error-bg"
      }`}
    >
      <div className="flex items-start gap-3">
        {isQrPending ? (
          <span
            aria-hidden="true"
            className="mt-1.5 h-2.5 w-2.5 shrink-0 rounded-full bg-[#d97706] animate-pulse"
          />
        ) : isStarting ? (
          <span
            aria-hidden="true"
            className="mt-1.5 h-2.5 w-2.5 shrink-0 rounded-full bg-[#d9822b] animate-pulse"
          />
        ) : (
          <AlertCircleIcon className="mt-0.5 h-5 w-5 shrink-0 text-error-ink" />
        )}
        <div className="flex flex-col gap-1">
          <p
            className={`text-[14px] font-semibold leading-[20px] ${
              isQrPending ? "text-[#92400e]" : isStarting ? "text-ink" : "text-error-ink"
            }`}
          >
            {isQrPending
              ? "Pareamento do WhatsApp pendente — escaneie o QR Code"
              : isStarting
                ? "Acordando gateway do WhatsApp..."
                : isSleeping
                  ? "Gateway do WhatsApp está dormindo"
                  : "Gateway do WhatsApp desconectado"}
          </p>
          <p className="text-[13px] font-normal leading-[19px] text-subtle">
            {isQrPending
              ? "No celular, abra WhatsApp → Dispositivos conectados → Conectar dispositivo e aponte a câmera para o QR Code."
              : isStarting
                ? "Aguardando o container ficar pronto (verificação automática ativa)."
                : gateway.error
                  ? gateway.error
                  : "Acorde o container para garantir o envio imediato das figurinhas na sessão."}
            {formattedActivity ? ` · Última atividade: ${formattedActivity}` : ""}
          </p>
        </div>
      </div>

      {isQrPending && gateway.qrDataUrl && (
        <div className="flex shrink-0 items-center justify-center rounded-[10px] border border-line bg-white p-2">
          <img
            src={gateway.qrDataUrl}
            alt="QR Code para pareamento do WhatsApp"
            className="h-[148px] w-[148px] rounded-[4px] object-contain"
          />
        </div>
      )}

      <div className="flex shrink-0 flex-wrap items-center gap-2">
        {!isStarting && !isQrPending && (
          <button
            type="button"
            onClick={() => void gateway.wake()}
            disabled={gateway.waking}
            className="inline-flex h-[42px] items-center justify-center gap-2 rounded-[8px] bg-accent px-4 text-[13px] font-semibold text-surface transition-colors hover:bg-accent-hover disabled:opacity-60"
          >
            <PowerIcon className="h-[16px] w-[16px]" />
            <span>Acordar gateway</span>
          </button>
        )}
        <button
          type="button"
          onClick={() => void (isQrPending ? gateway.refreshQr() : gateway.refresh())}
          disabled={gateway.refreshing || gateway.qrLoading}
          className="inline-flex h-[42px] items-center justify-center gap-2 rounded-[8px] border border-line bg-nav px-4 text-[13px] font-semibold text-accent transition-colors hover:border-accent disabled:opacity-60"
        >
          <RefreshIcon
            className={`h-[16px] w-[16px] ${gateway.refreshing || gateway.qrLoading ? "animate-spin" : ""}`}
          />
          <span>{isQrPending ? "Atualizar QR Code" : "Verificar conexão"}</span>
        </button>
      </div>
    </section>
  );
}
