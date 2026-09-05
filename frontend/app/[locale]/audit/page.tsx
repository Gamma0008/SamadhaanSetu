"use client";

import Link from "next/link";
import { useLocale, useTranslations } from "next-intl";
import { useEffect, useRef, useState } from "react";
import { API, getAuditTrail, type LedgerEntry } from "@/lib/api";

function formatDate(iso: string): string {
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleString("en-IN");
}

export default function AuditPage() {
  const t = useTranslations("audit");
  const locale = useLocale();
  const [entries, setEntries] = useState<LedgerEntry[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    getAuditTrail(50)
      .then(setEntries)
      .catch((e) =>
        setError(e instanceof Error ? e.message : "Failed to load audit log"),
      )
      .finally(() => setLoading(false));
  }, []);

  const refetchRef = useRef<() => void>(() => {});
  refetchRef.current = () => {
    getAuditTrail(50)
      .then(setEntries)
      .catch(() => {});
  };

  // Live: every committed write publishes audit:global -> refetch, no reload.
  useEffect(() => {
    let ws: WebSocket | null = null;
    try {
      const base = API ?? "http://localhost:8000";
      ws = new WebSocket(
        `${base.replace(/^http/, "ws")}/ws?channel=audit:global`,
      );
    } catch {
      return;
    }
    ws.onmessage = () => {
      refetchRef.current();
    };
    return () => {
      try {
        ws?.close();
      } catch {
        // Already closed: ignore.
      }
    };
  }, []);

  return (
    <div>
      <h1 className="text-xl font-semibold text-gray-900">{t("title")}</h1>
      <p className="mt-1 text-xs text-gray-500">
        {t("note")}
      </p>

      {loading && (
        <div className="mt-4 space-y-2">
          {[0, 1, 2].map((i) => (
            <div
              key={i}
              className="h-16 animate-pulse rounded-md bg-gray-100"
            />
          ))}
        </div>
      )}
      {error && <p className="mt-6 text-sm text-gray-500">{error}</p>}
      {!loading && !error && entries.length === 0 && (
        <div className="mt-6 rounded-md border border-dashed border-gray-200 p-8 text-center text-sm text-gray-500">
          {t("empty")}
        </div>
      )}

      <div className="mt-4 border-l border-gray-200 pl-4 space-y-2">
        {entries.map((e, i) => (
          <Link
            key={`${e.challenge_id}-${e.action}-${e.created_at}-${i}`}
            href={`/${locale}/marketplace/${e.challenge_id}`}
            data-testid="audit-row"
            className="flex justify-between rounded-md border border-gray-200 bg-white p-3 hover:border-gray-400"
          >
            <div>
              <div className="text-sm text-gray-900">{e.action}</div>
              <div className="mt-1 text-xs text-gray-500">
                {e.actor_id} · {e.challenge_id.slice(0, 8)}
              </div>
            </div>
            <div className="shrink-0 pl-3 text-xs text-gray-500">
              {formatDate(e.created_at)}
            </div>
          </Link>
        ))}
      </div>

      {!loading && !error && entries.length > 0 && (
        <p className="mt-4 text-sm text-gray-500">
          {t("showing")} {entries.length} {t("footer")}
        </p>
      )}
    </div>
  );
}
