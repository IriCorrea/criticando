import type { components, operations, paths } from "./schema";

export type WhatsappGatewayStatus = components["schemas"]["WhatsappGatewayStatus"];
export type WhatsappStatusResponse = components["schemas"]["WhatsappStatusResponse"];
export type WhatsappQrResponse = components["schemas"]["WhatsappQrResponse"];
export type ResolveWhatsappGroupInviteRequest =
  components["schemas"]["ResolveWhatsappGroupInviteRequest"];
export type ResolveWhatsappGroupInviteResponse =
  components["schemas"]["ResolveWhatsappGroupInviteResponse"];
export type WhatsappStatus =
  paths["/api/admin/whatsapp/status"]["get"]["responses"][200]["content"]["application/json"];
export type CampaignResponse = components["schemas"]["CampaignResponse"];
export type CreateCampaignRequest = components["schemas"]["CreateCampaignRequest"];
export type UpdateCampaignRequest = components["schemas"]["UpdateCampaignRequest"];
export type AchievementResponse = components["schemas"]["AchievementResponse"];
export type AwardTrophyRequest = components["schemas"]["AwardTrophyRequest"];
export type TrophyResponse = components["schemas"]["TrophyResponse"];
export type PublicMuralResponse = components["schemas"]["PublicMuralResponse"];
export type ErrorResponse = components["schemas"]["ErrorResponse"];

type CreateCampaignAchievementMultipart =
  operations["createCampaignAchievement"]["requestBody"]["content"]["multipart/form-data"];

type UpdateCampaignAchievementMultipart =
  operations["updateCampaignAchievement"]["requestBody"]["content"]["multipart/form-data"];

export interface CreateCampaignAchievementInput {
  title: CreateCampaignAchievementMultipart["title"];
  description: CreateCampaignAchievementMultipart["description"];
  image: File;
}

export interface UpdateCampaignAchievementInput {
  title: UpdateCampaignAchievementMultipart["title"];
  description: UpdateCampaignAchievementMultipart["description"];
  image?: File | null;
}

type AdminPath = Extract<keyof paths, `/api/admin/${string}`>;
type ApiMethod = "get" | "post" | "put" | "patch" | "delete";

export class ApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
    readonly code?: string,
    readonly details?: ErrorResponse,
  ) {
    super(message);
    this.name = "ApiError";
  }
}

const DEFAULT_PRODUCTION_API_URL =
  "https://ca-criticando-api-prod.wittypebble-34523623.brazilsouth.azurecontainerapps.io";

function normalizeBaseUrl(raw: string): string {
  const trimmed = raw.trim();
  if (!trimmed) return "";

  const withoutDuplicateProtocol = trimmed.replace(/^(https?:\/\/)+/i, (match) =>
    match.toLowerCase().startsWith("http://") ? "http://" : "https://",
  );
  const withProtocol = /^https?:\/\//i.test(withoutDuplicateProtocol)
    ? withoutDuplicateProtocol
    : `https://${withoutDuplicateProtocol}`;

  return withProtocol.replace(/\/+$/, "");
}

function getBaseUrl(): string {
  const raw =
    import.meta.env.VITE_API_BASE_URL ||
    import.meta.env.VITE_API_URL ||
    (import.meta.env.PROD ? DEFAULT_PRODUCTION_API_URL : "");
  return normalizeBaseUrl(raw);
}

function isErrorResponse(value: unknown): value is ErrorResponse {
  if (!value || typeof value !== "object") return false;
  const candidate = value as Record<string, unknown>;
  return typeof candidate.status === "number" && typeof candidate.message === "string";
}

async function parseApiError(response: Response): Promise<ApiError> {
  try {
    const body: unknown = await response.json();
    if (isErrorResponse(body)) {
      return new ApiError(body.message, response.status, body.code, body);
    }
  } catch {
    // Response body is not JSON; fall through to default error message.
  }

  return new ApiError(`A API respondeu com status ${response.status}.`, response.status);
}

async function performRequest(
  urlPath: string,
  method: ApiMethod,
  options: {
    token?: string;
    body?: BodyInit;
  } = {},
): Promise<Response> {
  const headers = new Headers();
  if (options.token) {
    headers.set("Authorization", `Bearer ${options.token}`);
  }
  if (options.body && !(options.body instanceof FormData)) {
    headers.set("Content-Type", "application/json");
  }

  const response = await fetch(`${getBaseUrl()}${urlPath}`, {
    method: method.toUpperCase(),
    headers,
    body: options.body,
  });

  if (!response.ok) {
    throw await parseApiError(response);
  }

  return response;
}

async function requestJson<ResponseBody>(
  urlPath: string,
  method: ApiMethod,
  options: {
    token?: string;
    body?: BodyInit;
  } = {},
): Promise<ResponseBody> {
  const response = await performRequest(urlPath, method, options);
  return (await response.json()) as ResponseBody;
}

async function requestNoContent(
  urlPath: string,
  method: ApiMethod,
  options: {
    token?: string;
    body?: BodyInit;
  } = {},
): Promise<void> {
  await performRequest(urlPath, method, options);
}

export async function adminRequest<
  Path extends AdminPath,
  Method extends Extract<keyof paths[Path], ApiMethod>,
  Response = paths[Path][Method] extends {
    responses: { 200: { content: { "application/json": infer Body } } };
  }
    ? Body
    : paths[Path][Method] extends {
          responses: { 201: { content: { "application/json": infer Body } } };
        }
      ? Body
      : unknown,
