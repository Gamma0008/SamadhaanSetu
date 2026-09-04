import "@testing-library/jest-dom";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import MarketplacePage from "@/app/[locale]/marketplace/page";
import * as api from "@/lib/api";

jest.mock("@/lib/api", () => ({
  getMarketplace: jest.fn(),
}));

jest.mock("next-intl", () => {
  const en = require("../messages/en.json");
  const get = (obj: Record<string, unknown>, path: string): string => {
    let cur: unknown = obj;
    for (const p of path.split(".")) {
      if (typeof cur !== "object" || cur === null) return path;
      cur = (cur as Record<string, unknown>)[p];
    }
    return typeof cur === "string" ? cur : path;
  };
  return {
    useTranslations:
      (ns: string) =>
      (key: string): string =>
        get(en[ns] as Record<string, unknown>, key),
    useLocale: () => "en",
  };
});

const mockedGetMarketplace = api.getMarketplace as jest.Mock;

const CARDS = [
  {
    challenge_id: "11111111-1111-1111-1111-111111111111",
    title: "Mahua cold storage",
    category: "livelihood",
    district: "Gumla",
    status: "verified",
    verifications: 2,
    upvotes: 0,
    distance_m: 99884.7,
    escrow_total: 0,
    lat: 23.04,
    lon: 84.54,
  },
  {
    challenge_id: "22222222-2222-2222-2222-222222222222",
    title: "Broken handpump repair",
    category: "governance",
    district: "Ranchi",
    status: "verified",
    verifications: 5,
    upvotes: 1,
    distance_m: null,
    escrow_total: 5000,
    lat: 23.41,
    lon: 85.43,
  },
];

describe("marketplace page", () => {
  let wsInstances: {
    onopen: (() => void) | null;
    onmessage: ((ev: { data: string }) => void) | null;
    close: jest.Mock;
  }[];

  beforeEach(() => {
    mockedGetMarketplace.mockResolvedValue(CARDS);
    wsInstances = [];
    global.WebSocket = jest.fn().mockImplementation(() => {
      const inst = { onopen: null, onmessage: null, close: jest.fn() };
      wsInstances.push(inst);
      return inst;
    }) as unknown as typeof WebSocket;
  });

  afterEach(() => {
    jest.clearAllMocks();
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    delete (global as any).WebSocket;
  });

  it("renders 2 cards with border class", async () => {
    render(<MarketplacePage />);
    const cards = await screen.findAllByTestId("marketplace-card");
    expect(cards).toHaveLength(2);
    for (const card of cards) {
      expect(card.className).toMatch("border-gray-200");
      expect(card.className).toMatch("bg-white");
      expect(card.className).toMatch("flex-col");
      expect(card.className).toMatch("h-full");
    }
    expect(screen.getByText("Mahua cold storage")).toBeInTheDocument();
  });

  it("renders a map thumbnail per card", async () => {
    render(<MarketplacePage />);
    const cards = await screen.findAllByTestId("marketplace-card");
    expect(cards).toHaveLength(2);
    // Direct tile URL (no optimizer): Gumla lon 84.54 -> x 6020 at z13.
    const gumla = screen.getByAltText("Map Gumla");
    expect(gumla.getAttribute("src")).toContain("tile.openstreetmap.org/13/");
    expect(screen.getByAltText("Map Ranchi")).toBeInTheDocument();
  });

  it("district filter changes fetch params", async () => {
    render(<MarketplacePage />);
    await screen.findAllByTestId("marketplace-card");

    fireEvent.change(screen.getByLabelText("District"), {
      target: { value: "Gumla" },
    });
    fireEvent.click(screen.getByText("Apply"));

    await waitFor(() => {
      expect(mockedGetMarketplace).toHaveBeenLastCalledWith(
        expect.objectContaining({ district: "Gumla", status: "verified" }),
      );
    });
  });

  it("live feed refetches on quorum message", async () => {
    render(<MarketplacePage />);
    await screen.findAllByTestId("marketplace-card");
    expect(mockedGetMarketplace).toHaveBeenCalledTimes(1);

    const inst = wsInstances[0];
    inst.onopen?.();
    expect(await screen.findByText("Live")).toBeInTheDocument();

    inst.onmessage?.({
      data: JSON.stringify({ channel: "x", event: { type: "quorum_reached" } }),
    });
    await waitFor(() => {
      expect(mockedGetMarketplace).toHaveBeenCalledTimes(2);
    });

    inst.onmessage?.({
      data: JSON.stringify({ channel: "x", event: { type: "unrelated" } }),
    });
    await new Promise((r) => setTimeout(r, 50));
    expect(mockedGetMarketplace).toHaveBeenCalledTimes(2);
  });
});
