import { afterEach, beforeEach, expect, inject, test } from "vitest";
import { Riot4K, unwrap, unwrapOrNull, RiotApiError, type RiotResult } from "../src/index.js";
import type { AccountDto } from "../src/generated/models/account-v1.js";

/**
 * Contract tests: the TypeScript facade over the real Kotlin/JS bundle and
 * Node HTTP engine, against the shared mock Riot server.
 */
let riot4k: Riot4K;

beforeEach(() => {
  riot4k = new Riot4K("test-key", { baseUrlTemplate: `http://127.0.0.1:${inject("mockPort")}`, maxRetries: 0 });
});

afterEach(() => {
  riot4k.close();
});

test("success narrows to typed data", async () => {
  const result: RiotResult<AccountDto> = await riot4k.accountV1().getByRiotId("AMERICAS", "Hide on bush", "KR1");
  expect(result.type).toBe("success");
  if (result.type === "success") {
    const puuid: string = result.data.puuid;
    expect(puuid).toMatch(/^mock-puuid-/);
    expect(result.data.gameName).toBe("Hide on bush");
    expect(result.data.tagLine).toBe("KR1");
  }
});

test("data is a plain object, not a Kotlin wrapper", async () => {
  const account = unwrap(await riot4k.accountV1().getByRiotId("americas", "Hide on bush", "KR1"));
  expect(Object.getPrototypeOf(account)).toBe(Object.prototype);
  expect(Object.keys(account).sort()).toEqual(["gameName", "puuid", "tagLine"]);
});

test("unknown resource is notFound, not a failure", async () => {
  const result = await riot4k.accountV1().getByRiotId("AMERICAS", "NotFound", "x");
  expect(result).toEqual({ type: "notFound" });
  expect(unwrapOrNull(result)).toBeNull();
  expect(() => unwrap(result)).toThrow(RiotApiError);
});

test("server errors are typed failures carrying the status", async () => {
  const result = await riot4k.accountV1().getByRiotId("AMERICAS", "ServerError", "x");
  expect(result.type).toBe("failure");
  if (result.type === "failure") {
    expect(result.statusCode).toBe(500);
    expect(result.retries).toBe(0);
    expect(result.message).toContain("500");
  }
});

test("429 is retried after Retry-After when retries are allowed", async () => {
  const retrying = new Riot4K("test-key", { baseUrlTemplate: `http://127.0.0.1:${inject("mockPort")}`, maxRetries: 1 });
  try {
    const result = await retrying.accountV1().getByRiotId("AMERICAS", "RateLimited", `ts-${Date.now()}`);
    expect(result.type).toBe("success");
  } finally {
    retrying.close();
  }
});

test("invalid routes reject the promise", async () => {
  await expect(riot4k.accountV1().getByRiotId("MARS" as never, "x", "y")).rejects.toThrow();
});

test("query parameters reach the server and arrays decode as arrays", async () => {
  const ids = unwrap(await riot4k.matchV5().getMatchIdsByPUUID("ASIA", "p-1", undefined, undefined, undefined, undefined, undefined, 2));
  expect(Array.isArray(ids)).toBe(true);
  expect(ids).toEqual(["KR_7000000001", "KR_7000000002"]);
});

test("platform-routed calls decode 64-bit fields as numbers", async () => {
  const summoner = unwrap(await riot4k.summonerV4().getByPUUID("KR", "p-1"));
  expect(summoner.puuid).toBe("p-1");
  expect(summoner.summonerLevel).toBe(512);
  expect(summoner.revisionDate).toBe(1750000000000);
  expect(await riot4k.summonerV4().getByPUUID("kr", "unknown")).toEqual({ type: "notFound" });
});
