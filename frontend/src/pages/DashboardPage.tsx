import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import {
  ApiError,
  getPublicMural,
  listCampaignAchievements,
  listCampaigns,
} from "../api/client";
import type {
  AchievementResponse,
  CampaignResponse,
  TrophyResponse,
} from "../api/client";
import { useSession } from "../auth/SessionContext";
import { AchievementCatalog } from "../components/AchievementCatalog";
import type { AchievementTab } from "../components/AchievementCatalog";
import { CampaignSettingsModal } from "../components/CampaignSettingsModal";
import {
  AlertCircleIcon,
  CheckIcon,
  ChevronDownIcon,
  ExternalLinkIcon,
  PlusIcon,
  SettingsIcon,
} from "../components/Icons";
import { NewAchievementModal } from "../components/NewAchievementModal";
import { NewCampaignModal } from "../components/NewCampaignModal";
import { QuickAwardPanel } from "../components/QuickAwardPanel";
import {
  WhatsappGatewayBanner,
  WhatsappGatewaySlot,
} from "../components/WhatsappGatewaySlot";
import { useWhatsappGateway } from "../hooks/useWhatsappGateway";

const SELECTED_CAMPAIGN_STORAGE_KEY = "criticando.selected-campaign-id";

function normalizeName(value: string): string {
  return value
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .trim()
    .toLowerCase();
}

