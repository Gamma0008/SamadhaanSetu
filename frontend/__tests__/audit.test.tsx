import "@testing-library/jest-dom";
import { render, screen, waitFor } from "@testing-library/react";
import AuditPage from "@/app/[locale]/audit/page";
import * as api from "@/lib/api";

jest.mock("@/lib/api", () => ({
  getAuditTrail: jest.fn(),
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

const mockedGetAuditTrail = api.getAuditTrail as jest.Mock;

const ENTRIES = [
  {
    challenge_id: "11111111-1111-1111-1111-111111111111",
    action: "quorum_reached",
    actor_id: "quorum",
    actor_type: "system",
    payload: { verifiers: 2 },
    created_at: "2026-09-04T10:00:00+00:00",
  },
  {
    challenge_id: "11111111-1111-1111-1111-111111111111",
    action: "created",
    actor_id: "citizen-anon",
    actor_type: "citizen",
    payload: { district: "Gumla" },
    created_at: "2026-09-04T09:00:00+00:00",
  },
];

describe("audit page", () => {
  let wsInstances: {
    onmessage: ((ev: { data: string }) => void) | null;
    close: jest.Mock;
  }[];

  beforeEach(() => {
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

  it("fetches the trail and renders rows newest first", async () => {
    mockedGetAuditTrail.mockResolvedValue(ENTRIES);
    render(<AuditPage />);
    const rows = await screen.findAllByTestId("audit-row");
    expect(rows).toHaveLength(2);
    expect(mockedGetAuditTrail).toHaveBeenCalledWith(50);
    expect(rows[0]).toHaveTextContent("quorum_reached");
    expect(rows[0]).toHaveTextContent("quorum · 11111111");
  });

  it("rows link to the challenge detail page", async () => {
    mockedGetAuditTrail.mockResolvedValue(ENTRIES);
    render(<AuditPage />);
    const rows = await screen.findAllByTestId("audit-row");
    expect(rows[0].getAttribute("href")).toBe(
      "/en/marketplace/11111111-1111-1111-1111-111111111111",
    );
  });

  it("shows the append-only note", async () => {
    mockedGetAuditTrail.mockResolvedValue([]);
    render(<AuditPage />);
    expect(
      await screen.findByText("Append-only ledger - No edits, no deletes"),
    ).toBeInTheDocument();
    expect(screen.getByText("No audit entries yet")).toBeInTheDocument();
  });

  it("refetches the trail on audit:global frames without reload", async () => {
    mockedGetAuditTrail.mockResolvedValue(ENTRIES);
    render(<AuditPage />);
    await screen.findAllByTestId("audit-row");
    expect(mockedGetAuditTrail).toHaveBeenCalledTimes(1);
    wsInstances[0].onmessage?.({
      data: JSON.stringify({
        channel: "audit:global",
        event: { type: "task_moved" },
      }),
    });
    await waitFor(() => {
      expect(mockedGetAuditTrail).toHaveBeenCalledTimes(2);
    });
  });
});
