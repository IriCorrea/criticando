import { useCallback, useEffect, useMemo, useState } from "react";
import { Link, useParams, useSearchParams } from "react-router-dom";
import { ApiError, getPublicMural } from "../api/client";
import type { PublicMuralResponse, TrophyResponse } from "../api/client";
import { AlertCircleIcon, SearchIcon } from "../components/Icons";
import { StickerThumbnail } from "../components/StickerThumbnail";

const PAGE_SIZE = 6;

type ViewMode = "recent" | "grouped";

function normalizeText(value: string): string {
  return value
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .trim()
    .toLowerCase();
}

function formatAwardedAt(isoDate: string): string {
  const date = new Date(isoDate);
  if (Number.isNaN(date.getTime())) return isoDate;

  const day = String(date.getDate()).padStart(2, "0");
  const month = new Intl.DateTimeFormat("pt-BR", { month: "short" })
    .format(date)
    .replace(/\.$/, "")
    .toLowerCase();
  const year = date.getFullYear();
  const hours = String(date.getHours()).padStart(2, "0");
  const minutes = String(date.getMinutes()).padStart(2, "0");

  return `${day} ${month} ${year} · ${hours}:${minutes}`;
}

function sortTrophiesNewestFirst(trophies: TrophyResponse[]): TrophyResponse[] {
  return [...trophies].sort(
    (a, b) => new Date(b.awardedAt).getTime() - new Date(a.awardedAt).getTime(),
  );
}

interface TrophyCardProps {
  trophy: TrophyResponse;
  onSelectPlayer?: (playerName: string) => void;
}

function TrophyCard({ trophy, onSelectPlayer }: TrophyCardProps) {
  return (
    <article className="flex items-start gap-4 rounded-[12px] border border-line bg-surface p-5">
      <StickerThumbnail
        src={trophy.originalImageUrl}
        alt={trophy.achievementTitle}
        size="lg"
      />
      <div className="flex min-w-0 flex-1 flex-col gap-2">
        <h3 className="text-[14px] font-semibold leading-[20px] text-ink">
          {trophy.achievementTitle}
        </h3>
        <p className="text-[14px] font-normal leading-[21px] text-muted">
          {trophy.achievementDescription}
        </p>
        {onSelectPlayer ? (
          <button
            type="button"
            onClick={() => onSelectPlayer(trophy.playerDisplayName)}
            className="w-fit text-left text-[14px] font-semibold leading-[20px] text-accent transition-opacity hover:opacity-80"
          >
            Conquistado por: {trophy.playerDisplayName}
          </button>
        ) : (
          <p className="text-[14px] font-semibold leading-[20px] text-accent">
            Conquistado por: {trophy.playerDisplayName}
          </p>
        )}
        <time
          dateTime={trophy.awardedAt}
          className="text-[12px] font-normal leading-[18px] text-muted"
        >
          {formatAwardedAt(trophy.awardedAt)}
        </time>
      </div>
    </article>
  );
}

