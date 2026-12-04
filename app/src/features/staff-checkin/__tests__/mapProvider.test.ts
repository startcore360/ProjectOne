import { afterEach, describe, expect, it, vi } from "vitest";
import { describePoint, searchPlaces } from "../lib/mapProvider";

function answer(body: unknown, ok = true) {
  vi.stubGlobal("fetch", vi.fn().mockResolvedValue({ ok, status: ok ? 200 : 503, json: async () => body }));
}

describe("mapProvider", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("does not call the service for fewer than 3 letters", async () => {
    answer([]);
    expect(await searchPlaces("ab")).toEqual([]);
    expect(fetch).not.toHaveBeenCalled();
  });

  it("turns results into places and skips rows without a usable position", async () => {
    answer([
      { display_name: "Sunrise School, Pune", lat: "18.52", lon: "73.85" },
      { display_name: "Broken row", lat: "x", lon: "73" },
      { lat: "1", lon: "2" },
    ]);
    expect(await searchPlaces("sunrise pune")).toEqual([{ label: "Sunrise School, Pune", latitude: 18.52, longitude: 73.85 }]);
    expect(vi.mocked(fetch).mock.calls[0][0]).toContain("q=sunrise%20pune");
  });

  it("describes a point, or returns null when the service has no address", async () => {
    answer({ display_name: "MG Road, Bengaluru" });
    expect(await describePoint(12.97, 77.59)).toBe("MG Road, Bengaluru");
    answer({});
    expect(await describePoint(0, 0)).toBeNull();
  });

  it("fails loudly when the service is down so the page can say so", async () => {
    answer({}, false);
    await expect(searchPlaces("anything here")).rejects.toThrow(/Map service answered 503/);
  });
});
