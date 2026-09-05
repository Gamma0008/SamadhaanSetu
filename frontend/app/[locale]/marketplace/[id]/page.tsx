"use client";

import dynamic from "next/dynamic";
import { useLocale, useTranslations } from "next-intl";
import { useCallback, useEffect, useRef, useState } from "react";
import { loadSession } from "@/components/LoginSwitcher";
import {
  API,
  claimChallenge,
  confirmMilestone,
  getAudit,
  getBoard,
  getChallengeById,
  getEscrow,
  getThumbUrl,
  presignProof,
  submitProof,
  type AuditEntry,
  type EscrowRes,
  type MarketplaceItem,
} from "@/lib/api";

const ChallengeMap = dynamic(() => import("@/components/ChallengeMap"), {
  ssr: false,
  loading: () => <div className="h-64 bg-gray-50 text-sm text-gray-500">Loading map…</div>,
});

const inputCls =
  "w-full border border-gray-200 rounded-md px-3 py-2 text-sm text-gray-900 bg-white";
const btnPrimary =
  "w-full rounded-md bg-gray-900 px-4 py-2 text-sm text-white disabled:bg-gray-100 disabled:text-gray-400";
const btnSecondary =
  "w-full rounded-md border border-gray-200 bg-white px-4 py-2 text-sm text-gray-900 disabled:bg-gray-100 disabled:text-gray-400";
const cardCls = "border border-gray-200 rounded-md p-4 bg-white";

function inr(n: number): string {
  return `Rs.${n.toLocaleString("en-IN")}`;
}

