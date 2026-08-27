import type { RiotFailure, RiotResult } from "./core.js";

/** Shape of a `RiotResultJs` instance coming out of the Kotlin/JS bundle. */
interface RawResult {
  readonly type: string;
  readonly data: unknown;
  readonly statusCode: number | null | undefined;
  readonly retries: number;
  readonly rateLimitType: string | null | undefined;
  readonly message: string | null | undefined;
}

/** An endpoint facade object from the Kotlin/JS bundle; methods resolve to `RawResult`. */
export type RawEndpoint = Record<string, (...args: unknown[]) => Promise<RawResult>>;

export async function invoke<T>(raw: RawEndpoint, method: string, ...args: unknown[]): Promise<RiotResult<T>> {
  const call = raw[method];
  if (call === undefined) throw new TypeError(`Kotlin bundle has no method ${method}`);
  const result = await call.apply(raw, args);
  return convert(result);
}

function convert<T>(raw: RawResult): RiotResult<T> {
  switch (raw.type) {
    case "success":
      return { type: "success", data: raw.data as T };
    case "notFound":
      return { type: "notFound" };
    default: {
      const failure: RiotFailure = { type: "failure", retries: raw.retries, message: raw.message ?? "Riot API request failed" };
      if (raw.statusCode != null) failure.statusCode = raw.statusCode;
      if (raw.rateLimitType != null) failure.rateLimitType = raw.rateLimitType;
      return failure;
    }
  }
}
