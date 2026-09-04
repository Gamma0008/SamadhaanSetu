import { getMarketplace } from "@/lib/api";

describe("api client", () => {
  const realFetch = global.fetch;

  afterEach(() => {
    global.fetch = realFetch;
    jest.resetAllMocks();
  });

  it("getMarketplace fetches and returns items", async () => {
    const items = [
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
    ];
    global.fetch = jest.fn().mockResolvedValue({
      ok: true,
      json: () => Promise.resolve(items),
    } as Response);

    const got = await getMarketplace({ status: "verified", district: "Gumla" });

    expect(fetch).toHaveBeenCalledWith(
      expect.stringContaining("/api/v1/marketplace?"),
      expect.objectContaining({}),
    );
    expect(got).toHaveLength(1);
    expect(got[0].district).toBe("Gumla");
  });
});