export default function DetailPage({ params }: { params: { id: string } }) {
  const id = params.id;
  const td = useTranslations("detail");
  const tcb = useTranslations("collab");
  const locale = useLocale();
  const [item, setItem] = useState<MarketplaceItem | null>(null);
  const [escrow, setEscrow] = useState<EscrowRes | null>(null);
  const [audit, setAudit] = useState<AuditEntry[]>([]);
  const [thumbUrl, setThumbUrl] = useState<string | null>(null);
  const [boardDone, setBoardDone] = useState<number | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const [claimerId, setClaimerId] = useState("");
  const [proofN, setProofN] = useState("1");
  const [proofLat, setProofLat] = useState("");
  const [proofLon, setProofLon] = useState("");
  const [mediaKey, setMediaKey] = useState("");
  const [confirmN, setConfirmN] = useState("2");
  const [confirmerId, setConfirmerId] = useState("");
  const [confirmLat, setConfirmLat] = useState("");
  const [confirmLon, setConfirmLon] = useState("");

  const refresh = useCallback(async () => {
    try {
      const found = await getChallengeById(
        id,
        locale as "en" | "hi" | "bn",
      );
      setItem(found);
      setThumbUrl(null);
      if (found.media_key) {
        getThumbUrl(id)
          .then((t) => setThumbUrl(t.thumb_url))
          .catch(() => setThumbUrl(null));
      }
      const [e, a] = await Promise.all([
        getEscrow(id).catch(() => null),
        getAudit(id).catch(() => [] as AuditEntry[]),
      ]);
      setEscrow(e);
      setAudit(a);
      const sess = loadSession();
      if (sess) {
        getBoard(id, sess.token)
          .then((b) =>
            setBoardDone(b.tasks.filter((t) => t.status === "done").length),
          )
          .catch(() => setBoardDone(null));
      } else {
        setBoardDone(null);
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "Failed to load challenge");
    } finally {
      setLoading(false);
    }
  }, [id, locale]);

  useEffect(() => {
    refresh();
  }, [refresh]);

  const refreshRef = useRef(refresh);
  refreshRef.current = refresh;

  useEffect(() => {
    let ws: WebSocket | null = null;
    try {
      const base = API ?? "http://localhost:8000";
      ws = new WebSocket(
        `${base.replace(/^http/, "ws")}/ws?channel=challenge:${id}&channel=collab:${id}`,
      );
    } catch {
      return;
    }
    ws.onmessage = () => {
      refreshRef.current();
    };
    return () => {
      try {
        ws?.close();
      } catch {
        // Already closed: ignore.
      }
    };
  }, [id]);

  async function run(fn: () => Promise<string>) {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      setNotice(await fn());
      await refresh();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Action failed");
    } finally {
      setBusy(false);
    }
  }

  if (loading) return <p className="text-sm text-gray-500">{td("loading")}</p>;
  if (!item) return <p className="text-sm text-gray-500">{error ?? td("notFound")}</p>;

  return (
    <div>
      <h1 className="text-xl font-semibold text-gray-900">{item.title}</h1>
      <div className="mt-1">
        <span className="text-xs text-gray-500">
          {item.district} · {item.category} · {item.verifications} verifies
        </span>
        <span className="ml-2 rounded bg-gray-100 px-2 py-1 text-xs text-gray-700">
          {item.status}
        </span>
        <a
          className="ml-2 text-xs text-gray-500 underline"
          href={`/${locale}/collab/${item.challenge_id}`}
        >
          Board
        </a>
      </div>

      {(error || notice) && (
        <div className="mt-4 border border-gray-200 bg-white p-3 text-sm text-gray-900">
          {error ?? notice}
        </div>
      )}

      <div className="mt-4 grid grid-cols-1 gap-4 lg:grid-cols-3">
        <div className="space-y-4 lg:col-span-2">
          {boardDone !== null && (
            <div className={cardCls}>
              <div className="mb-2 text-sm font-medium text-gray-900">
                {tcb("board")}
              </div>
              <div className="w-full bg-gray-100 rounded-full h-2">
                <div
                  className="bg-[#111827] h-2 rounded-full"
                  style={{
                    width: `${Math.min(100, (boardDone / 3) * 100)}%`,
                  }}
                />
              </div>
              <div className="mt-1 text-xs text-gray-500">
                {boardDone}/3 {tcb("done")}
              </div>
            </div>
          )}
          <div className={cardCls}>
            {thumbUrl && (
              <div className="mb-2 overflow-hidden rounded-md border border-gray-200">
                {/* eslint-disable-next-line @next/next/no-img-element */}
                <img
                  src={thumbUrl}
                  alt="Uploaded challenge photo"
                  className="h-48 w-full object-cover"
                  loading="lazy"
                />
              </div>
            )}
            <div className="overflow-hidden rounded-md border border-gray-200">
              <ChallengeMap
                lat={item.lat}
                lon={item.lon}
                district={item.district}
                onPick={(la, lo) => {
                  setConfirmLat(la.toFixed(5));
                  setConfirmLon(lo.toFixed(5));
                }}
              />
            </div>
            <div className="mt-2 text-xs text-gray-500">
              {td("location")}: {item.lat},{item.lon} · {item.district} (OSM)
            </div>
          </div>

          <div className={cardCls}>
            <div className="text-sm font-medium text-gray-900">{td("details")}</div>
            <div className="mt-2 space-y-1 text-sm text-gray-500">
              <div>{td("escrowLocked")}: {inr(item.escrow_total)}</div>
              <div>
                {td("distance")}:{" "}
                {item.distance_m != null
                  ? `${(item.distance_m / 1000).toFixed(1)} km`
                  : "—"}
              </div>
            </div>
          </div>

          <div className={cardCls}>
            <div className="mb-3 text-sm font-medium text-gray-900">{td("auditTimeline")}</div>
            <div className="space-y-3 border-l border-gray-200 pl-4">
              {audit.map((a, i) => (
                <div key={i} className="relative">
                  <div className="absolute -ml-[21px] h-2 w-2 rounded-full bg-gray-900" />
                  <div className="text-sm text-gray-900">{a.action}</div>
                  <div className="text-xs text-gray-500">
                    {a.actor_id} · {new Date(a.created_at).toLocaleString()}
                  </div>
                </div>
              ))}
              {audit.length === 0 && (
                <div className="text-sm text-gray-500">{td("noEntries")}</div>
              )}
            </div>
          </div>
        </div>

        <div className="space-y-4 lg:sticky lg:top-4 lg:self-start">
          <div className={cardCls}>
            <div className="mb-2 text-sm font-medium text-gray-900">{td("claim")}</div>
            {item.status === "verified" ? (
              <div className="space-y-2">
                <input
                  aria-label="Claimer ID"
                  className={inputCls}
                  placeholder="ngo-trust-01"
                  value={claimerId}
                  onChange={(e) => setClaimerId(e.target.value)}
                />
                <button
                  type="button"
                  disabled={busy || !claimerId}
                  onClick={() =>
                    run(async () => {
                      const c = await claimChallenge(id, claimerId);
                      return `Claimed until ${c.expires_at}`;
                    })
                  }
                  className={btnPrimary}
                >
                  {td("claimHold")}
                </button>
              </div>
            ) : (
              <div className="text-xs text-gray-500">
                Status {item.status} - {td("claimingClosed")}
              </div>
            )}
          </div>

          <div className={cardCls}>
            <div className="mb-2 text-sm font-medium text-gray-900">{td("escrow")}</div>
            {!escrow && <div className="text-xs text-gray-500">{td("noFunds")}</div>}
            {escrow && (
              <div>
                <div className="text-sm text-gray-900">{inr(escrow.amount)}</div>
                <div className="mt-2">
                  {escrow.milestones.map((m) => (
                    <div
                      key={m.n}
                      data-testid="milestone-row"
                      className="flex items-center justify-between border-b border-gray-100 py-2"
                    >
                      <span className="text-sm text-gray-900">
                        {m.n}. {m.title} {m.pct}%
                      </span>
                      {m.verified ? (
                        <span className="rounded bg-gray-900 px-2 py-1 text-xs text-white">
                          ✓
                        </span>
                      ) : (
                        <span className="rounded border border-gray-200 px-2 py-1 text-xs text-gray-500">
                          {td("pending")}                        </span>
                      )}
                    </div>
                  ))}
                </div>
                <div className="mt-3 space-y-2">
                  <div className="text-xs text-gray-500">{td("uploadProof")}</div>
                  <input
                    aria-label="Proof milestone"
                    className={inputCls}
                    placeholder="n"
                    inputMode="numeric"
                    value={proofN}
                    onChange={(e) => setProofN(e.target.value)}
                  />
                  <div className="flex gap-2">
                    <input
                      aria-label="Proof lat"
                      className={inputCls}
                      placeholder="lat"
                      value={proofLat}
                      onChange={(e) => setProofLat(e.target.value)}
                    />
                    <input
                      aria-label="Proof lon"
                      className={inputCls}
                      placeholder="lon"
                      value={proofLon}
                      onChange={(e) => setProofLon(e.target.value)}
                    />
                  </div>
                  <input
                    aria-label="Media key"
                    className={inputCls}
                    placeholder="challenges/…/milestones/1.jpg"
                    value={mediaKey}
                    onChange={(e) => setMediaKey(e.target.value)}
                  />
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() =>
                      run(async () => {
                        const p = await presignProof(escrow.escrow_id, Number(proofN));
                        setMediaKey(p.media_key);
                        return `Upload key ready: ${p.media_key}`;
                      })
                    }
                    className={btnSecondary}
                  >
                    {td("getKey")}
                  </button>
                  <button
                    type="button"
                    disabled={busy || !mediaKey}
                    onClick={() =>
                      run(async () => {
                        const p = await submitProof(escrow.escrow_id, {
                          n: Number(proofN),
                          lat: Number(proofLat),
                          lon: Number(proofLon),
                          mediaKey,
                        });
                        return `Proof stored, ${p.distance_m.toFixed(0)}m away`;
                      })
                    }
                    className={btnPrimary}
                  >
                    {td("submitProof")}
                  </button>
                </div>
              </div>
            )}
          </div>

          <div className={cardCls}>
            <div className="mb-2 text-sm font-medium text-gray-900">{td("confirm")}</div>
            <div className="space-y-2">
              <input
                aria-label="Confirm milestone"
                className={inputCls}
                placeholder="milestone n"
                inputMode="numeric"
                value={confirmN}
                onChange={(e) => setConfirmN(e.target.value)}
              />
              <input
                aria-label="Confirmer ID"
                className={inputCls}
                placeholder="citizen-gumla-01"
                value={confirmerId}
                onChange={(e) => setConfirmerId(e.target.value)}
              />
              <div className="flex gap-2">
                <input
                  aria-label="Confirm lat"
                  className={inputCls}
                  placeholder="lat (map click)"
                  value={confirmLat}
                  onChange={(e) => setConfirmLat(e.target.value)}
                />
                <input
                  aria-label="Confirm lon"
                  className={inputCls}
                  placeholder="lon (map click)"
                  value={confirmLon}
                  onChange={(e) => setConfirmLon(e.target.value)}
                />
              </div>
              <button
                type="button"
                disabled={busy || !confirmerId}
                onClick={() =>
                  run(async () => {
                    if (!escrow) throw new Error("No escrow to confirm against");
                    const c = await confirmMilestone(escrow.escrow_id, {
                      milestoneN: Number(confirmN),
                      confirmerId,
                      lat: Number(confirmLat),
                      lon: Number(confirmLon),
                    });
                    return c.released ? "Milestone released" : "Confirm recorded";
                  })
                }
                className={btnSecondary}
              >
                {td("confirm")}              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
