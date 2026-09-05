import { z } from "zod";

export const API = process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8000";

async function req<T>(path: string, schema: z.ZodType<T>, init?: RequestInit): Promise<T> {
  const res = await fetch(`${API}${path}`, {
    ...init,
    headers: { "Content-Type": "application/json", ...(init?.headers ?? {}) },
  });
  if (!res.ok) {
    const detail = await res.text().catch(() => "");
    throw new Error(`${init?.method ?? "GET"} ${path} -> ${res.status} ${detail}`);
  }
  return schema.parse(await res.json());
}

function query<T extends object>(params: T): string {
  const q = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) {
    if (v !== undefined && v !== null) q.set(k, String(v));
  }
  const s = q.toString();
  return s ? `?${s}` : "";
}

// --- Challenges ---------------------------------------------------------

export const CreateChallengeBody = z.object({
  client_request_id: z.string().min(1).max(128),
  title: z.string().min(10).max(200),
  description: z.string().max(2000).optional(),
  category: z.enum(["governance", "livelihood"]).optional(),
  lat: z.number().min(-90).max(90),
  lon: z.number().min(-180).max(180),
});
export type CreateChallengeBody = z.infer<typeof CreateChallengeBody>;

const CreateChallengeRes = z.object({
  challenge_id: z.string().uuid(),
  status: z.string(),
  district: z.string().nullable(),
  upload_url: z.string(),
});
export type CreateChallengeRes = z.infer<typeof CreateChallengeRes>;

export function createChallenge(data: CreateChallengeBody): Promise<CreateChallengeRes> {
  return req("/api/v1/challenges", CreateChallengeRes, {
    method: "POST",
    body: JSON.stringify(CreateChallengeBody.parse(data)),
  });
}

const UploadedRes = z.object({
  challenge_id: z.string(),
  media_key: z.string(),
  status: z.string(),
});
export type UploadedRes = z.infer<typeof UploadedRes>;

export function markUploaded(challengeId: string, mediaKey: string): Promise<UploadedRes> {
  return req(`/api/v1/challenges/${challengeId}/uploaded`, UploadedRes, {
    method: "POST",
    body: JSON.stringify({ media_key: mediaKey }),
  });
}

// --- Challenges explorer ----------------------------------------------------

const ChallengeItem = z.object({
  challenge_id: z.string(),
  title: z.string(),
  category: z.string().nullable(),
  district: z.string().nullable(),
  status: z.string(),
  verifications: z.number(),
  upvotes: z.number(),
  lat: z.number(),
  lon: z.number(),
  created_at: z.string(),
});
export type ChallengeItem = z.infer<typeof ChallengeItem>;

export interface ChallengesParams {
  status?: "processing" | "awaiting_verify" | "verified" | "claimed" | "funded" | "completed";
  district?: string;
  limit?: number;
  lang?: "en" | "hi" | "bn";
}

export function getChallenges(params: ChallengesParams = {}): Promise<ChallengeItem[]> {
  return req(`/api/v1/challenges${query(params)}`, z.array(ChallengeItem));
}

// --- Marketplace ----------------------------------------------------------

const MarketplaceItem = z.object({
  challenge_id: z.string(),
  title: z.string(),
  category: z.string().nullable(),
  district: z.string().nullable(),
  status: z.string(),
  verifications: z.number(),
  upvotes: z.number(),
  distance_m: z.number().nullable(),
  escrow_total: z.number(),
  media_key: z.string().nullable().optional(),
  lat: z.number(),
  lon: z.number(),
});
export type MarketplaceItem = z.infer<typeof MarketplaceItem>;

export interface MarketplaceParams {
  district?: string;
  category?: "governance" | "livelihood";
  budget_max?: number;
  status?: "verified" | "claimed" | "funded";
  ref_lat?: number;
  ref_lon?: number;
  limit?: number;
  lang?: "en" | "hi" | "bn";
}

export function getMarketplace(params: MarketplaceParams = {}): Promise<MarketplaceItem[]> {
  return req(`/api/v1/marketplace${query(params)}`, z.array(MarketplaceItem));
}

export async function getChallengeById(
  challengeId: string,
  lang: "en" | "hi" | "bn" = "en",
): Promise<MarketplaceItem> {
  for (const status of ["verified", "claimed", "funded"] as const) {
    const items = await getMarketplace({ status, limit: 20, lang });
    const found = items.find((i) => i.challenge_id === challengeId);
    if (found) return found;
  }
  throw new Error(`GET /api/v1/marketplace -> 404 challenge ${challengeId} not listed`);
}

const ClaimRes = z.object({
  challenge_id: z.string(),
  claimer_id: z.string(),
  status: z.string(),
  claimed_at: z.string(),
  expires_at: z.string(),
});
export type ClaimRes = z.infer<typeof ClaimRes>;

