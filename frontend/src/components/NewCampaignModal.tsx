import { useEffect, useMemo, useState } from "react";
import type { FormEvent } from "react";
import { ApiError, createCampaign } from "../api/client";
import type { CampaignResponse } from "../api/client";
import {
  AlertCircleIcon,
  ArrowLeftIcon,
  CheckIcon,
  CopyIcon,
  SendIcon,
} from "./Icons";

interface NewCampaignModalProps {
  token: string;
  onClose: () => void;
  onCreated: (campaign: CampaignResponse) => void;
  onUnauthorized: () => void;
}

function buildSlugPreview(name: string): string {
  const normalized = name
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "");

  return normalized || "sua-campanha";
}

export function NewCampaignModal({
  token,
  onClose,
  onCreated,
  onUnauthorized,
}: NewCampaignModalProps) {
  const [name, setName] = useState("");
  const [whatsappTarget, setWhatsappTarget] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [copiedPreview, setCopiedPreview] = useState(false);

  useEffect(() => {
    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape" && !submitting) {
        onClose();
      }
    }

    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [onClose, submitting]);

  const slugPreview = useMemo(() => buildSlugPreview(name), [name]);
  const muralPreviewUrl = `${window.location.origin}/mural/${slugPreview}`;
  const displayHost = window.location.host || "criticando.app";

  async function handleCopyPreview() {
    try {
      await navigator.clipboard.writeText(muralPreviewUrl);
      setCopiedPreview(true);
      window.setTimeout(() => setCopiedPreview(false), 2000);
    } catch {
      setCopiedPreview(false);
    }
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);

    const trimmedName = name.trim();
    const trimmedTarget = whatsappTarget.trim();

    if (!trimmedName) {
      setError("Informe o nome da campanha.");
      return;
    }
    if (trimmedName.length > 120) {
      setError("O nome da campanha deve ter no máximo 120 caracteres.");
      return;
    }
    if (trimmedTarget.length < 3 || trimmedTarget.length > 120) {
      setError("Informe um destino no WhatsApp válido (entre 3 e 120 caracteres).");
      return;
    }

    setSubmitting(true);
    try {
      const created = await createCampaign(token, {
        name: trimmedName,
        whatsappTarget: trimmedTarget,
      });
      onCreated(created);
    } catch (cause: unknown) {
      if (cause instanceof ApiError) {
        if (cause.status === 401) {
          onUnauthorized();
          return;
        }
        if (cause.status === 400) {
          setError(cause.message || "Verifique os dados informados para criar a campanha.");
        } else if (cause.status === 403) {
          setError("Você não tem permissão para criar campanhas.");
        } else {
          setError(cause.message);
        }
      } else {
        setError("Não foi possível criar a campanha. Tente novamente.");
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="new-campaign-title"
      className="fixed inset-0 z-50 flex flex-col overflow-y-auto paper-grid-bg text-ink"
    >
      <header className="sticky top-0 z-10 flex h-[84px] shrink-0 items-center justify-between bg-surface px-5 md:h-[92px] md:px-6">
        <div className="flex items-center gap-3">
          <img src="/mascot-d20.png" alt="" className="h-10 w-10 object-contain" />
          <span className="font-brand text-[28px] font-semibold leading-[31px] text-accent">
            Criticando
          </span>
        </div>
        <button
          type="button"
          onClick={onClose}
          disabled={submitting}
          className="inline-flex h-[44px] items-center justify-center rounded-[8px] px-3 text-[14px] font-semibold leading-[20px] text-accent transition-colors hover:bg-parchment/60 disabled:opacity-50"
        >
          Fechar
        </button>
      </header>

      <main className="mx-auto flex w-full max-w-[1440px] flex-1 flex-col items-center gap-6 px-5 py-8 md:px-12 md:py-12">
        <button
          type="button"
          onClick={onClose}
          disabled={submitting}
          className="inline-flex items-center gap-2 text-[12px] font-normal leading-[18px] text-accent transition-opacity hover:opacity-80 disabled:opacity-50"
        >
          <ArrowLeftIcon className="h-3.5 w-3.5" />
          <span>Voltar ao Portal do Narrador</span>
        </button>

        <form
          onSubmit={handleSubmit}
          noValidate
          className="flex w-full max-w-[560px] flex-col gap-5 rounded-[12px] border border-line bg-surface p-6 shadow-paper"
        >
          <div className="flex flex-col gap-2">
            <h2
              id="new-campaign-title"
              className="font-display text-[28px] font-semibold leading-[35px] text-ink"
            >
              Nova campanha
            </h2>
            <p className="text-[14px] font-normal leading-[21px] text-muted">
              Uma nova mesa, um novo caderno de histórias.
            </p>
          </div>

          <div className="flex flex-col gap-2">
            <label
              htmlFor="campaign-name"
              className="text-[14px] font-semibold leading-[20px] text-ink"
            >
              Nome da campanha
            </label>
            <input
              id="campaign-name"
              type="text"
              required
              maxLength={120}
              autoFocus
              value={name}
              onChange={(event) => setName(event.target.value)}
              placeholder="Crônicas de Valoria"
              className="h-[47px] w-full rounded-[12px] border border-line bg-surface px-3 text-[14px] font-normal leading-[21px] text-ink placeholder:text-muted/70 focus:border-accent focus:outline-none"
            />
          </div>

          <div className="flex flex-col gap-2">
            <label
              htmlFor="campaign-whatsapp-target"
              className="text-[14px] font-semibold leading-[20px] text-ink"
            >
              Destino no WhatsApp
            </label>
            <input
              id="campaign-whatsapp-target"
              type="text"
              required
              minLength={3}
              maxLength={120}
              value={whatsappTarget}
              onChange={(event) => setWhatsappTarget(event.target.value)}
              placeholder="120363012345678901@g.us"
              className="h-[44px] w-full rounded-[12px] border border-line bg-surface px-3 font-mono text-[12px] font-normal leading-[18px] text-ink placeholder:text-muted/70 focus:border-accent focus:outline-none"
            />
          </div>

          <div className="flex flex-col gap-2">
            <label
              htmlFor="campaign-slug-preview"
              className="text-[14px] font-semibold leading-[20px] text-ink"
            >
              Slug público do mural
            </label>
            <input
              id="campaign-slug-preview"
              type="text"
              readOnly
              value={slugPreview}
              aria-readonly="true"
              className="h-[44px] w-full rounded-[12px] border border-line bg-nav px-3 font-mono text-[12px] font-normal leading-[18px] text-subtle focus:outline-none"
            />
          </div>

          <p className="text-[12px] font-normal leading-[18px] text-muted">
            ID do grupo ou telefone com DDI. O narrador controla o destino dos envios. O slug
            definitivo é gerado automaticamente ao criar a campanha.
          </p>

          <div className="flex flex-col gap-2 rounded-[12px] border border-line bg-parchment p-4">
            <p className="break-all font-mono text-[12px] font-normal leading-[18px] text-ink">
              {displayHost}/mural/
              <br />
              {slugPreview}
            </p>
            <button
              type="button"
              onClick={handleCopyPreview}
              className="inline-flex h-[46px] w-full items-center justify-center gap-2 rounded-[8px] border border-line bg-nav px-4 text-[14px] font-semibold leading-[20px] text-accent transition-colors hover:border-accent"
            >
              {copiedPreview ? (
                <>
                  <CheckIcon className="h-[18px] w-[18px]" />
                  <span>Prévia copiada</span>
                </>
              ) : (
                <>
                  <CopyIcon className="h-[18px] w-[18px]" />
                  <span>Copiar link do Mural</span>
                </>
              )}
            </button>
          </div>

          <p className="text-[12px] font-normal leading-[18px] text-muted">
            Mural público, sem login e sem spoilers.
          </p>

          {error && (
            <div
              role="alert"
              className="flex items-start gap-2 rounded-[12px] bg-error-bg p-4 text-[13px] leading-[19px] text-error-ink"
            >
              <AlertCircleIcon className="mt-0.5 h-5 w-5 shrink-0" />
              <span>{error}</span>
            </div>
          )}

          <button
            type="submit"
            disabled={submitting}
            className="inline-flex h-[44px] w-full items-center justify-center gap-2 rounded-[8px] bg-accent px-4 text-[14px] font-semibold leading-[20px] text-surface transition-colors hover:bg-accent-hover disabled:cursor-not-allowed disabled:opacity-60"
          >
            <SendIcon className="h-[18px] w-[18px]" />
            <span>{submitting ? "Criando campanha..." : "Criar campanha"}</span>
          </button>

          <button
            type="button"
            onClick={onClose}
            disabled={submitting}
            className="inline-flex h-[44px] w-full items-center justify-center rounded-[8px] px-3 text-[14px] font-semibold leading-[20px] text-accent transition-colors hover:bg-parchment/60 disabled:opacity-50"
          >
            Cancelar
          </button>
        </form>
      </main>
    </div>
  );
}
