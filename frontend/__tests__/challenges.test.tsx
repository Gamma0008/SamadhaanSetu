import "@testing-library/jest-dom";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import ChallengesPage from "@/app/[locale]/challenges/page";
import * as api from "@/lib/api";

jest.mock("@/lib/api", () => ({
  getChallenges: jest.fn(),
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

const mockedGetChallenges = api.getChallenges as jest.Mock;

const CARDS = [
  {
    challenge_id: "11111111-1111-1111-1111-111111111111",
    title: "Mahua cold storage",
    category: "livelihood",
    district: "Gumla",
    status: "awaiting_verify",
    verifications: 0,
    upvotes: 0,
    lat: 23.04,
    lon: 84.54,
    created_at: "2026-09-04T10:00:00+00:00",
  },
  {
    challenge_id: "22222222-2222-2222-2222-222222222222",
    title: "Broken handpump repair",
    category: "governance",
    district: "Ranchi",
    status: "verified",
    verifications: 2,
    upvotes: 1,
    lat: 23.41,
    lon: 85.43,
    created_at: "2026-09-04T09:00:00+00:00",
  },
];

describe("challenges page", () => {
  beforeEach(() => {
    mockedGetChallenges.mockResolvedValue(CARDS);
  });

  afterEach(() => {
    jest.clearAllMocks();
  });

  it("loads all statuses with no filter on mount", async () => {
    render(<ChallengesPage />);
    const cards = await screen.findAllByTestId("challenge-card");
    expect(cards).toHaveLength(2);
    expect(mockedGetChallenges).toHaveBeenCalledWith({
      status: undefined,
      limit: 20,
      lang: "en",
    });
  });

  it("badges verified dark and other statuses gray", async () => {
    render(<ChallengesPage />);
    await screen.findAllByTestId("challenge-card");
    const verified = screen.getByText("Verified", { selector: "span" });
    expect(verified).toHaveClass("bg-gray-900", "text-white");
    const awaiting = screen.getByText("awaiting_verify", { selector: "span" });
    expect(awaiting).toHaveClass("bg-gray-100", "text-gray-700");
  });

  it("tab click refetches with that status", async () => {
    render(<ChallengesPage />);
    await screen.findAllByTestId("challenge-card");
    fireEvent.click(screen.getByRole("tab", { name: "Awaiting" }));
    await waitFor(() =>
      expect(mockedGetChallenges).toHaveBeenCalledWith({
        status: "awaiting_verify",
        limit: 20,
        lang: "en",
      }),
    );
    fireEvent.click(screen.getByRole("tab", { name: "Funded" }));
    await waitFor(() =>
      expect(mockedGetChallenges).toHaveBeenCalledWith({
        status: "funded",
        limit: 20,
        lang: "en",
      }),
    );
  });
});
