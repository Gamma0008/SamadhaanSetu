"use client";

import Link from "next/link";
import { useLocale, useTranslations } from "next-intl";
import { useCallback, useEffect, useState } from "react";
import { getChallenges, type ChallengeItem } from "@/lib/api";

const TABS = [
  { key: "all", value: undefined },
  { key: "awaiting", value: "awaiting_verify" },
  { key: "verified", value: "verified" },
  { key: "claimed", value: "claimed" },
  { key: "funded", value: "funded" },
] as const;

type TabValue = (typeof TABS)[number]["value"];

function lon2tile(lon: number, zoom = 13): number {
  return Math.floor(((lon + 180) / 360) * Math.pow(2, zoom));
}

function lat2tile(lat: number, zoom = 13): number {
  return Math.floor(
    ((1 -
      Math.log(
        Math.tan((lat * Math.PI) / 180) + 1 / Math.cos((lat * Math.PI) / 180),
      ) /
        Math.PI) /
      2) *
      Math.pow(2, zoom),
  );
}

function StatusBadge({ status }: { status: string }) {
  const t = useTranslations("common");
  if (status === "verified") {
    return (
      <span className="rounded bg-gray-900 px-2 py-1 text-xs text-white">
        {t("verified")}
      </span>
    );
  }
  return (
    <span className="rounded bg-gray-100 px-2 py-1 text-xs text-gray-700">
      {status}
    </span>
  );
}

export default function ChallengesPage() {
  const t = useTranslations("common");
  const tc = useTranslations("challenges");
  const locale = useLocale();
  const [items, setItems] = useState<ChallengeItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [tab, setTab] = useState<TabValue>(undefined);

  const load = useCallback(
    async (status?: TabValue) => {
      setLoading(true);
      setError(null);
      try {
        const data = await getChallenges({
          status: status ?? undefined,
          limit: 20,
          lang: locale as "en" | "hi" | "bn",
        });
        setItems(data);
      } catch (e) {
        setError(e instanceof Error ? e.message : "Failed to load challenges");
      } finally {
        setLoading(false);
      }
    },
    [locale],
  );

  useEffect(() => {
    load(undefined);
  }, [load]);

  const select = (value: TabValue) => {
    setTab(value);
    load(value);
  };

  return (
    <div>
      <h1 className="text-xl font-semibold text-gray-900">{t("challenges")}</h1>
      <p className="mt-1 text-sm text-gray-500">
        {tc("subtitle")}
      </p>

      <div className="mt-4 flex flex-wrap gap-2" role="tablist" aria-label="Status filter">
        {TABS.map((opt) => (
          <button
            key={opt.key}
            type="button"
            role="tab"
            aria-selected={tab === opt.value}
            onClick={() => select(opt.value)}
            className={
              tab === opt.value
                ? "rounded-md bg-gray-900 px-4 py-2 text-sm text-white"
                : "rounded-md border border-gray-200 bg-white px-4 py-2 text-sm text-gray-700"
            }
          >
            {tc(`tabs.${opt.key}`)}
          </button>
        ))}
      </div>

      {loading && (
        <div className="mt-4 grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {[0, 1, 2].map((i) => (
            <div
              key={i}
              className="h-36 animate-pulse rounded-md bg-gray-100"
            />
          ))}
        </div>
      )}
      {error && <p className="mt-6 text-sm text-gray-500">{error}</p>}
      {!loading && !error && items.length === 0 && (
        <div className="mt-6 rounded-md border border-dashed border-gray-200 p-8 text-center text-sm text-gray-500">
          {tc("empty")}
        </div>
      )}

      <div className="mt-4 grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3 auto-rows-fr">
        {items.map((item) => (
          <div
            key={item.challenge_id}
            data-testid="challenge-card"
            className="overflow-hidden rounded-md border border-gray-200 bg-white shadow-sm flex flex-col h-full"
          >
            <div className="h-[120px] overflow-hidden border-b border-gray-200 bg-gray-100">
              {/* Plain img on purpose: next/image would fetch the tile
                  server-side through its optimizer (spam + 500s when the
                  tile host hiccups). Browser-side load only. */}
              {/* eslint-disable-next-line @next/next/no-img-element */}
              <img
                src={`https://tile.openstreetmap.org/13/${lon2tile(item.lon)}/${lat2tile(item.lat)}.png`}
                alt={`Map ${item.district}`}
                className="h-full w-full object-cover"
                loading="lazy"
              />
            </div>
            <div className="flex flex-1 flex-col p-4">
              <div className="text-xs text-gray-500">
                {item.district} · {item.category} · {item.verifications} verifies
              </div>
              <div className="mt-2 line-clamp-2 min-h-[40px] text-sm font-medium text-gray-900">
                {item.title}
              </div>
              <div className="mt-2 flex items-center justify-between">
                <span className="text-xs text-gray-500">
                  {item.district ?? ""}
                </span>
                <StatusBadge status={item.status} />
              </div>
              <div className="mt-3 border-t border-gray-100 pt-3">
                <Link
                  href={`/${locale}/marketplace/${item.challenge_id}`}
                  className="block rounded-md bg-gray-900 py-2 text-center text-sm text-white hover:bg-black"
                >
                  {t("viewDetails")}
                </Link>
              </div>
            </div>
          </div>
        ))}
      </div>

      {!loading && !error && items.length > 0 && (
        <p className="mt-4 text-sm text-gray-500">
          {t("showing")} {Math.min(items.length, 20)}
        </p>
      )}
    </div>
  );
}
