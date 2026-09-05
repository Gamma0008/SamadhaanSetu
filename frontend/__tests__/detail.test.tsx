import "@testing-library/jest-dom";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import DetailPage from "@/app/[locale]/marketplace/[id]/page";
import * as api from "@/lib/api";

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

jest.mock("@/lib/api", () => ({
  getChallengeById: jest.fn(),
  getEscrow: jest.fn(),
  getAudit: jest.fn(),
  getThumbUrl: jest.fn(),
  getBoard: jest.fn(),
  claimChallenge: jest.fn(),
  presignProof: jest.fn(),
  submitProof: jest.fn(),
  confirmMilestone: jest.fn(),
}));

jest.mock("@/components/ChallengeMap", () => ({
  __esModule: true,
  default: () => <div data-testid="map-stub">map</div>,
}));

// next/dynamic is async; resolve the stub synchronously.
jest.mock("next/dynamic", () => ({
  __esModule: true,
  default: (loader: () => Promise<{ default: React.ComponentType }>) => {
    const React = jest.requireActual("react");
    const Stub = () => <div data-testid="map-stub">map</div>;
    void loader;
    return function DynamicStub(props: Record<string, unknown>) {
      return <Stub {...props} />;
    };
  },
}));

const ITEM = {
  challenge_id: "11111111-1111-1111-1111-111111111111",
  title: "Mahua cold storage",
  category: "livelihood",
  district: "Gumla",
  status: "funded",
  verifications: 2,
  upvotes: 0,
  distance_m: 99884.7,
  escrow_total: 300000,
  lat: 23.04,
  lon: 84.54,
};

const ESCROW = {
  escrow_id: "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
  challenge_id: ITEM.challenge_id,
  funder_id: "ngo-tata-trust-01",
  amount: 300000,
  milestones: [
    { n: 1, pct: 30, title: "Start", verified: true },
    { n: 2, pct: 40, title: "Proof", verified: false },
    { n: 3, pct: 30, title: "Confirm", verified: false },
  ],
  released: false,
  locked_at: "2026-09-04T00:00:00+00:00",
};

describe("detail page", () => {
  beforeEach(() => {
    (api.getChallengeById as jest.Mock).mockResolvedValue(ITEM);
    (api.getEscrow as jest.Mock).mockResolvedValue(ESCROW);
    (api.getAudit as jest.Mock).mockResolvedValue([
      {
        action: "created",
        actor_id: "citizen-anon",
        actor_type: "citizen",
        payload: null,
        created_at: "2026-09-04T00:00:00+00:00",
      },
    ]);
    (api.claimChallenge as jest.Mock).mockResolvedValue({
      expires_at: "2026-09-07T00:00:00+00:00",
    });
    (api.getThumbUrl as jest.Mock).mockResolvedValue({
      thumb_url: "https://test.r2.dev/challenges/111/thumb_300.jpg",
    });
  });

  afterEach(() => {
    jest.clearAllMocks();
  });

  it("renders map, milestones and audit", async () => {
    render(<DetailPage params={{ id: ITEM.challenge_id }} />);
    expect(await screen.findByTestId("map-stub")).toBeInTheDocument();
    expect(await screen.findAllByTestId("milestone-row")).toHaveLength(3);
    expect(await screen.findByText("created")).toBeInTheDocument();
    expect(screen.getByText("Mahua cold storage")).toBeInTheDocument();
  });

  it("claim button calls POST when verified", async () => {    (api.getChallengeById as jest.Mock).mockResolvedValue({
      ...ITEM,
      status: "verified",
    });
    render(<DetailPage params={{ id: ITEM.challenge_id }} />);
    fireEvent.change(await screen.findByLabelText("Claimer ID"), {
      target: { value: "ngo-1" },
    });
    fireEvent.click(screen.getByText("Claim - 72h hold"));
    await waitFor(() => {
      expect(api.claimChallenge).toHaveBeenCalledWith(ITEM.challenge_id, "ngo-1");
    });
  });

  it("shows the thumb photo when media_key is set", async () => {
    (api.getChallengeById as jest.Mock).mockResolvedValue({
      ...ITEM,
      media_key: "challenges/11111111-1111-1111-1111-111111111111.jpg",
    });
    render(<DetailPage params={{ id: ITEM.challenge_id }} />);
    const img = await screen.findByAltText("Uploaded challenge photo");
    expect(img.getAttribute("src")).toContain("thumb_300.jpg");
    expect(api.getThumbUrl).toHaveBeenCalledWith(ITEM.challenge_id);
  });
});
