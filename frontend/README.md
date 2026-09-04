# SamadhaanSetu Frontend (NGO/CSR marketplace UI)

ERP-minimal web UI for the SamadhaanSetu backend (`http://localhost:8000`).
Zoho / Amazon-Seller style: white + gray + one black button. No gradients.

## Setup

```bash
cd frontend
cp .env.local.example .env.local   # NEXT_PUBLIC_API_URL=http://localhost:8000
npm install
npm run dev                        # http://localhost:3000
```

Backend must be running first (see repo `report.md` Steps 1-11).

## Scripts

- `npm run dev` - local dev server
- `npm run build` - production build (0 type errors required)
- `npm run lint` - eslint, 0 warnings/errors required
- `npm test` - jest unit tests (`__tests__/`)
- `./scripts/seed.sh` - 10 Jharkhand challenges + 2 verifies each (needs backend :8000 + psql sicp)

## Pages

- `/` -> `/marketplace`: filters (district/category/budget), debounced
  title search, card grid, WS Live badge (auto-refetch on
  quorum/claim/escrow/proof/release events, no reload)
- `/marketplace/[id]`: OSM map, audit timeline, claim / escrow / proof /
  confirm actions

## Design tokens (ONLY these)

- White `#fff`, Gray `#f5f5f5`, Border `#e5e7eb`, Text `#111827`, Muted `#6b7280`
- Primary = black button `#111827`; secondary = white button + gray border
- Font Inter 14px, radius 6px, shadow `0 1px 2px rgba(0,0,0,0.05)` only
- FORBIDDEN: gradients, neon borders, colorful text, glassmorphism, AI purple

## API client

`lib/api.ts` covers all backend endpoints with zod-validated responses:
challenges, uploaded, marketplace, claim, verifications, escrow,
proof, presign, confirm, health. Base URL comes from
`NEXT_PUBLIC_API_URL` only - no secrets in code.

## Stack (pinned, no ^ on majors)

Next.js 14.1.0, React 18.2, Tailwind 3.4.1, Leaflet 1.9.4 (OSM maps),
TypeScript 5.3, zod 3.22.
