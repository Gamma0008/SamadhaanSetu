"use client";

import Link from "next/link";
import { useLocale, useTranslations } from "next-intl";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { API, getMarketplace, type MarketplaceItem } from "@/lib/api";
import Search from "@/components/Search";

const inputCls =
  "border border-gray-200 rounded-md px-3 py-2 text-sm text-gray-900 bg-white";

const FEED_EVENTS = new Set([
  "quorum_reached",
  "claimed",
  "escrow_locked",
  "milestone_proof",
  "milestone_released",
  "test",
]);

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

function wsUrl(): string {
  const base = API ?? "http://localhost:8000";
  return `${base.replace(/^http/, "ws")}/ws`;
}

export default function MarketplacePage() {
  const t = useTranslations("common");
  const tm = useTranslations("marketplace");
  const locale = useLocale();
  const [items, setItems] = useState<MarketplaceItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [district, setDistrict] = useState("");
  const [category, setCategory] = useState("");
  const [budget, setBudget] = useState("");
  const [titleQuery, setTitleQuery] = useState("");
  const [live, setLive] = useState(false);

  const load = useCallback(
    async (filters?: { district?: string; category?: string; budget?: string }) => {
      const f = filters ?? { district, category, budget };
      setLoading(true);
      setError(null);
      try {
        const data = await getMarketplace({
          status: "verified",
          district: f.district || undefined,
          category: (f.category as "governance" | "livelihood") || undefined,
          budget_max: f.budget ? Number(f.budget) : undefined,
          limit: 20,
          lang: locale as "en" | "hi" | "bn",
        });
        setItems(data);
      } catch (e) {
        setError(e instanceof Error ? e.message : "Failed to load marketplace");
      } finally {
        setLoading(false);
      }
    },
    [district, category, budget, locale],
  );

  const loadRef = useRef(load);
  loadRef.current = load;

  useEffect(() => {
    loadRef.current({ district: "", category: "", budget: "" });
  }, []);

  useEffect(() => {
    let ws: WebSocket | null = null;
    try {
      ws = new WebSocket(wsUrl());
    } catch {
      return;
    }
    ws.onopen = () => setLive(true);
    ws.onclose = () => setLive(false);
    ws.onerror = () => setLive(false);
    ws.onmessage = (ev) => {
      try {
        const msg = JSON.parse(String(ev.data));
        if (msg && FEED_EVENTS.has(msg.event?.type)) {
          loadRef.current();
        }
      } catch {
        // Non-JSON frame: ignore.
      }
    };
    return () => {
      try {
        ws?.close();
      } catch {
        // Already closed: ignore.
      }
    };
  }, []);

  const districts = useMemo(() => {
    const seen = new Set<string>();
    for (const item of items) {
      if (item.district) seen.add(item.district);
    }
    return Array.from(seen).sort();
  }, [items]);

  const visible = useMemo(() => {
    if (!titleQuery) return items;
    return items.filter(
      (i) =>
        i.title.toLowerCase().includes(titleQuery) ||
        (i.district ?? "").toLowerCase().includes(titleQuery),
    );
  }, [items, titleQuery]);

  return (
    <div>
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold text-gray-900">{t("marketplace")}</h1>
        <span className="flex items-center gap-1 text-xs text-gray-500">
          <span className="h-2 w-2 rounded-full bg-green-500" />
          {live ? t("live") : t("connecting")}
        </span>
      </div>
      <p className="mt-1 text-sm text-gray-500">
        {tm("subtitle")}
      </p>

      <div className="mt-4 space-y-2">
        <Search onQuery={setTitleQuery} placeholder={t("searchPlaceholder")} />
        <div className="flex flex-wrap gap-2">
          <select
            aria-label="District"
            className={inputCls}
            value={district}
            onChange={(e) => setDistrict(e.target.value)}
          >
            <option value="">{t("allDistricts")}</option>
            {districts.map((d) => (
              <option key={d} value={d}>
                {d}
              </option>
            ))}
          </select>
          <select
            aria-label="Category"
            className={inputCls}
            value={category}
            onChange={(e) => setCategory(e.target.value)}
          >
            <option value="">{t("allCategories")}</option>
            <option value="governance">governance</option>
            <option value="livelihood">livelihood</option>
          </select>
          <input
            aria-label="Max budget"
            className={inputCls}
            placeholder={t("maxBudget")}
            inputMode="numeric"
            value={budget}
            onChange={(e) => setBudget(e.target.value)}
          />
          <button
            type="button"
            onClick={() => load()}
            className="rounded-md bg-gray-900 px-4 py-2 text-sm text-white"
          >
            {t("apply")}
          </button>
        </div>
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
      {!loading && !error && visible.length === 0 && (
        <div className="mt-6 rounded-md border border-dashed border-gray-200 p-8 text-center text-sm text-gray-500">
          {tm("empty")}        </div>
      )}

      <div className="mt-4 grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3 auto-rows-fr">
        {visible.map((item) => (
          <div
            key={item.challenge_id}
            data-testid="marketplace-card"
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
                {item.district} · {item.category} · {item.verifications} {tm("verifies")}
              </div>
              <div className="mt-2 line-clamp-2 min-h-[40px] text-sm font-medium text-gray-900">
                {item.title}
              </div>
              <div className="mt-2 flex items-center justify-between">
                <span className="text-xs text-gray-500">
                  {item.distance_m != null
                    ? `${(item.distance_m / 1000).toFixed(1)} ${tm("kmAway")}`
                    : (item.district ?? "")}
                </span>
                <span className="rounded bg-gray-100 px-2 py-1 text-xs text-gray-700">
                  {t("verified")}
                </span>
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

      {!loading && !error && visible.length > 0 && (
        <p className="mt-4 text-sm text-gray-500">
          {t("showing")} {Math.min(visible.length, 20)}
        </p>
      )}
    </div>
  );
}
