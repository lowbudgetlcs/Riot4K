// Copies the Kotlin/JS distribution (built by `./gradlew :riot4k-api:jsNodeProductionLibraryDistribution`)
// into kotlin/ so the package is self-contained.
import { cpSync, existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import path from "node:path";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const source = path.resolve(root, "../riot4k-api/build/dist/js/productionLibrary");
const target = path.join(root, "kotlin");

if (!existsSync(source)) {
  throw new Error(`Kotlin/JS distribution not found at ${source}; run ./gradlew :riot4k-api:jsNodeProductionLibraryDistribution first`);
}
rmSync(target, { recursive: true, force: true });
mkdirSync(target);
for (const entry of readdirSync(source)) {
  if (entry === "package.json" || entry.endsWith(".map")) continue;
  if (entry.endsWith(".mjs")) {
    const code = readFileSync(path.join(source, entry), "utf8").replace(/^\/\/# sourceMappingURL=.*$/m, "");
    writeFileSync(path.join(target, entry), code);
  } else {
    cpSync(path.join(source, entry), path.join(target, entry));
  }
}
console.log(`Vendored Kotlin/JS distribution into ${target}`);