export function claimChallenge(challengeId: string, claimerId: string): Promise<ClaimRes> {
  return req(`/api/v1/marketplace/${challengeId}/claim`, ClaimRes, {
    method: "POST",
    body: JSON.stringify({ claimer_id: claimerId }),
  });
}

// --- Verifications --------------------------------------------------------

const VerifyRes = z.object({
  challenge_id: z.string(),
  verifiers: z.number(),
  status: z.string(),
});
export type VerifyRes = z.infer<typeof VerifyRes>;

export function addVerification(
  challengeId: string,
  verifierId: string,
  verifierType: "prof" | "student" | "ngo" | "citizen",
): Promise<VerifyRes> {
  return req("/api/v1/verifications", VerifyRes, {
    method: "POST",
    body: JSON.stringify({
      challenge_id: challengeId,
      verifier_id: verifierId,
      verifier_type: verifierType,
    }),
  });
}

const Verifier = z.object({
  verifier_id: z.string(),
  verifier_type: z.string(),
  created_at: z.string(),
});
export type Verifier = z.infer<typeof Verifier>;

export function getVerifiers(challengeId: string): Promise<Verifier[]> {
  return req(`/api/v1/verifications/${challengeId}`, z.array(Verifier));
}

// --- Escrow -----------------------------------------------------------------

const Milestone = z.object({
  n: z.number(),
  pct: z.number(),
  title: z.string(),
  proof_key: z.string().nullable().optional(),
  verified: z.boolean().optional(),
});
export type Milestone = z.infer<typeof Milestone>;

const EscrowRes = z.object({
  escrow_id: z.string(),
  challenge_id: z.string(),
  funder_id: z.string(),
  amount: z.number(),
  milestones: z.array(Milestone),
  released: z.boolean(),
  locked_at: z.string(),
});
export type EscrowRes = z.infer<typeof EscrowRes>;

export interface EscrowInput {
  challengeId: string;
  funderId: string;
  amount: number;
  milestones: { n: number; pct: number; title: string }[];
}

export function createEscrow(input: EscrowInput): Promise<EscrowRes> {
  return req("/api/v1/escrow", EscrowRes, {
    method: "POST",
    body: JSON.stringify({
      challenge_id: input.challengeId,
      funder_id: input.funderId,
      amount: input.amount,
      milestones: input.milestones,
    }),
  });
}

export function getEscrow(challengeId: string): Promise<EscrowRes> {
  return req(`/api/v1/escrow/${challengeId}`, EscrowRes);
}

// --- Proofs -------------------------------------------------------------------

const ProofRes = z.object({
  escrow_id: z.string(),
  challenge_id: z.string(),
  n: z.number(),
  distance_m: z.number(),
  proof_district: z.string().nullable(),
  verified: z.boolean(),
  media_key: z.string(),
});
export type ProofRes = z.infer<typeof ProofRes>;

export function submitProof(
  escrowId: string,
  proof: { n: number; lat: number; lon: number; mediaKey: string },
): Promise<ProofRes> {
  return req(`/api/v1/escrow/${escrowId}/proof`, ProofRes, {
    method: "POST",
    body: JSON.stringify({
      n: proof.n,
      lat: proof.lat,
      lon: proof.lon,
      media_key: proof.mediaKey,
    }),
  });
}

const PresignRes = z.object({
  escrow_id: z.string(),
  challenge_id: z.string(),
  n: z.number(),
  media_key: z.string(),
  upload_url: z.string(),
});
export type PresignRes = z.infer<typeof PresignRes>;

export function presignProof(escrowId: string, n: number): Promise<PresignRes> {
  return req(`/api/v1/milestones/${escrowId}/presign`, PresignRes, {
    method: "POST",
    body: JSON.stringify({ n }),
  });
}

// --- Confirms -------------------------------------------------------------------

const ConfirmRes = z.object({
  escrow_id: z.string(),
  challenge_id: z.string(),
  milestone_n: z.number(),
  confirms: z.number(),
  verified: z.boolean(),
  released: z.boolean(),
  status: z.string(),
});
export type ConfirmRes = z.infer<typeof ConfirmRes>;

export function confirmMilestone(
  escrowId: string,
  confirm: { milestoneN: number; confirmerId: string; lat: number; lon: number },
): Promise<ConfirmRes> {
  return req(`/api/v1/escrow/${escrowId}/confirm`, ConfirmRes, {
    method: "POST",
    body: JSON.stringify({
      milestone_n: confirm.milestoneN,
      confirmer_id: confirm.confirmerId,
      lat: confirm.lat,
      lon: confirm.lon,
    }),
  });
}

// --- Health ---------------------------------------------------------------------