>(path: Path, method: Method, token: string, body?: BodyInit): Promise<Response> {
  return requestJson<Response>(path, method, { token, body });
}

export function getWhatsappStatus(token: string): Promise<WhatsappStatus> {
  return adminRequest("/api/admin/whatsapp/status", "get", token);
}

export function wakeWhatsappGateway(
  token: string,
): Promise<operations["wakeWhatsappGateway"]["responses"][200]["content"]["application/json"]> {
  return adminRequest("/api/admin/whatsapp/wake", "post", token);
}

export function getWhatsappPairingQr(
  token: string,
): Promise<operations["getWhatsappPairingQr"]["responses"][200]["content"]["application/json"]> {
  return adminRequest("/api/admin/whatsapp/qr", "get", token);
}

export function resolveWhatsappGroupInvite(
  token: string,
  payload: operations["resolveWhatsappGroupInvite"]["requestBody"]["content"]["application/json"],
): Promise<operations["resolveWhatsappGroupInvite"]["responses"][200]["content"]["application/json"]> {
  return adminRequest(
    "/api/admin/whatsapp/groups/resolve-invite",
    "post",
    token,
    JSON.stringify(payload),
  );
}

export function listCampaigns(
  token: string,
): Promise<operations["listCampaigns"]["responses"][200]["content"]["application/json"]> {
  return adminRequest("/api/admin/campaigns", "get", token);
}

export function createCampaign(
  token: string,
  payload: operations["createCampaign"]["requestBody"]["content"]["application/json"],
): Promise<operations["createCampaign"]["responses"][201]["content"]["application/json"]> {
  return adminRequest("/api/admin/campaigns", "post", token, JSON.stringify(payload));
}

export function updateCampaign(
  token: string,
  campaignId: operations["updateCampaign"]["parameters"]["path"]["campaignId"],
  payload: operations["updateCampaign"]["requestBody"]["content"]["application/json"],
): Promise<operations["updateCampaign"]["responses"][200]["content"]["application/json"]> {
  return requestJson(`/api/admin/campaigns/${encodeURIComponent(campaignId)}`, "put", {
    token,
    body: JSON.stringify(payload),
  });
}

export function deleteCampaign(
  token: string,
  campaignId: operations["deleteCampaign"]["parameters"]["path"]["campaignId"],
): Promise<void> {
  return requestNoContent(`/api/admin/campaigns/${encodeURIComponent(campaignId)}`, "delete", {
    token,
  });
}

export function listCampaignAchievements(
  token: string,
  campaignId: operations["listCampaignAchievements"]["parameters"]["path"]["campaignId"],
): Promise<operations["listCampaignAchievements"]["responses"][200]["content"]["application/json"]> {
  return requestJson(
    `/api/admin/campaigns/${encodeURIComponent(campaignId)}/achievements`,
    "get",
    { token },
  );
}

export function createCampaignAchievement(
  token: string,
  campaignId: operations["createCampaignAchievement"]["parameters"]["path"]["campaignId"],
  payload: CreateCampaignAchievementInput,
): Promise<operations["createCampaignAchievement"]["responses"][201]["content"]["application/json"]> {
  const formData = new FormData();
  formData.append("title", payload.title);
  formData.append("description", payload.description);
  formData.append("image", payload.image);

  return requestJson(
    `/api/admin/campaigns/${encodeURIComponent(campaignId)}/achievements`,
    "post",
    { token, body: formData },
  );
}

export function updateCampaignAchievement(
  token: string,
  campaignId: operations["updateCampaignAchievement"]["parameters"]["path"]["campaignId"],
  achievementId: operations["updateCampaignAchievement"]["parameters"]["path"]["achievementId"],
  payload: UpdateCampaignAchievementInput,
): Promise<operations["updateCampaignAchievement"]["responses"][200]["content"]["application/json"]> {
  const formData = new FormData();
  formData.append("title", payload.title);
  formData.append("description", payload.description);
  if (payload.image) {
    formData.append("image", payload.image);
  }

  return requestJson(
    `/api/admin/campaigns/${encodeURIComponent(campaignId)}/achievements/${encodeURIComponent(achievementId)}`,
    "put",
    { token, body: formData },
  );
}

export function awardTrophy(
  token: string,
  campaignId: operations["awardTrophy"]["parameters"]["path"]["campaignId"],
  payload: operations["awardTrophy"]["requestBody"]["content"]["application/json"],
): Promise<operations["awardTrophy"]["responses"][201]["content"]["application/json"]> {
  return requestJson(
    `/api/admin/campaigns/${encodeURIComponent(campaignId)}/trophies`,
    "post",
    { token, body: JSON.stringify(payload) },
  );
}

export function getPublicMural(
  publicSlug: operations["getPublicMural"]["parameters"]["path"]["publicSlug"],
  player?: NonNullable<operations["getPublicMural"]["parameters"]["query"]>["player"],
): Promise<operations["getPublicMural"]["responses"][200]["content"]["application/json"]> {
  const query = player ? `?player=${encodeURIComponent(player)}` : "";
  return requestJson(`/api/public/mural/${encodeURIComponent(publicSlug)}${query}`, "get");
}
