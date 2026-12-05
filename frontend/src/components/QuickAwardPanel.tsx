import { useEffect, useMemo, useRef, useState } from "react";
import type { FormEvent, RefObject } from "react";
import { ApiError, awardTrophy } from "../api/client";
import type { AchievementResponse, TrophyResponse } from "../api/client";
import {
  AlertCircleIcon,
  AlertTriangleIcon,
  CheckIcon,
  ChevronDownIcon,
  SendIcon,
} from "./Icons";
import { StickerThumbnail } from "./StickerThumbnail";

type AwardFeedback =
  | {
      kind: "success";
      title: string;
      detail: string;
    }
  | {
      kind: "conflict";
      title: string;
      detail: string;
      achievementId: string;
      normalizedPlayer: string;
    }
  | {
      kind: "validation";
      title: string;
      detail: string;
    }
  | {
      kind: "error";
      title: string;
      detail: string;
    };

interface QuickAwardPanelProps {
  token: string;
  campaignId: string;
  achievements: AchievementResponse[];
  selectedAchievement: AchievementResponse | null;
  onSelectAchievement: (achievement: AchievementResponse) => void;
  knownPlayers: string[];
  onTrophyAwarded: (trophy: TrophyResponse) => void;
  onUnauthorized: () => void;
  playerInputRef: RefObject<HTMLInputElement>;
}

function normalizePlayerKey(name: string): string {
  return name
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .trim()
    .toLowerCase();
}