const HealthRes = z.object({
  status: z.string(),
  version: z.string(),
  postgres: z.string(),
  redis: z.string(),
});
export type HealthRes = z.infer<typeof HealthRes>;

export function getHealth(): Promise<HealthRes> {
  return req("/healthz", HealthRes);
}

// --- Audit ----------------------------------------------------------------------

const AuditEntry = z.object({
  action: z.string(),
  actor_id: z.string(),
  actor_type: z.string(),
  payload: z.record(z.unknown()).nullable(),
  created_at: z.string(),
});
export type AuditEntry = z.infer<typeof AuditEntry>;

export function getAudit(challengeId: string): Promise<AuditEntry[]> {
  return req(`/api/v1/challenges/${challengeId}/audit`, z.array(AuditEntry));
}

const ThumbRes = z.object({
  challenge_id: z.string(),
  size: z.number(),
  media_key: z.string(),
  thumb_key: z.string(),
  thumb_url: z.string(),
});
export type ThumbRes = z.infer<typeof ThumbRes>;

export function getThumbUrl(
  challengeId: string,
  size = 300,
): Promise<ThumbRes> {
  return req(`/api/v1/challenges/${challengeId}/thumb${query({ size })}`, ThumbRes);
}

const LedgerEntry = AuditEntry.extend({
  challenge_id: z.string(),
});
export type LedgerEntry = z.infer<typeof LedgerEntry>;

export function getAuditTrail(limit = 50, challengeId?: string): Promise<LedgerEntry[]> {
  return req(
    `/api/v1/audit${query({ limit, challenge_id: challengeId })}`,
    z.array(LedgerEntry),
  );
}

// --- Stats (public dashboard, live via audit:global WS) -----------------------

const StatsRes = z.object({
  total: z.number(),
  by_status: z.record(z.number()),
  by_district: z.array(
    z.object({ district: z.string().nullable(), count: z.number() }),
  ),
  ws_clients: z.number(),
});
export type StatsRes = z.infer<typeof StatsRes>;

export function getStats(): Promise<StatsRes> {
  return req("/api/v1/stats", StatsRes);
}

// --- Collab (RBAC board) --------------------------------------------------------

const MockLoginRes = z.object({
  token: z.string(),
  user_id: z.string(),
  role: z.string(),
});
export type MockLoginRes = z.infer<typeof MockLoginRes>;

export function mockLogin(userId: string, role: string): Promise<MockLoginRes> {
  return req("/api/v1/auth/mock-login", MockLoginRes, {
    method: "POST",
    body: JSON.stringify({ user_id: userId, role }),
  });
}

const BoardTask = z.object({
  task_id: z.string(),
  challenge_id: z.string(),
  title: z.string(),
  status: z.string(),
  assignee: z.string().nullable(),
  created_by: z.string().nullable(),
  position: z.number().optional(),
  checklist: z.array(z.string()).optional(),
  milestone_n: z.number().nullable().optional(),
  created_at: z.string(),
});
export type BoardTask = z.infer<typeof BoardTask>;

const BoardRes = z.object({
  challenge_id: z.string(),
  role: z.string(),
  tasks: z.array(BoardTask),
});
export type BoardRes = z.infer<typeof BoardRes>;

function bearer(token: string) {
  return { Authorization: `Bearer ${token}` };
}

const CollabUser = z.object({
  id: z.string(),
  role: z.string(),
  district: z.string().nullable(),
});
export type CollabUser = z.infer<typeof CollabUser>;

export function getUsers(token: string): Promise<CollabUser[]> {
  return req("/api/v1/users", z.array(CollabUser), {
    headers: bearer(token),
  });
}

export function getBoard(challengeId: string, token: string): Promise<BoardRes> {
  return req(`/api/v1/collab/${challengeId}/board`, BoardRes, {
    headers: bearer(token),
  });
}

export function createBoardTask(
  challengeId: string,
  token: string,
  task: { title: string; assignee?: string; milestone_n?: number },
): Promise<{ task_id: string }> {
  return req(
    `/api/v1/collab/${challengeId}/tasks`,
    z.object({ task_id: z.string() }),
    {
      method: "POST",
      headers: bearer(token),
      body: JSON.stringify({
        title: task.title,
        assignee: task.assignee ?? null,
        milestone_n: task.milestone_n ?? null,
      }),
    },
  );
}

export function moveBoardTask(
  taskId: string,
  token: string,
  status: string,
  position?: number,
): Promise<{ ok: boolean; task_id: string; status: string }> {
  return req(
    `/api/v1/collab/tasks/${taskId}/move`,
    z.object({ ok: z.boolean(), task_id: z.string(), status: z.string() }),
    {
      method: "PATCH",
      headers: bearer(token),
      body: JSON.stringify({ status, position: position ?? null }),
    },
  );
}
