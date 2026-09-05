"use client";

import { useTranslations } from "next-intl";
import { useEffect, useRef, useState } from "react";
import { API, getStats, type StatsRes } from "@/lib/api";

export default function StatsPage() {
  const t = useTranslations("stats");
  const [stats, setStats] = useState<StatsRes | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    getStats()
      .then(setStats)
      .catch((e) =>
        setError(e instanceof Error ? e.message : "Failed to load stats"),
      )
      .finally(() => setLoading(false));
  }, []);

  const refetchRef = useRef<() => void>(() => {});
  refetchRef.current = () => {
    getStats()
      .then(setStats)
      .catch(() => {});
  };

  // Live: every committed write publishes audit:global -> refetch, no polling.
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
      <p className="mt-1 text-xs text-gray-500">{t("note")}</p>

      {loading && (
        <div className="mt-4 space-y-2">
          {[0, 1].map((i) => (
            <div
              key={i}
              className="h-16 animate-pulse rounded-md bg-gray-100"
            />
          ))}
        </div>
      )}
      {error && <p className="mt-6 text-sm text-gray-500">{error}</p>}

      {!loading && !error && stats && (
        <div className="mt-4 space-y-4">
          <div className="grid grid-cols-2 gap-4">
            <div
              data-testid="stats-total"
              className="rounded-md border border-gray-200 bg-white p-4"
            >
              <div className="text-2xl font-semibold text-gray-900">
                {stats.total}
              </div>
              <div className="mt-1 text-xs text-gray-500">{t("total")}</div>
            </div>
            <div className="rounded-md border border-gray-200 bg-white p-4">
              <div className="text-2xl font-semibold text-gray-900">
                {stats.ws_clients}
              </div>
              <div className="mt-1 text-xs text-gray-500">{t("liveClients")}</div>
            </div>
          </div>

          <div className="rounded-md border border-gray-200 bg-white p-4">
            <div className="text-sm font-medium text-gray-900">
              {t("byStatus")}
            </div>
            <div className="mt-2 space-y-2">
              {Object.entries(stats.by_status).map(([status, count]) => (
                <div
                  key={status}
                  data-testid="stats-status-row"
                  className="flex items-center justify-between"
                >
                  <span className="text-sm text-gray-500">{status}</span>
                  <span className="flex items-center gap-2">
                    <span className="h-2 w-24 overflow-hidden rounded-full bg-gray-100">
                      <span
                        className="block h-2 rounded-full bg-gray-900"
                        style={{
                          width: `${stats.total ? Math.min(100, (count / stats.total) * 100) : 0}%`,
                        }}
                      />
                    </span>
                    <span className="w-8 text-right text-sm text-gray-900">
                      {count}
                    </span>
                  </span>
                </div>
              ))}
              {Object.keys(stats.by_status).length === 0 && (
                <div className="text-sm text-gray-500">{t("empty")}</div>
              )}
            </div>
          </div>

          <div className="rounded-md border border-gray-200 bg-white p-4">
            <div className="text-sm font-medium text-gray-900">
              {t("byDistrict")}
            </div>
            <div className="mt-2 space-y-1">
              {stats.by_district.map((d) => (
                <div
                  key={d.district ?? "unknown"}
                  data-testid="stats-district-row"
                  className="flex items-center justify-between border-b border-gray-100 py-2 text-sm"
                >
                  <span className="text-gray-900">
                    {d.district ?? t("unknown")}
                  </span>
                  <span className="text-gray-500">{d.count}</span>
                </div>
              ))}
              {stats.by_district.length === 0 && (
                <div className="text-sm text-gray-500">{t("empty")}</div>
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
