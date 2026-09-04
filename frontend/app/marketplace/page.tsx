"use client";

import Link from "next/link";
import { useEffect, useMemo, useState } from "react";
import { getMarketplace, type MarketplaceItem } from "@/lib/api";

const inputCls =
  "border border-gray-200 rounded-md px-3 py-2 text-sm text-gray-900 bg-white";

export default function MarketplacePage() {
  const [items, setItems] = useState<MarketplaceItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [district, setDistrict] = useState("");
  const [category, setCategory] = useState("");
  const [budget, setBudget] = useState("");

  async function load(filters?: { district?: string; category?: string; budget?: string }) {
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
      });
      setItems(data);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Failed to load marketplace");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    load({ district: "", category: "", budget: "" });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const districts = useMemo(() => {
    const seen = new Set<string>();
    for (const item of items) {
      if (item.district) seen.add(item.district);
    }
    return Array.from(seen).sort();
  }, [items]);

  return (
    <div>
      <h1 className="text-xl font-semibold text-gray-900">Marketplace</h1>
      <p className="mt-1 text-sm text-gray-500">
        Verified problems ready for support
      </p>

      <div className="mt-4 flex flex-wrap gap-2">
        <select
          aria-label="District"
          className={inputCls}
          value={district}
          onChange={(e) => setDistrict(e.target.value)}
        >
          <option value="">All districts</option>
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
          <option value="">All categories</option>
          <option value="governance">governance</option>
          <option value="livelihood">livelihood</option>
        </select>
        <input
          aria-label="Max budget"
          className={inputCls}
          placeholder="Max budget"
          inputMode="numeric"
          value={budget}
          onChange={(e) => setBudget(e.target.value)}
        />
        <button
          type="button"
          onClick={() => load()}
          className="rounded-md bg-gray-900 px-4 py-2 text-sm text-white"
        >
          Apply
        </button>
      </div>

      {loading && <p className="mt-6 text-sm text-gray-500">Loading…</p>}
      {error && <p className="mt-6 text-sm text-gray-500">{error}</p>}
      {!loading && !error && items.length === 0 && (
        <p className="mt-6 text-sm text-gray-500">No verified problems</p>
      )}

      <div className="mt-4 grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {items.map((item) => (
          <div
            key={item.challenge_id}
            data-testid="marketplace-card"
            className="rounded-md border border-gray-200 bg-white p-4 shadow-sm"
          >
            <div className="text-xs text-gray-500">
              {item.district} · {item.category} · {item.verifications} verifies
            </div>
            <div className="mt-2 line-clamp-2 text-sm font-medium text-gray-900">
              {item.title}
            </div>
            <div className="mt-3 flex items-center justify-between">
              <span className="text-xs text-gray-500">
                {item.distance_m != null
                  ? `${(item.distance_m / 1000).toFixed(1)} km away`
                  : ""}
              </span>
              <span className="rounded bg-gray-100 px-2 py-1 text-xs text-gray-700">
                Verified
              </span>
            </div>
            <Link
              href={`/marketplace/${item.challenge_id}`}
              className="mt-3 block rounded-md bg-gray-900 py-2 text-center text-sm text-white"
            >
              View details
            </Link>
          </div>
        ))}
      </div>

      {!loading && !error && items.length > 0 && (
        <p className="mt-4 text-sm text-gray-500">
          Showing {Math.min(items.length, 20)}
        </p>
      )}
    </div>
  );
}
