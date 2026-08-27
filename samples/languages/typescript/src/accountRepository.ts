import type { RegionalRoute, Riot4K } from "@lowbudgetlcs/riot4k";

/** Application-level outcome of an account lookup. */
export type AccountLookup =
  | { kind: "found"; puuid: string; riotId: string }
  | { kind: "missing" }
  | { kind: "error"; message: string };

/**
 * The application's account access layer: maps SDK results onto the app's own
 * states so the rest of the app never handles raw API types.
 */
export class AccountRepository {
  constructor(private readonly riot4k: Riot4K) {}

  async lookup(route: RegionalRoute, gameName: string, tagLine: string): Promise<AccountLookup> {
    const result = await this.riot4k.accountV1().getByRiotId(route, gameName, tagLine);
    switch (result.type) {
      case "success":
        return {
          kind: "found",
          puuid: result.data.puuid,
          riotId: `${result.data.gameName ?? gameName}#${result.data.tagLine ?? tagLine}`,
        };
      case "notFound":
        return { kind: "missing" };
      case "failure":
        return { kind: "error", message: result.message };
    }
  }
}