export function MuralPage() {
  const { publicSlug } = useParams<{ publicSlug: string }>();
  const [searchParams, setSearchParams] = useSearchParams();
  const activePlayerParam = searchParams.get("player")?.trim() || null;

  // Full unfiltered mural baseline (keeps campaign counters & player chip counts accurate)
  const [campaignMural, setCampaignMural] = useState<PublicMuralResponse | null>(null);
  // Filtered response when `?player=...` is active
  const [filteredMural, setFilteredMural] = useState<PublicMuralResponse | null>(null);

  const [loading, setLoading] = useState(true);
  const [filtering, setFiltering] = useState(false);
  const [notFound, setNotFound] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [searchQuery, setSearchQuery] = useState("");
  const [visibleCount, setVisibleCount] = useState(PAGE_SIZE);
  const [viewMode, setViewMode] = useState<ViewMode>("recent");

  const loadBaselineMural = useCallback(async () => {
    if (!publicSlug) {
      setNotFound(true);
      setLoading(false);
      return;
    }

    setLoading(true);
    setNotFound(false);
    setError(null);

    try {
      const response = await getPublicMural(publicSlug);
      setCampaignMural(response);
    } catch (cause: unknown) {
      if (cause instanceof ApiError) {
        if (cause.status === 404) {
          setNotFound(true);
          return;
        }
        setError(cause.message || "Não foi possível carregar o mural público.");
      } else {
        setError("Não foi possível carregar o mural público. Tente novamente.");
      }
    } finally {
      setLoading(false);
    }
  }, [publicSlug]);

  useEffect(() => {
    void loadBaselineMural();
  }, [loadBaselineMural]);

  // Fetch filtered mural from API when a specific player filter is selected via `?player=`
  useEffect(() => {
    if (!publicSlug || !activePlayerParam) {
      setFilteredMural(null);
      setFiltering(false);
      return;
    }

    let cancelled = false;
    setFiltering(true);

    getPublicMural(publicSlug, activePlayerParam)
      .then((response) => {
        if (!cancelled) {
          setFilteredMural(response);
        }
      })
      .catch(() => {
        if (!cancelled) {
          // Fallback gracefully to client-side filtering from already-loaded trophies
          setFilteredMural(null);
        }
      })
      .finally(() => {
        if (!cancelled) {
          setFiltering(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [activePlayerParam, publicSlug]);

  // Reset pagination whenever player filter or search query changes
  useEffect(() => {
    setVisibleCount(PAGE_SIZE);
  }, [activePlayerParam, searchQuery, viewMode]);

  const playerSummaries = useMemo(() => {
    if (!campaignMural) return [];

    const countsByKey = new Map<string, { displayName: string; count: number }>();

    for (const playerName of campaignMural.players) {
      const key = normalizeText(playerName);
      if (!countsByKey.has(key)) {
        countsByKey.set(key, { displayName: playerName, count: 0 });
      }
    }

    for (const trophy of campaignMural.trophies) {
      const key = trophy.playerNormalizedKey || normalizeText(trophy.playerDisplayName);
      const existing = countsByKey.get(key);
      if (existing) {
        existing.count += 1;
      } else {
        countsByKey.set(key, { displayName: trophy.playerDisplayName, count: 1 });
      }
    }

    return Array.from(countsByKey.values()).sort(
      (a, b) => b.count - a.count || a.displayName.localeCompare(b.displayName, "pt-BR"),
    );
  }, [campaignMural]);

  const normalizedSearch = useMemo(() => normalizeText(searchQuery), [searchQuery]);

  const visiblePlayerChips = useMemo(() => {
    if (!normalizedSearch) return playerSummaries;
    return playerSummaries.filter((player) =>
      normalizeText(player.displayName).includes(normalizedSearch),
    );
  }, [normalizedSearch, playerSummaries]);

  const displayedTrophies = useMemo(() => {
    if (!campaignMural) return [];

    let source: TrophyResponse[];
    if (activePlayerParam) {
      if (filteredMural) {
        source = filteredMural.trophies;
      } else {
        const targetKey = normalizeText(activePlayerParam);
        source = campaignMural.trophies.filter(
          (trophy) =>
            normalizeText(trophy.playerDisplayName) === targetKey ||
            trophy.playerNormalizedKey === targetKey,
        );
      }
    } else {
      source = campaignMural.trophies;
    }

    if (normalizedSearch) {
      source = source.filter(
        (trophy) =>
          normalizeText(trophy.playerDisplayName).includes(normalizedSearch) ||
          trophy.playerNormalizedKey.includes(normalizedSearch),
      );
    }

    return sortTrophiesNewestFirst(source);
  }, [activePlayerParam, campaignMural, filteredMural, normalizedSearch]);

  const paginatedTrophies = useMemo(
    () => displayedTrophies.slice(0, visibleCount),
    [displayedTrophies, visibleCount],
  );

  const groupedByPlayer = useMemo(() => {
    const groups = new Map<string, { playerDisplayName: string; trophies: TrophyResponse[] }>();

    for (const trophy of displayedTrophies) {
      const key = trophy.playerNormalizedKey || normalizeText(trophy.playerDisplayName);
      const existing = groups.get(key);
      if (existing) {
        existing.trophies.push(trophy);
      } else {
        groups.set(key, {
          playerDisplayName: trophy.playerDisplayName,
          trophies: [trophy],
        });
      }
    }

    return Array.from(groups.values()).sort(
      (a, b) =>
        b.trophies.length - a.trophies.length ||
        a.playerDisplayName.localeCompare(b.playerDisplayName, "pt-BR"),
    );
  }, [displayedTrophies]);

  function handleSelectPlayer(playerName: string | null) {
    if (!playerName) {
      setSearchParams({}, { replace: true });
      return;
    }

    if (activePlayerParam && normalizeText(activePlayerParam) === normalizeText(playerName)) {
      setSearchParams({}, { replace: true });
      return;
    }

    setSearchParams({ player: playerName }, { replace: true });
  }

  const campaignName = campaignMural?.campaignName ?? "Mural da campanha";
  const totalUnlocked = campaignMural?.totalUnlocked ?? 0;
  const totalAdventurers = playerSummaries.length;

  return (
    <div className="flex min-h-screen flex-col paper-grid-bg text-ink">
      {/* Navegação do mural (Topbar pública) */}
      <header className="border-b border-line/50 bg-nav">
        <div className="mx-auto flex h-[80px] max-w-[1440px] items-center justify-between gap-4 px-5 md:h-[104px] md:px-8">
          <Link
            to={publicSlug ? `/mural/${publicSlug}` : "/"}
            className="inline-flex items-center gap-3"
            aria-label="Criticando — Mural público"
          >
            <img src="/mascot-d20.png" alt="" className="h-10 w-10 object-contain" />
            <span className="font-brand text-[28px] font-semibold leading-[31px] text-accent">
              Criticando
            </span>
          </Link>

          <span className="hidden text-[12px] font-normal leading-[18px] text-subtle sm:inline">
            Mural público · Sem login, sem spoilers.
          </span>
        </div>
      </header>

      {/* Histórias da campanha */}
      <main className="mx-auto flex w-full max-w-[1440px] flex-1 flex-col gap-6 px-5 py-6 md:px-14 md:py-14">
        {loading ? (
          <div className="flex flex-col gap-6">
            <div className="h-[211px] animate-pulse rounded-[12px] border border-line bg-surface p-6" />
            <div className="h-10 w-72 max-w-full animate-pulse rounded bg-parchment" />
            <div className="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3">
              {[0, 1, 2].map((idx) => (
                <div
                  key={idx}
                  className="h-[166px] animate-pulse rounded-[12px] border border-line bg-surface p-5"
                />
              ))}
            </div>
          </div>
        ) : notFound ? (
          <section className="mx-auto my-8 flex w-full max-w-[620px] flex-col items-center gap-6 rounded-[12px] border border-line bg-surface p-8 text-center shadow-paper">
            <img
              src="/mascot-d20.png"
              alt="Mímico D20"
              className="h-[120px] w-[120px] object-contain"
            />
            <div className="flex flex-col gap-2">
              <p className="text-[11px] font-semibold uppercase tracking-wide text-accent">
                MURAL NÃO ENCONTRADO
              </p>
              <h1 className="font-display text-[28px] font-semibold leading-[35px] text-ink">
                Esse caderno não foi encontrado na estante.
              </h1>
              <p className="text-[14px] leading-[21px] text-muted">
                Verifique se o link da campanha está completo ou peça ao narrador para digitar{" "}
                <span className="font-mono text-accent">!mural</span> no grupo do WhatsApp.
              </p>
            </div>
            <button
              type="button"
              onClick={() => void loadBaselineMural()}
              className="inline-flex h-[46px] items-center justify-center rounded-[8px] border border-line bg-nav px-5 text-[14px] font-semibold text-accent transition-colors hover:border-accent"
            >
              Tentar novamente
            </button>
          </section>
        ) : error ? (
          <section
            role="alert"
            className="mx-auto my-8 flex w-full max-w-[620px] flex-col items-center gap-4 rounded-[12px] border border-line bg-surface p-8 text-center shadow-paper"
          >
            <AlertCircleIcon className="h-8 w-8 text-error-ink" />
            <h1 className="font-display text-[24px] font-semibold text-ink">
              Não foi possível abrir o mural
            </h1>
            <p className="text-[14px] leading-[21px] text-subtle">{error}</p>
            <button
              type="button"
              onClick={() => void loadBaselineMural()}
              className="inline-flex h-[44px] items-center justify-center rounded-[8px] bg-accent px-5 text-[14px] font-semibold text-surface hover:bg-accent-hover"
            >
              Tentar novamente
            </button>
          </section>
        ) : (
          <>
            {/* Cabeçalho da campanha */}
            <section className="flex flex-col justify-between gap-6 rounded-[12px] border border-line bg-surface p-6 lg:flex-row lg:items-center">
              <div className="flex flex-col gap-3">
                <p className="text-[11px] font-semibold uppercase leading-[15px] tracking-wide text-accent">
                  MURAL DE CONQUISTAS &nbsp;/&nbsp; {campaignName}
                </p>
                <h1 className="font-display text-[32px] font-bold leading-[38px] text-ink md:text-[40px] md:leading-[47px]">
                  {campaignName}
                </h1>
                <p className="text-[14px] font-normal leading-[21px] text-muted">
                  Os dados passam. As boas histórias ficam.
                </p>
                <div className="inline-flex w-fit flex-col gap-1 rounded-[12px] bg-parchment px-3 py-3 sm:flex-row sm:items-center sm:gap-2">
                  <span className="font-mono text-[12px] font-normal leading-[18px] text-accent">
                    !mural
                  </span>
                  <span className="text-[12px] font-normal leading-[18px] text-subtle">
                    Digite no grupo do WhatsApp para ver este link.
                  </span>
                </div>
              </div>

              <div className="flex shrink-0 items-center gap-6" aria-label="Resumo de feitos">
                <div className="flex flex-col gap-1">
                  <span className="font-display text-[28px] font-semibold leading-[35px] text-accent">
                    {totalUnlocked}
                  </span>
                  <span className="text-[12px] font-normal leading-[18px] text-muted">
                    troféus liberados
                  </span>
                </div>
                <div className="flex flex-col gap-1">
                  <span className="font-display text-[28px] font-semibold leading-[35px] text-accent">
                    {totalAdventurers}
                  </span>
                  <span className="text-[12px] font-normal leading-[18px] text-muted">
                    aventureiros
                  </span>
                </div>
              </div>
            </section>

            {/* Empty State ("Mural · Primeiro capítulo" — sem spoilers!) */}
            {totalUnlocked === 0 ? (
              <section className="mx-auto my-4 flex w-full max-w-[620px] flex-col items-center gap-6 rounded-[12px] border border-line bg-surface p-8 text-center">
                <img
                  src="/mascot-d20.png"
                  alt="Mímico D20"
                  className="h-[136px] w-[136px] object-contain"
                />
                <h2 className="font-display text-[28px] font-semibold leading-[35px] text-ink">
                  Esse caderno ainda
                  <br />
                  está esperando uma história.
                </h2>
                <p className="max-w-[500px] text-[14px] font-normal leading-[21px] text-muted">
                  Assim que o narrador enviar a primeira figurinha, o feito aparece aqui. O Mímico
                  já está de olho nos dados.
                </p>
                <span className="inline-flex h-[40px] items-center rounded-full border border-ink bg-nav px-4 text-[12px] font-normal leading-[18px] text-subtle">
                  Aguardando a primeira conquista
                </span>
              </section>
            ) : (
              <>
                {/* Filtro de aventureiros */}
                <section
                  aria-labelledby="mural-players-heading"
                  className="flex flex-col gap-4"
                >
                  <div className="flex flex-col gap-4 md:flex-row md:items-center md:justify-between">
                    <h2
                      id="mural-players-heading"
                      className="font-display text-[28px] font-semibold leading-[35px] text-ink-soft"
                    >
                      Quem brilhou na mesa?
                    </h2>

                    <div className="relative w-full md:w-[340px]">
                      <SearchIcon className="pointer-events-none absolute left-3 top-1/2 h-[18px] w-[18px] -translate-y-1/2 text-muted" />
                      <input
                        type="search"
                        value={searchQuery}
                        onChange={(event) => setSearchQuery(event.target.value)}
                        placeholder="Buscar por nome do jogador..."
                        aria-label="Buscar por nome do jogador"
                        className="h-[47px] w-full rounded-[12px] border border-line bg-surface pl-10 pr-3 text-[14px] font-normal leading-[21px] text-ink placeholder:text-muted focus:border-accent focus:outline-none"
                      />
                    </div>
                  </div>

                  {/* Chips de jogadores */}
                  <div
                    role="group"
                    aria-label="Filtrar troféus por jogador"
                    className="flex flex-wrap items-center gap-2"
                  >
                    <button
                      type="button"
                      aria-pressed={!activePlayerParam}
                      onClick={() => handleSelectPlayer(null)}
                      className={`inline-flex h-[38px] items-center rounded-full px-3 text-[12px] font-normal leading-[18px] transition-colors ${
                        !activePlayerParam
                          ? "bg-accent text-surface"
                          : "border border-ink bg-nav text-subtle hover:border-accent hover:text-accent"
                      }`}
                    >
                      Todos · {totalUnlocked}
                    </button>

                    {visiblePlayerChips.map((player) => {
                      const isSelected =
                        activePlayerParam !== null &&
                        normalizeText(activePlayerParam) === normalizeText(player.displayName);
                      return (
                        <button
                          key={player.displayName}
                          type="button"
                          aria-pressed={isSelected}
                          onClick={() => handleSelectPlayer(player.displayName)}
                          className={`inline-flex h-[40px] items-center rounded-full px-3 text-[12px] font-normal leading-[18px] transition-colors ${
                            isSelected
                              ? "bg-accent text-surface"
                              : "border border-ink bg-nav text-subtle hover:border-accent hover:text-accent"
                          }`}
                        >
                          {player.displayName} · {player.count}
                        </button>
                      );
                    })}
                  </div>
                </section>

                {/* Últimos troféus liberados */}
                <section
                  aria-labelledby="mural-trophies-heading"
                  className="flex flex-col gap-4"
                >
                  <div className="flex flex-wrap items-center justify-between gap-3">
                    <h2
                      id="mural-trophies-heading"
                      className="font-display text-[20px] font-semibold leading-[26px] text-ink-soft"
                    >
                      {activePlayerParam
                        ? `Feitos de ${activePlayerParam}`
                        : "Últimos feitos da campanha"}
                    </h2>

                    {!activePlayerParam && playerSummaries.length > 1 && (
                      <div
                        role="group"
                        aria-label="Modo de visualização dos troféus"
                        className="inline-flex items-center rounded-full border border-line bg-nav p-0.5"
                      >
                        <button
                          type="button"
                          onClick={() => setViewMode("recent")}
                          aria-pressed={viewMode === "recent"}
                          className={`rounded-full px-3 py-1 text-[12px] font-normal leading-[18px] transition-colors ${
                            viewMode === "recent"
                              ? "bg-accent text-surface"
                              : "text-subtle hover:text-ink"
                          }`}
                        >
                          Recentes
                        </button>
                        <button
                          type="button"
                          onClick={() => setViewMode("grouped")}
                          aria-pressed={viewMode === "grouped"}
                          className={`rounded-full px-3 py-1 text-[12px] font-normal leading-[18px] transition-colors ${
                            viewMode === "grouped"
                              ? "bg-accent text-surface"
                              : "text-subtle hover:text-ink"
                          }`}
                        >
                          Por jogador
                        </button>
                      </div>
                    )}
                  </div>

                  {filtering ? (
                    <div className="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3">
                      {[0, 1, 2].map((idx) => (
                        <div
                          key={idx}
                          className="h-[166px] animate-pulse rounded-[12px] border border-line bg-surface p-5"
                        />
                      ))}
                    </div>
                  ) : displayedTrophies.length === 0 ? (
                    <div className="flex flex-col items-center justify-center gap-3 rounded-[12px] border border-line bg-surface px-6 py-10 text-center">
                      <p className="text-[15px] font-semibold text-ink">
                        Nenhum troféu encontrado para este filtro
                      </p>
                      <p className="text-[13px] text-muted">
                        Apenas conquistas já desbloqueadas aparecem no mural.
                      </p>
                      <button
                        type="button"
                        onClick={() => {
                          setSearchQuery("");
                          handleSelectPlayer(null);
                        }}
                        className="mt-1 inline-flex h-[42px] items-center rounded-[8px] border border-line bg-nav px-4 text-[13px] font-semibold text-accent hover:border-accent"
                      >
                        Mostrar todos os troféus
                      </button>
                    </div>
                  ) : viewMode === "grouped" && !activePlayerParam ? (
                    <div className="flex flex-col gap-6">
                      {groupedByPlayer.map((group) => (
                        <div key={group.playerDisplayName} className="flex flex-col gap-3">
                          <div className="flex items-center justify-between gap-2">
                            <h3 className="font-display text-[18px] font-semibold text-ink">
                              {group.playerDisplayName}
                            </h3>
                            <span className="rounded-full bg-parchment px-3 py-1 text-[12px] text-subtle">
                              {group.trophies.length}{" "}
                              {group.trophies.length === 1 ? "troféu" : "troféus"}
                            </span>
                          </div>
                          <div className="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3">
                            {group.trophies.map((trophy) => (
                              <TrophyCard
                                key={trophy.id}
                                trophy={trophy}
                                onSelectPlayer={handleSelectPlayer}
                              />
                            ))}
                          </div>
                        </div>
                      ))}
                    </div>
                  ) : (
                    <>
                      <div className="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3">
                        {paginatedTrophies.map((trophy) => (
                          <TrophyCard
                            key={trophy.id}
                            trophy={trophy}
                            onSelectPlayer={handleSelectPlayer}
                          />
                        ))}
                      </div>

                      {/* Mais memórias */}
                      <div className="flex flex-col items-center gap-3 pt-2 text-center">
                        <p className="text-[12px] font-normal leading-[18px] text-subtle">
                          Mostrando {paginatedTrophies.length} de {displayedTrophies.length}{" "}
                          {displayedTrophies.length === 1
                            ? "troféu desbloqueado"
                            : "troféus desbloqueados"}
                        </p>

                        {paginatedTrophies.length < displayedTrophies.length && (
                          <button
                            type="button"
                            onClick={() => setVisibleCount((count) => count + PAGE_SIZE)}
                            className="inline-flex h-[46px] items-center justify-center rounded-[8px] border border-line bg-nav px-4 text-[14px] font-semibold leading-[20px] text-accent transition-colors hover:border-accent"
                          >
                            Carregar mais troféus
                          </button>
                        )}

                        <p className="text-[12px] font-normal leading-[18px] text-subtle">
                          Só os feitos conquistados aparecem aqui.
                        </p>
                      </div>
                    </>
                  )}
                </section>
              </>
            )}
          </>
        )}
      </main>

      {/* Rodapé do mural */}
      <footer className="mx-auto flex w-full max-w-[1440px] flex-col items-center px-6 py-6 text-center">
        <p className="text-[12px] font-normal leading-[18px] text-subtle">
          Criticando · Histórias da mesa, guardadas com carinho.
        </p>
      </footer>
    </div>
  );
}
