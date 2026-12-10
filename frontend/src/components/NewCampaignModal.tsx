import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import type { ClipboardEvent, FormEvent } from "react";
import { ApiError, createCampaign, resolveWhatsappGroupInvite } from "../api/client";
import type {
  CampaignResponse,
  ResolveWhatsappGroupInviteResponse,
} from "../api/client";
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

const GROUP_JID_REGEX = /^[^@\s]+@g\.us$/i;
const PURE_INVITE_CODE_REGEX = /^[A-Za-z0-9_-]{10,64}$/;
const CONTAINS_LETTER_REGEX = /[A-Za-z]/;

function isGroupJid(value: string): boolean {
  return GROUP_JID_REGEX.test(value.trim());
}

function looksLikeGroupInvite(value: string): boolean {
  const trimmed = value.trim();
  if (!trimmed || trimmed.includes("@")) {
    return false;
  }
  const lower = trimmed.toLowerCase();
  if (
    lower.startsWith("http://") ||
    lower.startsWith("https://") ||
    lower.includes("chat.whatsapp.com") ||
    lower.includes("://") ||
    trimmed.includes("/")
  ) {
    return true;
  }
  return PURE_INVITE_CODE_REGEX.test(trimmed) && CONTAINS_LETTER_REGEX.test(trimmed);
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
  const [resolvingInvite, setResolvingInvite] = useState(false);
  const [resolvedGroup, setResolvedGroup] = useState<ResolveWhatsappGroupInviteResponse | null>(
    null,
  );
  const [resolveError, setResolveError] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [copiedPreview, setCopiedPreview] = useState(false);

  const lastValidatedInputRef = useRef<string>("");
  const resolveRequestIdRef = useRef(0);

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

  const handleResolveInvite = useCallback(
    async (rawInput?: string): Promise<ResolveWhatsappGroupInviteResponse | null> => {
      const candidate = (rawInput ?? whatsappTarget).trim();
      const inputIsInvite = looksLikeGroupInvite(candidate);

      if (!candidate) {
        setResolveError("Cole um link de convite (https://chat.whatsapp.com/...), código ou JID.");
        setResolvedGroup(null);
        return null;
      }
      if (candidate.length < 3 || candidate.length > 300) {
        setResolveError("Informe um convite ou JID com entre 3 e 300 caracteres.");
        setResolvedGroup(null);
        return null;
      }

      const requestId = ++resolveRequestIdRef.current;
      setResolvingInvite(true);
      setResolveError(null);
      setError(null);

      try {
        const result = await resolveWhatsappGroupInvite(token, { invite: candidate });
        if (resolveRequestIdRef.current !== requestId) {
          return null;
        }

        const resolvedJid = result.groupJid?.trim() ?? "";
        if (!resolvedJid || (inputIsInvite && !isGroupJid(resolvedJid))) {
          setResolvedGroup(null);
          lastValidatedInputRef.current = "";
          setResolveError(
            "Não foi possível obter um JID de grupo (@g.us) válido a partir do convite informado.",
          );
          return null;
        }

        const normalizedResult: ResolveWhatsappGroupInviteResponse = {
          ...result,
          groupJid: resolvedJid,
        };
        setResolvedGroup(normalizedResult);
        setWhatsappTarget(resolvedJid);
        lastValidatedInputRef.current = resolvedJid;
        return normalizedResult;
      } catch (cause: unknown) {
        if (resolveRequestIdRef.current !== requestId) {
          return null;
        }
        setResolvedGroup(null);
        lastValidatedInputRef.current = "";

        if (cause instanceof ApiError) {
          if (cause.status === 401) {
            onUnauthorized();
            return null;
          }
          if (cause.code === "WHATSAPP_NOT_READY") {
            setResolveError(
              cause.message ||
                "WhatsApp desconectado. Pareie o QR Code no topo do painel antes de validar o convite.",
            );
          } else if (cause.code === "GROUP_APPROVAL_REQUIRED") {
            setResolveError(
              cause.message ||
                "Este grupo exige aprovação de um administrador. Aprove a entrada do bot e valide novamente.",
            );
          } else {
            setResolveError(
              cause.message || "Convite inválido ou expirado. Gere um novo link no WhatsApp.",
            );
          }
        } else {
          setResolveError("Não foi possível validar o convite do grupo. Tente novamente.");
        }
        return null;
      } finally {
        if (resolveRequestIdRef.current === requestId) {
          setResolvingInvite(false);
        }
      }
    },
    [onUnauthorized, token, whatsappTarget],
  );

  function handleTargetChange(nextValue: string) {
    setWhatsappTarget(nextValue);
    if (nextValue.trim() !== lastValidatedInputRef.current) {
      setResolvedGroup(null);
      setResolveError(null);
      setError(null);
    }
  }

  function handleTargetPaste(event: ClipboardEvent<HTMLInputElement>) {
    const pasted = event.clipboardData.getData("text")?.trim();
    if (pasted && looksLikeGroupInvite(pasted)) {
      event.preventDefault();
      setWhatsappTarget(pasted);
      setResolvedGroup(null);
      setResolveError(null);
      setError(null);
      void handleResolveInvite(pasted);
    }
  }

  function handleTargetBlur() {
    const trimmed = whatsappTarget.trim();
    if (
      trimmed &&
      looksLikeGroupInvite(trimmed) &&
      trimmed !== lastValidatedInputRef.current &&
      !resolvingInvite
    ) {
      void handleResolveInvite(trimmed);
    }
  }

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

    if (resolvingInvite) {
      setError("Aguarde a validação do convite do grupo terminar antes de criar a campanha.");
      return;
    }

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
    if (trimmedTarget.length < 3 || trimmedTarget.length > 300) {
      setError("Informe um link de convite, código ou JID válido (entre 3 e 300 caracteres).");
      return;
    }

    let effectiveTarget =
      resolvedGroup && lastValidatedInputRef.current === trimmedTarget
        ? resolvedGroup.groupJid
        : trimmedTarget;

    if (looksLikeGroupInvite(effectiveTarget)) {
      const resolved = await handleResolveInvite(effectiveTarget);
      if (!resolved || !isGroupJid(resolved.groupJid)) {
        setError(
          "Não foi possível converter o link/código de convite para o JID do grupo (@g.us). Verifique o convite e se o WhatsApp está conectado antes de salvar.",
        );
        return;
      }
      effectiveTarget = resolved.groupJid;
    }

    if (looksLikeGroupInvite(effectiveTarget)) {
      setError(
        "Informe um JID válido (@g.us) ou valide o link de convite antes de salvar a campanha.",
      );
      return;
    }

    setSubmitting(true);
    try {
      const created = await createCampaign(token, {
        name: trimmedName,
        whatsappTarget: effectiveTarget,
      });
      onCreated(created);
    } catch (cause: unknown) {
      if (cause instanceof ApiError) {
        if (cause.status === 401) {
          onUnauthorized();
          return;
        }
        if (cause.status === 400 || cause.status === 409) {
          setError(cause.message || "Verifique o link do grupo ou o status do WhatsApp.");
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
              Link de convite do grupo (ou JID)
            </label>
            <div className="flex flex-col gap-2 sm:flex-row">
              <input
                id="campaign-whatsapp-target"
                type="text"
                required
                minLength={3}
                maxLength={300}
                value={whatsappTarget}
                onChange={(event) => handleTargetChange(event.target.value)}
                onPaste={handleTargetPaste}
                onBlur={handleTargetBlur}
                placeholder="https://chat.whatsapp.com/..."
                className="h-[44px] w-full flex-1 rounded-[12px] border border-line bg-surface px-3 font-mono text-[12px] font-normal leading-[18px] text-ink placeholder:text-muted/70 focus:border-accent focus:outline-none"
              />
              <button
                type="button"
                onClick={() => void handleResolveInvite()}
                disabled={resolvingInvite || submitting || !whatsappTarget.trim()}
                className="inline-flex h-[44px] shrink-0 items-center justify-center rounded-[8px] border border-line bg-nav px-3.5 text-[13px] font-semibold leading-[18px] text-accent transition-colors hover:border-accent disabled:cursor-not-allowed disabled:opacity-50"
              >
                {resolvingInvite ? "Validando..." : "Validar convite"}
              </button>
            </div>

            {resolvedGroup && (
              <div
                role="status"
                className="flex flex-col gap-1.5 rounded-[12px] border border-line bg-parchment/80 p-3 text-[12px] leading-[18px] text-ink"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="inline-flex items-center gap-1.5 font-semibold text-success-ink">
                    <CheckIcon className="h-4 w-4 shrink-0" />
                    <span>
                      {resolvedGroup.subject
                        ? `Grupo encontrado: ${resolvedGroup.subject}`
                        : "Destino do WhatsApp validado"}
                    </span>
                  </span>
                  <span className="rounded-full bg-surface px-2.5 py-0.5 text-[11px] font-semibold text-subtle">
                    {resolvedGroup.alreadyMember
                      ? "Bot já está no grupo"
                      : "Bot entrou automaticamente"}
                  </span>
                </div>
                <p className="break-all font-mono text-[11px] text-subtle">
                  JID: {resolvedGroup.groupJid}
                </p>
              </div>
            )}

            {resolveError && (
              <div
                role="alert"
                className="flex items-start gap-2 rounded-[12px] bg-error-bg p-3 text-[12px] leading-[18px] text-error-ink"
              >
                <AlertCircleIcon className="mt-0.5 h-4 w-4 shrink-0" />
                <span>{resolveError}</span>
              </div>
            )}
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
            Cole o link de convite do grupo do WhatsApp (ou informe o JID{" "}
            <code className="font-mono">@g.us</code> diretamente). O bot entra automaticamente no
            grupo e salva o JID resolvido.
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
            disabled={submitting || resolvingInvite}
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
