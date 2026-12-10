import { useEffect, useMemo, useState } from "react";
import type { AchievementResponse } from "../api/client";
import {
  CheckIcon,
  EditIcon,
  MoreHorizontalIcon,
  PlusIcon,
  SearchIcon,
  TrashIcon,
} from "./Icons";
import { StickerThumbnail } from "./StickerThumbnail";

export type AchievementTab = "GLOBAL" | "CAMPAIGN";

interface AchievementCatalogProps {
  achievements: AchievementResponse[];
  loading: boolean;
  error: string | null;
  selectedAchievementId: string | null;
  activeTab: AchievementTab;
  onTabChange: (tab: AchievementTab) => void;
  onSelectAchievement: (achievement: AchievementResponse) => void;
  onEditAchievement: (achievement: AchievementResponse) => void;
  onDeleteAchievement: (achievement: AchievementResponse) => void;
  onOpenCreateModal: () => void;
  onRetry: () => void;
}

function normalizeSearch(value: string): string {
  return value
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .trim();
}

export function AchievementCatalog({
  achievements,
  loading,
  error,
  selectedAchievementId,
  activeTab,
  onTabChange,
  onSelectAchievement,
  onEditAchievement,
  onDeleteAchievement,
  onOpenCreateModal,
  onRetry,
}: AchievementCatalogProps) {
  const [searchQuery, setSearchQuery] = useState("");
  const [openMenuAchievementId, setOpenMenuAchievementId] = useState<string | null>(null);

  useEffect(() => {
    if (!openMenuAchievementId) return;

    function handlePointerDown(event: MouseEvent) {
      const target = event.target as HTMLElement | null;
      if (target?.closest("[data-achievement-card-menu]")) {
        return;
      }
      setOpenMenuAchievementId(null);
    }

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        setOpenMenuAchievementId(null);
      }
    }

    document.addEventListener("mousedown", handlePointerDown);
    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("mousedown", handlePointerDown);
      document.removeEventListener("keydown", handleKeyDown);
    };
  }, [openMenuAchievementId]);

  const { globalAchievements, customAchievements } = useMemo(() => {
    const globals: AchievementResponse[] = [];
    const custom: AchievementResponse[] = [];

    for (const item of achievements) {
      if (item.scope === "GLOBAL") {
        globals.push(item);
      } else {
        custom.push(item);
      }
    }

    return { globalAchievements: globals, customAchievements: custom };
  }, [achievements]);

  const normalizedQuery = useMemo(() => normalizeSearch(searchQuery), [searchQuery]);

  const filterBySearch = (items: AchievementResponse[]) => {
    if (!normalizedQuery) return items;
    return items.filter(
      (item) =>
        normalizeSearch(item.title).includes(normalizedQuery) ||
        normalizeSearch(item.description).includes(normalizedQuery),
    );
  };

  const visibleAchievements = useMemo(() => {
    const source = activeTab === "GLOBAL" ? globalAchievements : customAchievements;
    return filterBySearch(source);
  }, [activeTab, customAchievements, globalAchievements, normalizedQuery]);

  const otherTabMatchesCount = useMemo(() => {
    if (!normalizedQuery) return 0;
    const otherSource = activeTab === "GLOBAL" ? customAchievements : globalAchievements;
    return filterBySearch(otherSource).length;
  }, [activeTab, customAchievements, globalAchievements, normalizedQuery]);

  return (
    <section aria-labelledby="arsenal-heading" className="flex flex-col gap-5">
      {/* Header row */}
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex flex-col gap-1">
          <h2
            id="arsenal-heading"
            className="font-display text-[28px] font-semibold leading-[35px] text-ink-soft"
          >
            Arsenal de conquistas
          </h2>
          <p className="text-[14px] font-normal leading-[21px] text-subtle">
            Feitos prontos para a próxima cena.
          </p>
        </div>

        <button
          type="button"
          onClick={onOpenCreateModal}
          className="inline-flex h-[46px] w-full shrink-0 items-center justify-center gap-2 rounded-[8px] border border-line bg-nav px-3 text-[14px] font-semibold leading-[20px] text-accent transition-colors hover:border-accent sm:w-auto"
        >
          <PlusIcon className="h-[18px] w-[18px]" />
          <span>Criar conquista</span>
        </button>
      </div>

      {/* Tabs and search */}
      <div className="flex flex-col gap-4 md:flex-row md:items-center md:justify-between">
        <div
          role="tablist"
          aria-label="Origem das conquistas"
          className="flex flex-wrap items-center gap-2"
        >
          <button
            type="button"
            role="tab"
            aria-selected={activeTab === "GLOBAL"}
            onClick={() => onTabChange("GLOBAL")}
            className={`inline-flex h-[38px] items-center rounded-full px-3 text-[12px] font-normal leading-[18px] transition-colors ${
              activeTab === "GLOBAL"
                ? "bg-accent text-surface"
                : "border border-line bg-nav text-subtle hover:border-ink"
            }`}
          >
            Padrão · {globalAchievements.length}
          </button>

          <button
            type="button"
            role="tab"
            aria-selected={activeTab === "CAMPAIGN"}
            onClick={() => onTabChange("CAMPAIGN")}
            className={`inline-flex h-[38px] items-center rounded-full px-3 text-[12px] font-normal leading-[18px] transition-colors ${
              activeTab === "CAMPAIGN"
                ? "bg-accent text-surface"
                : "border border-line bg-nav text-subtle hover:border-ink"
            }`}
          >
            Da Campanha · {customAchievements.length}
          </button>
        </div>

        <div className="relative w-full md:w-[360px]">
          <SearchIcon className="pointer-events-none absolute left-3 top-1/2 h-[18px] w-[18px] -translate-y-1/2 text-muted" />
          <input
            type="search"
            value={searchQuery}
            onChange={(event) => setSearchQuery(event.target.value)}
            placeholder="Buscar conquista..."
            aria-label="Buscar conquista"
            className="h-[47px] w-full rounded-[12px] border border-line bg-surface pl-10 pr-3 text-[14px] font-normal leading-[21px] text-ink placeholder:text-muted focus:border-accent focus:outline-none"
          />
        </div>
      </div>

      {/* States: loading / error / empty / list */}
      {loading ? (
        <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
          {[0, 1, 2, 3].map((idx) => (
            <div
              key={idx}
              className="flex h-[122px] animate-pulse items-center gap-4 rounded-[12px] border border-line bg-surface p-4"
            >
              <div className="h-[67px] w-[67px] shrink-0 rounded-[14px] bg-parchment" />
              <div className="flex flex-1 flex-col gap-2">
                <div className="h-4 w-40 rounded bg-parchment" />
                <div className="h-3 w-64 max-w-full rounded bg-parchment/70" />
                <div className="h-6 w-20 rounded-full bg-parchment" />
              </div>
            </div>
          ))}
        </div>
      ) : error ? (
        <div
          role="alert"
          className="flex flex-col items-start justify-between gap-3 rounded-[12px] border border-line bg-error-bg p-5 sm:flex-row sm:items-center"
        >
          <p className="text-[14px] leading-[20px] text-error-ink">{error}</p>
          <button
            type="button"
            onClick={onRetry}
            className="inline-flex h-[40px] shrink-0 items-center justify-center rounded-[8px] border border-line bg-surface px-4 text-[13px] font-semibold text-accent hover:border-accent"
          >
            Tentar novamente
          </button>
        </div>
      ) : visibleAchievements.length === 0 ? (
        <div className="flex flex-col items-center justify-center gap-3 rounded-[12px] border border-line bg-surface px-6 py-10 text-center shadow-paper">
          {normalizedQuery ? (
            <>
              <p className="text-[15px] font-semibold text-ink">
                Nenhuma conquista encontrada para &ldquo;{searchQuery.trim()}&rdquo;
              </p>
              <p className="text-[13px] text-muted">
                Tente buscar por outro termo ou limpe o filtro atual.
              </p>
              <div className="flex flex-wrap items-center justify-center gap-2 pt-1">
                <button
                  type="button"
                  onClick={() => setSearchQuery("")}
                  className="inline-flex h-[40px] items-center rounded-[8px] border border-line bg-nav px-4 text-[13px] font-semibold text-accent hover:border-accent"
                >
                  Limpar busca
                </button>
                {otherTabMatchesCount > 0 && (
                  <button
                    type="button"
                    onClick={() =>
                      onTabChange(activeTab === "GLOBAL" ? "CAMPAIGN" : "GLOBAL")
                    }
                    className="inline-flex h-[40px] items-center rounded-[8px] bg-accent px-4 text-[13px] font-semibold text-surface hover:bg-accent-hover"
                  >
                    Ver {otherTabMatchesCount} na aba{" "}
                    {activeTab === "GLOBAL" ? "Da Campanha" : "Padrão"}
                  </button>
                )}
              </div>
            </>
          ) : activeTab === "CAMPAIGN" ? (
            <>
              <p className="text-[15px] font-semibold text-ink">
                Esta campanha ainda não tem conquistas customizadas
              </p>
              <p className="max-w-md text-[13px] text-muted">
                Crie feitos sob medida para as piadas internas e momentos épicos da sua mesa.
              </p>
              <button
                type="button"
                onClick={onOpenCreateModal}
                className="mt-1 inline-flex h-[44px] items-center gap-2 rounded-[8px] bg-accent px-4 text-[14px] font-semibold text-surface hover:bg-accent-hover"
              >
                <PlusIcon className="h-[18px] w-[18px]" />
                <span>Criar primeira conquista</span>
              </button>
            </>
          ) : (
            <p className="text-[14px] text-muted">
              Nenhuma conquista padrão disponível no momento.
            </p>
          )}
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
          {visibleAchievements.map((achievement) => {
            const isSelected = achievement.id === selectedAchievementId;
            const isGlobal = achievement.scope === "GLOBAL";
            const isMenuOpen = openMenuAchievementId === achievement.id;
            return (
              <article
                key={achievement.id}
                onClick={() => {
                  setOpenMenuAchievementId(null);
                  onSelectAchievement(achievement);
                }}
                className={`group relative flex cursor-pointer items-center gap-4 rounded-[12px] border bg-surface p-4 transition-colors ${
                  isSelected
                    ? "border-accent ring-1 ring-accent/20"
                    : "border-line hover:border-accent/60"
                }`}
              >
                <div
                  data-achievement-card-menu
                  className="relative flex shrink-0 flex-col items-start gap-1.5 self-start"
                >
                  <button
                    type="button"
                    onClick={(event) => {
                      event.stopPropagation();
                      setOpenMenuAchievementId((current) =>
                        current === achievement.id ? null : achievement.id,
                      );
                    }}
                    aria-label={`Opções de ${achievement.title}`}
                    aria-expanded={isMenuOpen}
                    aria-haspopup="menu"
                    className="inline-flex h-6 w-7 items-center justify-center rounded-[6px] text-subtle transition-colors hover:bg-parchment/80 hover:text-ink"
                  >
                    <MoreHorizontalIcon className="h-4 w-4" />
                  </button>

                  {isMenuOpen && (
                    <div
                      role="menu"
                      onClick={(event) => event.stopPropagation()}
                      className="absolute left-0 top-7 z-30 min-w-[136px] rounded-[10px] border border-line bg-surface p-1.5 shadow-paper"
                    >
                      <button
                        type="button"
                        role="menuitem"
                        onClick={(event) => {
                          event.stopPropagation();
                          setOpenMenuAchievementId(null);
                          onEditAchievement(achievement);
                        }}
                        className="flex w-full items-center gap-2 rounded-[8px] px-2.5 py-2 text-left text-[13px] font-medium text-ink transition-colors hover:bg-parchment/70"
                      >
                        <EditIcon className="h-3.5 w-3.5 text-subtle" />
                        <span>Editar</span>
                      </button>

                      <button
                        type="button"
                        role="menuitem"
                        onClick={(event) => {
                          event.stopPropagation();
                          setOpenMenuAchievementId(null);
                          onDeleteAchievement(achievement);
                        }}
                        className="mt-0.5 flex w-full items-center gap-2 rounded-[8px] px-2.5 py-2 text-left text-[13px] font-medium text-error-ink transition-colors hover:bg-error-bg/70"
                      >
                        <TrashIcon className="h-3.5 w-3.5" />
                        <span>Excluir</span>
                      </button>
                    </div>
                  )}

                  <StickerThumbnail
                    src={achievement.originalImageUrl || achievement.stickerWebpUrl}
                    alt={achievement.title}
                    size="md"
                  />
                </div>

                <div className="flex min-w-0 flex-1 flex-col gap-2">
                  <h3 className="truncate text-[14px] font-semibold leading-[20px] text-ink">
                    {achievement.title}
                  </h3>
                  <p className="line-clamp-2 text-[12px] font-normal leading-[18px] text-muted">
                    {achievement.description}
                  </p>
                  <span
                    className={`inline-flex h-[34px] w-fit items-center rounded-full bg-parchment px-3 text-[12px] font-normal leading-[18px] ${
                      isGlobal ? "text-subtle" : "text-accent"
                    }`}
                  >
                    {isGlobal ? "Padrão" : "Customizada"}
                  </span>
                </div>

                <span
                  aria-hidden="true"
                  className={`flex h-6 w-6 shrink-0 items-center justify-center rounded-full border transition-colors ${
                    isSelected
                      ? "border-accent bg-accent text-surface"
                      : "border-line bg-surface group-hover:border-accent/50"
                  }`}
                >
                  {isSelected && <CheckIcon className="h-3.5 w-3.5" />}
                </span>
              </article>
            );
          })}
        </div>
      )}
    </section>
  );
}
