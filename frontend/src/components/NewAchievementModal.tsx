import { useEffect, useRef, useState } from "react";
import type { ChangeEvent, FormEvent } from "react";
import {
  ApiError,
  createCampaignAchievement,
  updateCampaignAchievement,
} from "../api/client";
import type { AchievementResponse } from "../api/client";
import { AlertCircleIcon, ArrowLeftIcon, CheckIcon, SendIcon, UploadIcon } from "./Icons";
import { StickerThumbnail } from "./StickerThumbnail";

interface NewAchievementModalProps {
  token: string;
  campaignId: string;
  campaignName: string;
  initialAchievement?: AchievementResponse | null;
  onClose: () => void;
  onCreated?: (achievement: AchievementResponse) => void;
  onUpdated?: (achievement: AchievementResponse) => void;
  onUnauthorized: () => void;
}

const MAX_FILE_SIZE_BYTES = 5 * 1024 * 1024;
const ALLOWED_IMAGE_TYPES = new Set(["image/png", "image/jpeg", "image/webp"]);

export function NewAchievementModal({
  token,
  campaignId,
  campaignName,
  initialAchievement = null,
  onClose,
  onCreated,
  onUpdated,
  onUnauthorized,
}: NewAchievementModalProps) {
  const isEditing = Boolean(initialAchievement);
  const isEditingGlobal = initialAchievement?.scope === "GLOBAL";
  const existingImageUrl =
    initialAchievement?.originalImageUrl || initialAchievement?.stickerWebpUrl || null;

  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const [title, setTitle] = useState(initialAchievement?.title ?? "");
  const [description, setDescription] = useState(initialAchievement?.description ?? "");
  const [imageFile, setImageFile] = useState<File | null>(null);
  const [previewUrl, setPreviewUrl] = useState<string | null>(existingImageUrl);
  const [dimensions, setDimensions] = useState<{ width: number; height: number } | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape" && !submitting) {
        onClose();
      }
    }

    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [onClose, submitting]);

  useEffect(() => {
    if (!imageFile) {
      setPreviewUrl(existingImageUrl);
      setDimensions(null);
      return;
    }

    const objectUrl = URL.createObjectURL(imageFile);
    setPreviewUrl(objectUrl);

    const img = new Image();
    img.onload = () => {
      setDimensions({ width: img.naturalWidth, height: img.naturalHeight });
    };
    img.onerror = () => {
      setDimensions(null);
    };
    img.src = objectUrl;

    return () => {
      URL.revokeObjectURL(objectUrl);
    };
  }, [existingImageUrl, imageFile]);

  function handleFileChange(event: ChangeEvent<HTMLInputElement>) {
    setError(null);
    const selected = event.target.files?.[0];
    if (!selected) return;

    if (!ALLOWED_IMAGE_TYPES.has(selected.type)) {
      setError("Formato inválido. Selecione uma imagem WebP, PNG ou JPG.");
      event.target.value = "";
      return;
    }

    if (selected.size > MAX_FILE_SIZE_BYTES) {
      setError("A imagem ultrapassa o limite de 5 MB.");
      event.target.value = "";
      return;
    }

    setImageFile(selected);
  }

  function handleClearSelectedImage() {
    setImageFile(null);
    if (fileInputRef.current) {
      fileInputRef.current.value = "";
    }
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);

    const trimmedTitle = title.trim();
    const trimmedDescription = description.trim();

    if (!trimmedTitle) {
      setError("Informe o nome da conquista.");
      return;
    }
    if (trimmedTitle.length > 120) {
      setError("O nome da conquista deve ter no máximo 120 caracteres.");
      return;
    }
    if (!trimmedDescription) {
      setError("Informe a descrição da conquista.");
      return;
    }
    if (trimmedDescription.length > 500) {
      setError("A descrição da conquista deve ter no máximo 500 caracteres.");
      return;
    }
    if (!isEditing && !imageFile) {
      setError("Escolha uma imagem (WebP, PNG ou JPG) para a figurinha da conquista.");
      return;
    }

    setSubmitting(true);
    try {
      if (isEditing && initialAchievement) {
        const updated = await updateCampaignAchievement(
          token,
          campaignId,
          initialAchievement.id,
          {
            title: trimmedTitle,
            description: trimmedDescription,
            image: imageFile,
          },
        );
        onUpdated?.(updated);
      } else if (imageFile) {
        const created = await createCampaignAchievement(token, campaignId, {
          title: trimmedTitle,
          description: trimmedDescription,
          image: imageFile,
        });
        onCreated?.(created);
      }
    } catch (cause: unknown) {
      if (cause instanceof ApiError) {
        if (cause.status === 401) {
          onUnauthorized();
          return;
        }
        if (cause.status === 400) {
          setError(cause.message || "Verifique os campos e a imagem enviada.");
        } else if (cause.status === 403) {
          setError(
            isEditing
              ? "Você não tem permissão para editar conquistas nesta campanha."
              : "Você não tem permissão para criar conquistas nesta campanha.",
          );
        } else if (cause.status === 404) {
          setError(isEditing ? "Conquista ou campanha não encontrada." : "Campanha não encontrada.");
        } else {
          setError(cause.message);
        }
      } else {
        setError(
          isEditing
            ? "Não foi possível salvar as alterações da conquista. Tente novamente."
            : "Não foi possível criar a conquista. Tente novamente.",
        );
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="achievement-modal-title"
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
              id="achievement-modal-title"
              className="font-display text-[28px] font-semibold leading-[35px] text-ink"
            >
              {isEditing ? "Editar conquista" : "Nova conquista"}
            </h2>
            <p className="text-[14px] font-normal leading-[21px] text-muted">
              {isEditing
                ? `Personalize o nome, a descrição ou a figurinha em ${campaignName}.`
                : `Um feito com a cara da sua história em ${campaignName}.`}
            </p>
          </div>

          {isEditingGlobal && (
            <div className="rounded-[12px] border border-line bg-parchment/80 p-3.5 text-[12px] leading-[18px] text-subtle">
              Esta é uma conquista padrão. Ao salvar, criaremos uma versão personalizada exclusiva
              para <strong className="text-ink">{campaignName}</strong>, mantendo o catálogo padrão
              intacto nas demais campanhas.
            </div>
          )}

          <div className="flex flex-col gap-2">
            <label
              htmlFor="achievement-title"
              className="text-[14px] font-semibold leading-[20px] text-ink"
            >
              Nome
            </label>
            <input
              id="achievement-title"
              type="text"
              required
              maxLength={120}
              autoFocus
              value={title}
              onChange={(event) => setTitle(event.target.value)}
              placeholder="Virada de Chave"
              className="h-[47px] w-full rounded-[12px] border border-line bg-surface px-3 text-[14px] font-normal leading-[21px] text-ink placeholder:text-muted/70 focus:border-accent focus:outline-none"
            />
          </div>

          <div className="flex flex-col gap-2">
            <label
              htmlFor="achievement-description"
              className="text-[14px] font-semibold leading-[20px] text-ink"
            >
              Descrição
            </label>
            <input
              id="achievement-description"
              type="text"
              required
              maxLength={500}
              value={description}
              onChange={(event) => setDescription(event.target.value)}
              placeholder="Era um desastre. Agora é uma história de sucesso."
              className="h-[47px] w-full rounded-[12px] border border-line bg-surface px-3 text-[14px] font-normal leading-[21px] text-ink placeholder:text-muted/70 focus:border-accent focus:outline-none"
            />
          </div>

          <div className="flex items-center gap-4 rounded-[12px] border border-line bg-nav p-4">
            <StickerThumbnail
              src={previewUrl}
              alt={
                imageFile
                  ? `Prévia de ${imageFile.name}`
                  : initialAchievement
                    ? `Arte atual de ${initialAchievement.title}`
                    : "Prévia da figurinha"
              }
              size="lg"
            />
            <div className="flex min-w-0 flex-1 flex-col gap-1.5">
              <p className="truncate text-[14px] font-semibold leading-[20px] text-ink">
                {imageFile
                  ? imageFile.name
                  : isEditing
                    ? "Arte atual mantida"
                    : "Nenhuma imagem selecionada"}
              </p>
              <p className="text-[12px] font-normal leading-[18px] text-subtle">
                {imageFile
                  ? dimensions
                    ? `Prévia 1:1 · ${dimensions.width} × ${dimensions.height} px`
                    : `Prévia 1:1 · ${(imageFile.size / 1024).toFixed(0)} KB`
                  : isEditing
                    ? "Envie uma nova imagem apenas se quiser substituir a figurinha atual."
                    : "Envie uma ilustração quadrada ou transparente para figurinha."}
              </p>
            </div>
          </div>

          <input
            ref={fileInputRef}
            type="file"
            accept="image/png,image/jpeg,image/webp"
            onChange={handleFileChange}
            className="sr-only"
            aria-label="Selecionar imagem da conquista"
          />

          <div className="flex flex-col gap-2 sm:flex-row">
            <button
              type="button"
              onClick={() => fileInputRef.current?.click()}
              disabled={submitting}
              className="inline-flex h-[46px] flex-1 items-center justify-center gap-2 rounded-[8px] border border-line bg-nav px-4 text-[14px] font-semibold leading-[20px] text-accent transition-colors hover:border-accent disabled:opacity-50"
            >
              <UploadIcon className="h-[18px] w-[18px]" />
              <span>
                {imageFile
                  ? "Escolher outra imagem"
                  : isEditing
                    ? "Trocar imagem (opcional)"
                    : "Escolher imagem"}
              </span>
            </button>

            {isEditing && imageFile && (
              <button
                type="button"
                onClick={handleClearSelectedImage}
                disabled={submitting}
                className="inline-flex h-[46px] shrink-0 items-center justify-center rounded-[8px] border border-line bg-surface px-3.5 text-[13px] font-semibold text-subtle transition-colors hover:border-accent hover:text-ink disabled:opacity-50"
              >
                Manter atual
              </button>
            )}
          </div>

          <p className="text-[12px] font-normal leading-[18px] text-muted">
            WebP, PNG ou JPG · até 5 MB
            <br />
            Sticker final: WebP 512 × 512 px
          </p>

          <p className="text-[12px] font-normal leading-[18px] text-muted">
            Só aparece no mural após ser conquistada.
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
            {isEditing ? (
              <CheckIcon className="h-[18px] w-[18px]" />
            ) : (
              <SendIcon className="h-[18px] w-[18px]" />
            )}
            <span>
              {submitting
                ? isEditing
                  ? "Salvando alterações..."
                  : "Criando conquista..."
                : isEditing
                  ? "Salvar alterações"
                  : "Criar conquista"}
            </span>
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
