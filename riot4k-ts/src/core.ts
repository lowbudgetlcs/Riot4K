export type { PlatformRoute, RegionalRoute, ValPlatformRoute } from "./generated/routes.js";

/** The request succeeded and returned a body. */
export interface RiotSuccess<T> {
  type: "success";
  data: T;
}

/** The request succeeded but the resource does not exist (HTTP 404/204). */
export interface RiotNotFound {
  type: "notFound";
}

/** The request failed after `retries` retries. */
export interface RiotFailure {
  type: "failure";
  /** HTTP status of the final attempt, absent when no response was received. */
  statusCode?: number;
  retries: number;
  /** `X-Rate-Limit-Type` of the final 429 response, if any. */
  rateLimitType?: string;
  message: string;
}

/**
 * Canonical outcome of every Riot API call. Errors travel as values, never as
 * rejections; narrow on `type`.
 */
export type RiotResult<T> = RiotSuccess<T> | RiotNotFound | RiotFailure;

/** Thrown by `unwrap` for non-success results. */
export class RiotApiError extends Error {
  constructor(
    readonly result: RiotNotFound | RiotFailure,
  ) {
    super(result.type === "notFound" ? "Resource not found" : result.message);
    this.name = "RiotApiError";
  }
}

/** `data` on success, `null` on `notFound`; throws `RiotApiError` on failure. */
export function unwrapOrNull<T>(result: RiotResult<T>): T | null {
  if (result.type === "success") return result.data;
  if (result.type === "notFound") return null;
  throw new RiotApiError(result);
}

/** `data` on success; throws `RiotApiError` on `notFound` and failure. */
export function unwrap<T>(result: RiotResult<T>): T {
  if (result.type === "success") return result.data;
  throw new RiotApiError(result);
}