export function DashboardPage() {
  const { token, user, signOut } = useSession();
  const navigate = useNavigate();

  // Campaigns state
  const [campaigns, setCampaigns] = useState<CampaignResponse[]>([]);
  const [campaignsLoading, setCampaignsLoading] = useState(true);
  const [campaignsError, setCampaignsError] = useState<string | null>(null);
  const [selectedCampaignId, setSelectedCampaignId] = useState<string | null>(() =>
    window.localStorage.getItem(SELECTED_CAMPAIGN_STORAGE_KEY),
  );

  // Achievements state
  const [achievements, setAchievements] = useState<AchievementResponse[]>([]);
  const [achievementsLoading, setAchievementsLoading] = useState(false);
  const [achievementsError, setAchievementsError] = useState<string | null>(null);
  const [selectedAchievementId, setSelectedAchievementId] = useState<string | null>(null);
  const [activeTab, setActiveTab] = useState<AchievementTab>("GLOBAL");

  // Campaign stats & autocomplete players (hydrated from GET /api/public/mural/{publicSlug})
  const [trophyCount, setTrophyCount] = useState<number>(0);
  const [knownPlayers, setKnownPlayers] = useState<string[]>([]);

  // Modals & UI feedback
  const [campaignModalOpen, setCampaignModalOpen] = useState(false);
  const [achievementModalOpen, setAchievementModalOpen] = useState(false);
  const [campaignSettingsModalOpen, setCampaignSettingsModalOpen] = useState(false);
  const [editingAchievement, setEditingAchievement] = useState<AchievementResponse | null>(
    null,
  );
  const [copiedMuralLink, setCopiedMuralLink] = useState(false);
  const [profileMenuOpen, setProfileMenuOpen] = useState(false);

  const profileMenuRef = useRef<HTMLDivElement | null>(null);
  const playerInputRef = useRef<HTMLInputElement>(null);

  const handleUnauthorized = useCallback(() => {
    signOut();
    navigate("/login", { replace: true });
  }, [navigate, signOut]);

  const whatsappGateway = useWhatsappGateway({
    token,
    autoWakeOnMount: true,
    onUnauthorized: handleUnauthorized,
  });

  const loadCampaigns = useCallback(async () => {
    if (!token) return;

    setCampaignsLoading(true);
    setCampaignsError(null);
    try {
      const list = await listCampaigns(token);
      setCampaigns(list);
      setSelectedCampaignId((currentId) => {
        if (currentId && list.some((item) => item.id === currentId)) {
          return currentId;
        }
        return list[0]?.id ?? null;
      });
    } catch (cause: unknown) {
      if (cause instanceof ApiError) {
        if (cause.status === 401) {
          handleUnauthorized();
          return;
        }
        setCampaignsError(cause.message || "Não foi possível carregar suas campanhas.");
      } else {
        setCampaignsError("Não foi possível carregar suas campanhas. Verifique sua conexão.");
      }
    } finally {
      setCampaignsLoading(false);
    }
  }, [handleUnauthorized, token]);

  useEffect(() => {
    void loadCampaigns();
  }, [loadCampaigns]);

  const selectedCampaign = useMemo(
    () => campaigns.find((item) => item.id === selectedCampaignId) ?? null,
    [campaigns, selectedCampaignId],
  );

  useEffect(() => {
    if (selectedCampaignId) {
      window.localStorage.setItem(SELECTED_CAMPAIGN_STORAGE_KEY, selectedCampaignId);
    } else {
      window.localStorage.removeItem(SELECTED_CAMPAIGN_STORAGE_KEY);
    }
  }, [selectedCampaignId]);

  const loadAchievements = useCallback(async () => {
    if (!token || !selectedCampaign) {
      setAchievements([]);
      setSelectedAchievementId(null);
      setAchievementsError(null);
      return;
    }

    setAchievementsLoading(true);
    setAchievementsError(null);
    try {
      const list = await listCampaignAchievements(token, selectedCampaign.id);
      setAchievements(list);
      setSelectedAchievementId((currentId) => {
        if (currentId && list.some((item) => item.id === currentId)) {
          return currentId;
        }
        return list[0]?.id ?? null;
      });
    } catch (cause: unknown) {
      if (cause instanceof ApiError) {
        if (cause.status === 401) {
          handleUnauthorized();
          return;
        }
        setAchievementsError(cause.message || "Não foi possível carregar as conquistas.");
      } else {
        setAchievementsError("Não foi possível carregar as conquistas desta campanha.");
      }
    } finally {
      setAchievementsLoading(false);
    }
  }, [handleUnauthorized, selectedCampaign, token]);

  useEffect(() => {
    void loadAchievements();
  }, [loadAchievements]);

  // Hydrate trophy count and known player suggestions from public mural endpoint (best-effort)
  useEffect(() => {
    if (!selectedCampaign) {
      setTrophyCount(0);
      setKnownPlayers([]);
      return;
    }

    let active = true;
    setTrophyCount(0);
    setKnownPlayers([]);

    getPublicMural(selectedCampaign.publicSlug)
      .then((mural) => {
        if (!active) return;
        setTrophyCount(mural.totalUnlocked);
        setKnownPlayers(mural.players);
      })
      .catch(() => {
        if (!active) return;
        setTrophyCount(0);
        setKnownPlayers([]);
      });

    return () => {
      active = false;
    };
  }, [selectedCampaign]);

  // Close profile menu on outside click or Escape
  useEffect(() => {
    if (!profileMenuOpen) return;

    function handlePointerDown(event: MouseEvent) {
      if (
        profileMenuRef.current &&
        !profileMenuRef.current.contains(event.target as Node)
      ) {
        setProfileMenuOpen(false);
      }
    }

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        setProfileMenuOpen(false);
      }
    }

    document.addEventListener("mousedown", handlePointerDown);
    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("mousedown", handlePointerDown);
      document.removeEventListener("keydown", handleKeyDown);
    };
  }, [profileMenuOpen]);

  const selectedAchievement = useMemo(
    () => achievements.find((item) => item.id === selectedAchievementId) ?? null,
    [achievements, selectedAchievementId],
  );

  function handleSelectCampaign(campaignId: string) {
    setSelectedCampaignId(campaignId);
    setSelectedAchievementId(null);
  }

  function handleCampaignCreated(created: CampaignResponse) {
    setCampaigns((previous) => [created, ...previous.filter((c) => c.id !== created.id)]);
    setSelectedCampaignId(created.id);
    setSelectedAchievementId(null);
    setCampaignModalOpen(false);
  }

  function handleAchievementCreated(created: AchievementResponse) {
    setAchievements((previous) => [created, ...previous]);
    setSelectedAchievementId(created.id);
    setActiveTab("CAMPAIGN");
    setAchievementModalOpen(false);
  }

  function handleAchievementUpdated(updated: AchievementResponse) {
    setEditingAchievement(null);
    setSelectedAchievementId(updated.id);
    setActiveTab(updated.scope === "GLOBAL" ? "GLOBAL" : "CAMPAIGN");
    void loadAchievements();
  }

  function handleCampaignUpdated(updated: CampaignResponse) {
    setCampaigns((previous) =>
      previous.map((item) => (item.id === updated.id ? updated : item)),
    );
    setCampaignSettingsModalOpen(false);
  }

  function handleCampaignDeleted(deletedId: string) {
    const remaining = campaigns.filter((item) => item.id !== deletedId);
    setCampaigns(remaining);
    setSelectedCampaignId(remaining[0]?.id ?? null);
    setSelectedAchievementId(null);
    setCampaignSettingsModalOpen(false);
  }

  function handleTrophyAwarded(trophy: TrophyResponse) {
    setTrophyCount((count) => count + 1);
    setKnownPlayers((previous) => {
      const normalized = normalizeName(trophy.playerDisplayName);
      if (previous.some((name) => normalizeName(name) === normalized)) {
        return previous;
      }
      return [trophy.playerDisplayName, ...previous];
    });
  }

  function handleAchievementDeleted(deleted: AchievementResponse) {
    setEditingAchievement((current) => (current?.id === deleted.id ? null : current));
    setAchievements((previous) => {
      const remaining = previous.filter((item) => item.id !== deleted.id);
      setSelectedAchievementId((currentId) =>
        currentId === deleted.id ? (remaining[0]?.id ?? null) : currentId,
      );
      return remaining;
    });
  }

  async function handleCopyMuralLink() {
    if (!selectedCampaign) return;
    const url = `${window.location.origin}/mural/${selectedCampaign.publicSlug}`;
    try {
      await navigator.clipboard.writeText(url);
      setCopiedMuralLink(true);
      window.setTimeout(() => setCopiedMuralLink(false), 2200);
    } catch {
      setCopiedMuralLink(false);
    }
  }

  const narratorName = user?.name ?? "Narrador";
  const narratorInitial = narratorName.charAt(0).toUpperCase();

  return (
    <div className="flex min-h-screen flex-col paper-grid-bg text-ink">
      {/* Topbar fixa */}
      <header className="sticky top-0 z-30 border-b border-line/60 bg-surface">
        <div className="mx-auto flex h-[80px] max-w-[1440px] items-center gap-4 px-5 lg:h-[95px] lg:px-6">
          {/* Brand */}
          <Link
            to="/dashboard"
            className="inline-flex shrink-0 items-center gap-3 text-decoration-none"
            aria-label="Criticando — Portal do Narrador"
          >
            <img src="/mascot-d20.png" alt="" className="h-10 w-10 object-contain" />
            <span className="font-brand text-[28px] font-semibold leading-[31px] text-accent">
              Criticando
            </span>
          </Link>

          {/* Desktop toolbar controls */}
          <div className="hidden min-w-0 flex-1 items-center gap-4 lg:flex">
            {campaigns.length > 0 && (
              <div className="relative">
                <select
                  aria-label="Selecionar campanha ativa"
                  value={selectedCampaignId ?? ""}
                  onChange={(event) => handleSelectCampaign(event.target.value)}
                  className="h-[47px] max-w-[260px] appearance-none truncate rounded-[12px] border border-line bg-nav pl-3 pr-9 text-[14px] font-normal leading-[21px] text-ink focus:border-accent focus:outline-none"
                >
                  {campaigns.map((campaign) => (
                    <option key={campaign.id} value={campaign.id}>
                      {campaign.name}
                    </option>
                  ))}
                </select>
                <ChevronDownIcon className="pointer-events-none absolute right-3 top-1/2 h-4 w-4 -translate-y-1/2 text-subtle" />
              </div>
            )}

            <button
              type="button"
              onClick={() => setCampaignModalOpen(true)}
              className="inline-flex h-[46px] shrink-0 items-center gap-2 rounded-[8px] border border-line bg-nav px-3 text-[14px] font-semibold leading-[20px] text-accent transition-colors hover:border-accent"
            >
              <PlusIcon className="h-[18px] w-[18px]" />
              <span>Nova campanha</span>
            </button>

            <WhatsappGatewaySlot gateway={whatsappGateway} />

            {selectedCampaign && (
              <button
                type="button"
                onClick={handleCopyMuralLink}
                className="inline-flex h-[44px] shrink-0 items-center gap-1.5 rounded-[8px] px-3 text-[14px] font-semibold leading-[20px] text-accent transition-colors hover:bg-parchment/60"
              >
                {copiedMuralLink ? (
                  <>
                    <CheckIcon className="h-4 w-4 text-success-ink" />
                    <span className="text-success-ink">Link copiado!</span>
                  </>
                ) : (
                  <span>Copiar link do Mural</span>
                )}
              </button>
            )}
          </div>

          {/* Profile area */}
          <div className="relative ml-auto shrink-0" ref={profileMenuRef}>
            <button
              type="button"
              onClick={() => setProfileMenuOpen((open) => !open)}
              aria-expanded={profileMenuOpen}
              aria-haspopup="menu"
              className="inline-flex items-center gap-2 rounded-full py-1 pl-1 pr-2 transition-colors hover:bg-parchment/60"
            >
              {user?.picture ? (
                <img
                  src={user.picture}
                  alt={narratorName}
                  referrerPolicy="no-referrer"
                  className="h-8 w-8 rounded-full border border-line object-cover"
                />
              ) : (
                <span className="flex h-8 w-8 items-center justify-center rounded-full bg-[#92977a] text-[13px] font-semibold text-surface">
                  {narratorInitial}
                </span>
              )}
              <span className="hidden items-center gap-1 text-[12px] font-normal leading-[18px] text-muted lg:inline-flex">
                <span>{narratorName}</span>
                <ChevronDownIcon className="h-3.5 w-3.5" />
              </span>
            </button>

            {profileMenuOpen && (
              <div
                role="menu"
                className="absolute right-0 top-[calc(100%+8px)] z-40 w-56 rounded-[12px] border border-line bg-surface p-2 shadow-paper"
              >
                <div className="border-b border-line/70 px-3 py-2">
                  <p className="truncate text-[13px] font-semibold text-ink">{narratorName}</p>
                  {user?.email && (
                    <p className="truncate text-[12px] text-muted">{user.email}</p>
                  )}
                </div>
                <button
                  type="button"
                  role="menuitem"
                  onClick={handleUnauthorized}
                  className="mt-1 flex w-full items-center justify-between rounded-[8px] px-3 py-2 text-left text-[13px] font-semibold text-accent transition-colors hover:bg-parchment/70"
                >
                  <span>Sair da conta</span>
                </button>
              </div>
            )}
          </div>
        </div>
      </header>

      {/* Mobile campaign controls (matches Figma Mobile 390 frame) */}
      <div className="mx-auto flex w-full max-w-[1440px] flex-col gap-3 px-5 pt-5 lg:hidden">
        {campaigns.length > 0 && (
          <div className="flex flex-col gap-2">
            <label
              htmlFor="mobile-campaign-select"
              className="text-[14px] font-semibold leading-[20px] text-ink"
            >
              Campanha ativa
            </label>
            <div className="relative">
              <select
                id="mobile-campaign-select"
                value={selectedCampaignId ?? ""}
                onChange={(event) => handleSelectCampaign(event.target.value)}
                className="h-[47px] w-full appearance-none rounded-[12px] border border-line bg-nav pl-3 pr-9 text-[14px] font-normal leading-[21px] text-ink focus:border-accent focus:outline-none"
              >
                {campaigns.map((campaign) => (
                  <option key={campaign.id} value={campaign.id}>
                    {campaign.name}
                  </option>
                ))}
              </select>
              <ChevronDownIcon className="pointer-events-none absolute right-3 top-1/2 h-4 w-4 -translate-y-1/2 text-accent" />
            </div>
          </div>
        )}

        <div className="flex flex-wrap items-center gap-3">
          <button
            type="button"
            onClick={() => setCampaignModalOpen(true)}
            className="inline-flex h-[46px] items-center gap-2 rounded-[8px] border border-line bg-nav px-3 text-[14px] font-semibold leading-[20px] text-accent transition-colors hover:border-accent"
          >
            <PlusIcon className="h-[18px] w-[18px]" />
            <span>Nova campanha</span>
          </button>

          {selectedCampaign && (
            <button
              type="button"
              onClick={handleCopyMuralLink}
              className="inline-flex h-[44px] items-center gap-1.5 rounded-[8px] px-3 text-[14px] font-semibold leading-[20px] text-accent transition-colors hover:bg-parchment/60"
            >
              {copiedMuralLink ? (
                <>
                  <CheckIcon className="h-4 w-4 text-success-ink" />
                  <span className="text-success-ink">Copiado!</span>
                </>
              ) : (
                <span>Copiar mural</span>
              )}
            </button>
          )}
        </div>

        <div>
          <WhatsappGatewaySlot gateway={whatsappGateway} />
        </div>
      </div>

      {/* Main Content ("Caderno da campanha") */}
      <main className="mx-auto flex w-full max-w-[1440px] flex-1 flex-col gap-6 px-5 py-6 md:px-12 md:py-12">
        <WhatsappGatewayBanner gateway={whatsappGateway} />
        {campaignsLoading ? (
          <div className="flex flex-col gap-6">
            <div className="flex flex-col gap-2">
              <div className="h-4 w-56 animate-pulse rounded bg-parchment" />
              <div className="h-11 w-96 max-w-full animate-pulse rounded bg-parchment" />
              <div className="h-5 w-72 max-w-full animate-pulse rounded bg-parchment/70" />
            </div>
            <div className="h-64 animate-pulse rounded-[12px] border border-line bg-surface p-5 shadow-paper" />
          </div>
        ) : campaignsError ? (
          <section
            role="alert"
            className="flex flex-col items-start gap-4 rounded-[12px] border border-line bg-surface p-6 shadow-paper"
          >
            <div className="flex items-center gap-2 text-[15px] font-semibold text-error-ink">
              <AlertCircleIcon className="h-5 w-5" />
              <span>Erro ao carregar campanhas</span>
            </div>
            <p className="text-[14px] text-subtle">{campaignsError}</p>
            <button
              type="button"
              onClick={() => void loadCampaigns()}
              className="inline-flex h-[44px] items-center justify-center rounded-[8px] bg-accent px-4 text-[14px] font-semibold text-surface hover:bg-accent-hover"
            >
              Tentar novamente
            </button>
          </section>
        ) : !selectedCampaign ? (
          <section className="mx-auto my-8 flex w-full max-w-[540px] flex-col items-center gap-5 rounded-[12px] border border-line bg-surface p-8 text-center shadow-paper">
            <img src="/mascot-d20.png" alt="Mímico D20" className="h-24 w-24 object-contain" />
            <div className="flex flex-col gap-2">
              <p className="text-[11px] font-semibold uppercase tracking-wide text-accent">
                SALA DO NARRADOR
              </p>
              <h1 className="font-display text-[28px] font-semibold leading-[35px] text-ink">
                Comece sua primeira campanha
              </h1>
              <p className="text-[14px] leading-[21px] text-muted">
                Cadastre sua mesa e o destino no WhatsApp para liberar o disparo rápido de
                conquistas, figurinhas e o mural público de troféus.
              </p>
            </div>
            <button
              type="button"
              onClick={() => setCampaignModalOpen(true)}
              className="inline-flex h-[44px] items-center justify-center gap-2 rounded-[8px] bg-accent px-5 text-[14px] font-semibold text-surface transition-colors hover:bg-accent-hover"
            >
              <PlusIcon className="h-[18px] w-[18px]" />
              <span>Criar primeira campanha</span>
            </button>
          </section>
        ) : (
          <>
            {/* Session Header ("Cabeçalho da sessão") */}
            <section className="flex flex-col justify-between gap-6 md:flex-row md:items-end">
              <div className="flex flex-col gap-2">
                <p className="text-[11px] font-semibold uppercase leading-[15px] tracking-wide text-accent">
                  SALA DO NARRADOR &nbsp;/&nbsp; {selectedCampaign.name}
                </p>
                <h1 className="font-display text-[32px] font-bold leading-[38px] text-ink md:text-[40px] md:leading-[47px]">
                  O que a mesa aprontou hoje?
                </h1>
                <p className="text-[14px] font-normal leading-[21px] text-subtle">
                  Escolha um feito. Dê nome à lenda. Envie uma figurinha.
                </p>
              </div>

              <div className="flex shrink-0 items-center gap-6" aria-label="Resumo da campanha">
                <div className="flex flex-col gap-1">
                  <span className="font-display text-[28px] font-semibold leading-[35px] text-accent">
                    {trophyCount}
                  </span>
                  <span className="text-[12px] font-normal leading-[18px] text-subtle">
                    troféus
                  </span>
                </div>
                <div className="flex flex-col gap-1">
                  <span className="font-display text-[28px] font-semibold leading-[35px] text-accent">
                    {knownPlayers.length}
                  </span>
                  <span className="text-[12px] font-normal leading-[18px] text-subtle">
                    jogadores
                  </span>
                </div>
              </div>
            </section>

            {/* Quick Award Panel ("Disparo rápido") */}
            {token && (
              <QuickAwardPanel
                token={token}
                campaignId={selectedCampaign.id}
                achievements={achievements}
                selectedAchievement={selectedAchievement}
                onSelectAchievement={(item) => setSelectedAchievementId(item.id)}
                knownPlayers={knownPlayers}
                onTrophyAwarded={handleTrophyAwarded}
                onUnauthorized={handleUnauthorized}
                playerInputRef={playerInputRef}
              />
            )}

            {/* Achievement Catalog ("Arsenal de conquistas") */}
            <AchievementCatalog
              achievements={achievements}
              loading={achievementsLoading}
              error={achievementsError}
              selectedAchievementId={selectedAchievementId}
              activeTab={activeTab}
              onTabChange={setActiveTab}
              onSelectAchievement={(item) => setSelectedAchievementId(item.id)}
              onEditAchievement={(item) => setEditingAchievement(item)}
              onDeleteAchievement={handleAchievementDeleted}
              onOpenCreateModal={() => setAchievementModalOpen(true)}
              onRetry={() => void loadAchievements()}
            />
          </>
        )}
      </main>

      {/* Footer ("Rodapé da campanha") */}
      <footer className="mx-auto flex w-full max-w-[1440px] flex-col items-start justify-between gap-3 px-5 py-6 text-[12px] font-normal leading-[18px] sm:flex-row sm:items-center md:px-8 md:py-8">
        <p className="text-subtle">Criticando · Cada mesa tem suas lendas.</p>
        {selectedCampaign && (
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
            <Link
              to={`/mural/${selectedCampaign.publicSlug}`}
              target="_blank"
              rel="noreferrer"
              className="inline-flex items-center gap-1 text-accent transition-opacity hover:opacity-80"
            >
              <span>Mural público</span>
              <ExternalLinkIcon className="h-3.5 w-3.5" />
            </Link>
            <span aria-hidden="true" className="text-subtle">
              ·
            </span>
            <button
              type="button"
              onClick={() => setCampaignSettingsModalOpen(true)}
              className="inline-flex items-center gap-1 text-accent transition-opacity hover:opacity-80"
            >
              <SettingsIcon className="h-3.5 w-3.5" />
              <span>Configurações da campanha</span>
            </button>
          </div>
        )}
      </footer>

      {/* Modals / Form Overlays */}
      {campaignModalOpen && token && (
        <NewCampaignModal
          token={token}
          onClose={() => setCampaignModalOpen(false)}
          onCreated={handleCampaignCreated}
          onUnauthorized={handleUnauthorized}
        />
      )}

      {campaignSettingsModalOpen && token && selectedCampaign && (
        <CampaignSettingsModal
          key={selectedCampaign.id}
          token={token}
          campaign={selectedCampaign}
          onClose={() => setCampaignSettingsModalOpen(false)}
          onUpdated={handleCampaignUpdated}
          onDeleted={handleCampaignDeleted}
          onUnauthorized={handleUnauthorized}
        />
      )}

      {achievementModalOpen && token && selectedCampaign && (
        <NewAchievementModal
          token={token}
          campaignId={selectedCampaign.id}
          campaignName={selectedCampaign.name}
          onClose={() => setAchievementModalOpen(false)}
          onCreated={handleAchievementCreated}
          onUnauthorized={handleUnauthorized}
        />
      )}

      {editingAchievement && token && selectedCampaign && (
        <NewAchievementModal
          key={editingAchievement.id}
          token={token}
          campaignId={selectedCampaign.id}
          campaignName={selectedCampaign.name}
          initialAchievement={editingAchievement}
          onClose={() => setEditingAchievement(null)}
          onUpdated={handleAchievementUpdated}
          onUnauthorized={handleUnauthorized}
        />
      )}
    </div>
  );
}
