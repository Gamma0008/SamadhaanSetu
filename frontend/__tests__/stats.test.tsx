import "@testing-library/jest-dom";
import { render, screen, waitFor } from "@testing-library/react";
import StatsPage from "@/app/[locale]/stats/page";
import * as api from "@/lib/api";

jest.mock("@/lib/api", () => ({
  getStats: jest.fn(),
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

const mockedGetStats = api.getStats as jest.Mock;

const STATS = {
  total: 3,
  by_status: { verified: 2, claimed: 1 },
  by_district: [
    { district: "Ranchi", count: 2 },
    { district: "Gumla", count: 1 },
  ],
  ws_clients: 0,
};

describe("stats page", () => {
  let wsInstances: {
    onmessage: ((ev: { data: string }) => void) | null;
    close: jest.Mock;
  }[];

  beforeEach(() => {
    mockedGetStats.mockResolvedValue(STATS);
    wsInstances = [];
    global.WebSocket = jest.fn().mockImplementation(() => {
      const inst = { onmessage: null, close: jest.fn() };
      wsInstances.push(inst);
      return inst;
    }) as unknown as typeof WebSocket;
  });

  afterEach(() => {
    jest.clearAllMocks();
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    delete (global as any).WebSocket;
  });

  it("renders totals, status bars and district rows", async () => {
    render(<StatsPage />);
    expect(await screen.findByTestId("stats-total")).toHaveTextContent("3");
    expect(await screen.findAllByTestId("stats-status-row")).toHaveLength(2);
    expect(await screen.findAllByTestId("stats-district-row")).toHaveLength(2);
    expect(screen.getByText("Ranchi")).toBeInTheDocument();
  });

  it("refetches on audit:global frames without reload", async () => {
    render(<StatsPage />);
    await screen.findByTestId("stats-total");
    expect(mockedGetStats).toHaveBeenCalledTimes(1);
    wsInstances[0].onmessage?.({
      data: JSON.stringify({
        channel: "audit:global",
        event: { type: "task_moved" },
      }),
    });
    await waitFor(() => {
      expect(mockedGetStats).toHaveBeenCalledTimes(2);
    });
  });
});