export function QuickAwardPanel({
  token,
  campaignId,
  achievements,
  selectedAchievement,
  onSelectAchievement,
  knownPlayers,
  onTrophyAwarded,
  onUnauthorized,
  playerInputRef,
}: QuickAwardPanelProps) {
  const [playerName, setPlayerName] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [feedback, setFeedback] = useState<AwardFeedback | null>(null);
  const [pickerOpen, setPickerOpen] = useState(false);
  const pickerContainerRef = useRef<HTMLDivElement | null>(null);

  // Reset feedback when switching campaign
  useEffect(() => {
    setFeedback(null);
    setPlayerName("");
    setPickerOpen(false);
  }, [campaignId]);

  // Close achievement quick-picker on outside click or Escape
  useEffect(() => {
    if (!pickerOpen) return;

    function handlePointerDown(event: MouseEvent) {
      if (
        pickerContainerRef.current &&
        !pickerContainerRef.current.contains(event.target as Node)
      ) {
        setPickerOpen(false);
      }
    }

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        setPickerOpen(false);
      }
    }

    document.addEventListener("mousedown", handlePointerDown);
    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("mousedown", handlePointerDown);
      document.removeEventListener("keydown", handleKeyDown);
    };
  }, [pickerOpen]);

  const normalizedCurrentPlayer = useMemo(
    () => normalizePlayerKey(playerName),
    [playerName],
  );

  const isDuplicateBlocked =
    feedback?.kind === "conflict" &&
    selectedAchievement !== null &&
    feedback.achievementId === selectedAchievement.id &&
    feedback.normalizedPlayer === normalizedCurrentPlayer;

  const suggestedPlayers = useMemo(() => {
    const query = normalizedCurrentPlayer;
    if (!query) {
      return knownPlayers.slice(0, 6);
    }

    const matching = knownPlayers.filter((name) =>
      normalizePlayerKey(name).includes(query),
    );
    return (matching.length > 0 ? matching : knownPlayers).slice(0, 6);
  }, [knownPlayers, normalizedCurrentPlayer]);

  function handleSelectFromPicker(achievement: AchievementResponse) {
    onSelectAchievement(achievement);
    setPickerOpen(false);
    if (feedback?.kind === "conflict" && feedback.achievementId !== achievement.id) {
      setFeedback(null);
    }
  }

  function handlePlayerChange(nextValue: string) {
    setPlayerName(nextValue);
    if (
      feedback?.kind === "validation" ||
      (feedback?.kind === "conflict" &&
        normalizePlayerKey(nextValue) !== feedback.normalizedPlayer)
    ) {
      setFeedback(null);
    }
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    if (!selectedAchievement) {
      setFeedback({
        kind: "validation",
        title: "Selecione uma conquista",
        detail: "Escolha uma conquista no catálogo ou no seletor antes de enviar.",
      });
      return;
    }

    const trimmedPlayer = playerName.trim();
    if (!trimmedPlayer) {
      setFeedback({
        kind: "validation",
        title: "Informe o nome do jogador",
        detail: "Digite o nome do jogador na cena para enviar a figurinha e registrar o troféu.",
      });
      playerInputRef.current?.focus();
      return;
    }

    if (trimmedPlayer.length > 80) {
      setFeedback({
        kind: "validation",
        title: "Nome do jogador muito longo",
        detail: "Use no máximo 80 caracteres para o nome do jogador.",
      });
      return;
    }

    setSubmitting(true);
    setFeedback(null);

    try {
      const trophy = await awardTrophy(token, campaignId, {
        achievementId: selectedAchievement.id,
        playerName: trimmedPlayer,
      });

      onTrophyAwarded(trophy);
      setFeedback({
        kind: "success",
        title: `Figurinha enviada para ${trophy.playerDisplayName}!`,
        detail: `${trophy.achievementTitle} entregue no WhatsApp e registrado no mural.`,
      });
    } catch (cause: unknown) {
      if (cause instanceof ApiError) {
        if (cause.status === 401) {
          onUnauthorized();
          return;
        }
        if (cause.status === 409) {
          setFeedback({
            kind: "conflict",
            title: `${trimmedPlayer} já tem esta conquista`,
            detail: `${selectedAchievement.title} já foi recebida. Nenhum envio duplicado foi feito.`,
            achievementId: selectedAchievement.id,
            normalizedPlayer: normalizePlayerKey(trimmedPlayer),
          });
        } else if (cause.status === 400) {
          setFeedback({
            kind: "validation",
            title: "Verifique os dados informados",
            detail:
              cause.message ||
              "Os dados enviados para concessão do troféu não passaram na validação.",
          });
        } else if (cause.status === 403) {
          setFeedback({
            kind: "error",
            title: "Acesso negado",
            detail: cause.message || "Você não tem permissão para premiar nesta campanha.",
          });
        } else if (cause.status === 404) {
          setFeedback({
            kind: "error",
            title: "Recurso não encontrado",
            detail: cause.message || "A campanha ou conquista selecionada não foi encontrada.",
          });
        } else {
          setFeedback({
            kind: "error",
            title: "Não foi possível enviar a figurinha",
            detail: cause.message || "Ocorreu um erro inesperado ao conceder o troféu.",
          });
        }
      } else {
        setFeedback({
          kind: "error",
          title: "Falha de conexão",
          detail: "Não foi possível se comunicar com a API. Tente novamente em instantes.",
        });
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <section
      aria-labelledby="quick-award-heading"
      className="flex flex-col gap-5 rounded-[12px] border border-line bg-surface p-5 shadow-paper"
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2
          id="quick-award-heading"
          className="font-display text-[20px] font-semibold leading-[26px] text-ink-soft"
        >
          Disparo rápido
        </h2>
        <span className="inline-flex h-[40px] items-center rounded-full border border-ink bg-nav px-3 text-[12px] font-normal leading-[18px] tracking-wide text-subtle">
          NA HORA DA CENA
        </span>
      </div>

      <form
        onSubmit={handleSubmit}
        noValidate
        className="grid grid-cols-1 items-start gap-6 lg:grid-cols-3"
      >
        {/* Column 1: Conquista selecionada */}
        <div className="relative flex flex-col gap-2" ref={pickerContainerRef}>
          <span className="text-[14px] font-semibold leading-[20px] text-ink">
            Conquista selecionada
          </span>

          <div className="flex min-h-[84px] items-center gap-3 rounded-[12px] border border-line bg-nav p-3">
            <StickerThumbnail
              src={
                selectedAchievement?.originalImageUrl ??
                selectedAchievement?.stickerWebpUrl ??
                null
              }
              alt={selectedAchievement?.title ?? "Nenhuma conquista selecionada"}
              size="sm"
            />
            <div className="flex min-w-0 flex-1 flex-col gap-1">
              <p className="truncate text-[14px] font-semibold leading-[20px] text-ink">
                {selectedAchievement ? selectedAchievement.title : "Nenhuma conquista"}
              </p>
              <button
                type="button"
                disabled={achievements.length === 0}
                onClick={() => setPickerOpen((open) => !open)}
                aria-expanded={pickerOpen}
                aria-haspopup="listbox"
                className="inline-flex w-fit items-center gap-1 text-left text-[12px] font-normal leading-[18px] text-accent transition-opacity hover:opacity-80 disabled:cursor-not-allowed disabled:opacity-50"
              >
                <span>Alterar conquista</span>
                <ChevronDownIcon
                  className={`h-3.5 w-3.5 transition-transform ${pickerOpen ? "rotate-180" : ""}`}
                />
              </button>
            </div>
          </div>

          {pickerOpen && achievements.length > 0 && (
            <div
              role="listbox"
              aria-label="Escolher conquista"
              className="absolute left-0 right-0 top-[calc(100%+6px)] z-30 max-h-72 overflow-y-auto rounded-[12px] border border-line bg-surface p-1.5 shadow-paper"
            >
              {achievements.map((achievement) => {
                const isSelected = selectedAchievement?.id === achievement.id;
                const isGlobal = achievement.scope === "GLOBAL";
                return (
                  <button
                    key={achievement.id}
                    type="button"
                    role="option"
                    aria-selected={isSelected}
                    onClick={() => handleSelectFromPicker(achievement)}
                    className={`flex w-full items-center gap-3 rounded-[8px] p-2 text-left transition-colors ${
                      isSelected ? "bg-parchment/80" : "hover:bg-nav"
                    }`}
                  >
                    <StickerThumbnail
                      src={achievement.originalImageUrl || achievement.stickerWebpUrl}
                      alt={achievement.title}
                      size="sm"
                    />
                    <div className="min-w-0 flex-1">
                      <p className="truncate text-[13px] font-semibold leading-[18px] text-ink">
                        {achievement.title}
                      </p>
                      <p className="truncate text-[12px] leading-[16px] text-muted">
                        {isGlobal ? "Padrão" : "Customizada"} · {achievement.description}
                      </p>
                    </div>
                  </button>
                );
              })}
            </div>
          )}
        </div>

        {/* Column 2: Nome do jogador na cena */}
        <div className="flex flex-col gap-2">
          <label
            htmlFor="quick-award-player"
            className="text-[14px] font-semibold leading-[20px] text-ink"
          >
            Nome do jogador na cena
          </label>
          <input
            ref={playerInputRef}
            id="quick-award-player"
            type="text"
            maxLength={80}
            value={playerName}
            onChange={(event) => handlePlayerChange(event.target.value)}
            placeholder="Ex: Lyra, Thorin, Aragorn..."
            autoComplete="off"
            className="h-[47px] w-full rounded-[12px] border border-line bg-surface px-3 text-[14px] font-normal leading-[21px] text-ink placeholder:text-muted/70 focus:border-accent focus:outline-none"
          />

          {suggestedPlayers.length > 0 && (
            <div
              className="flex flex-wrap items-center gap-2 pt-0.5"
              aria-label="Jogadores já premiados na campanha"
            >
              {suggestedPlayers.map((suggestedName) => {
                const isActive =
                  normalizePlayerKey(suggestedName) === normalizedCurrentPlayer;
                return (
                  <button
                    key={suggestedName}
                    type="button"
                    onClick={() => handlePlayerChange(suggestedName)}
                    className={`inline-flex h-[40px] items-center rounded-full border px-3 text-[12px] font-normal leading-[18px] transition-colors ${
                      isActive
                        ? "border-accent bg-parchment text-accent"
                        : "border-ink bg-nav text-subtle hover:border-accent hover:text-accent"
                    }`}
                  >
                    {suggestedName}
                  </button>
                );
              })}
            </div>
          )}
        </div>

        {/* Column 3: Botão de disparo */}
        <div className="flex flex-col gap-2 lg:pt-7">
          {isDuplicateBlocked ? (
            <button
              type="button"
              disabled
              className="inline-flex h-[47px] w-full cursor-not-allowed items-center justify-center gap-2 rounded-[8px] bg-parchment px-4 text-[14px] font-semibold leading-[20px] text-subtle"
            >
              Escolha outra conquista
            </button>
          ) : (
            <button
              type="submit"
              disabled={submitting || !selectedAchievement}
              className="inline-flex h-[44px] w-full items-center justify-center gap-2 rounded-[8px] bg-accent px-4 text-[14px] font-semibold leading-[20px] text-surface transition-colors hover:bg-accent-hover disabled:cursor-not-allowed disabled:bg-parchment disabled:text-subtle"
            >
              <SendIcon className="h-[18px] w-[18px]" />
              <span>{submitting ? "Enviando..." : "Enviar Figurinha + Mensagem"}</span>
            </button>
          )}
          <p className="text-[12px] font-normal leading-[18px] text-muted">
            Sem cadastro de jogador. Sem interromper a cena.
          </p>
        </div>
      </form>

      {/* Feedback Banner (201 Success / 409 Conflict / 400 Validation / Other Errors) */}
      {feedback && (
        <div
          role={feedback.kind === "success" ? "status" : "alert"}
          aria-live="polite"
          className={`flex flex-col gap-2 rounded-[12px] p-4 ${
            feedback.kind === "success"
              ? "bg-success-bg"
              : feedback.kind === "validation"
                ? "border border-[#e7c98b] bg-warning-bg"
                : "bg-error-bg"
          }`}
        >
          <div
            className={`flex items-center gap-2 text-[14px] font-semibold leading-[20px] ${
              feedback.kind === "success"
                ? "text-success-ink"
                : feedback.kind === "validation"
                  ? "text-warning-ink"
                  : "text-error-ink"
            }`}
          >
            {feedback.kind === "success" && <CheckIcon className="h-5 w-5 shrink-0" />}
            {feedback.kind === "validation" && (
              <AlertTriangleIcon className="h-5 w-5 shrink-0" />
            )}
            {(feedback.kind === "conflict" || feedback.kind === "error") && (
              <AlertCircleIcon className="h-5 w-5 shrink-0" />
            )}
            <span>{feedback.title}</span>
          </div>
          <p className="text-[14px] font-normal leading-[21px] text-subtle">
            {feedback.detail}
          </p>
        </div>
      )}
    </section>
  );
}
