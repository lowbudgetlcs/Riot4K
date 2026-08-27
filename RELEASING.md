# Releasing Riot4K

Snapshots publish automatically on every merge to `main`; real releases are
cut by pushing a `v*` tag. Both require the one-time setup below.

## One-time setup

### 1. Maven Central namespace (requires DNS access)

1. Sign in at [central.sonatype.com](https://central.sonatype.com) (GitHub
   sign-in is supported) and register the namespace `com.lowbudgetlcs` under
   **View Namespaces**. The portal displays a **verification key**: a short
   lowercase alphanumeric string with no prefix.
2. Add a `TXT` record on the **apex** domain `lowbudgetlcs.com` whose value is
   that key (the portal checks the apex only — not a subdomain). Create the
   record *before* clicking verify; a failed early attempt caches NXDOMAIN and
   delays retries.
3. Click **Verify** in the portal. The record may remain in DNS afterward.

If the domain is unavailable, the fallback is the `io.github.lowbudgetlcs`
namespace (verified with a temporary public repo, no DNS), which requires
changing the Gradle `group`.

### 2. Signing key

```sh
gpg --full-generate-key                  # RSA 4096; remember the passphrase
gpg --list-keys --keyid-format short    # note the 8-character key ID
gpg --keyserver keyserver.ubuntu.com --send-keys <KEY_ID>
gpg --export-secret-keys --armor <KEY_ID> > riot4k-signing.asc   # do NOT commit
```

### 3. Repository secrets

From the portal: **Account → Generate User Token** (this yields a token
username/password pair — not your login credentials). Then:

```sh
gh secret set MAVEN_CENTRAL_USERNAME   # token username
gh secret set MAVEN_CENTRAL_PASSWORD   # token password
gh secret set SIGNING_KEY_ID           # 8-character GPG key ID
gh secret set SIGNING_PASSWORD         # GPG key passphrase
gh secret set GPG_KEY_CONTENTS < riot4k-signing.asc
```

`RIOT_API_KEY` (for the weekly live-API canary) should already be set.
`SCHEMA_SYNC_TOKEN` (a fine-grained PAT with contents + pull-requests write)
lets the daily schema-sync PR trigger the Build workflow; without it the PR
opens but CI must be run manually.

### 4. npm and Swift Package Manager

- **npm**: create the `lowbudgetlcs` npm organization (or make sure you are a
  member), generate a granular access token with publish rights for
  `@lowbudgetlcs/riot4k`, and `gh secret set NPM_TOKEN`. The publish workflow
  runs `npm publish --provenance`, so the token must allow provenance (the
  default for automation tokens).
- **SPM**: nothing to register. The publish workflow attaches
  `Riot4KSDK.xcframework.zip` to the GitHub Release and commits the release's
  URL and checksum into the root `Package.swift` on `main`; consumers add the
  repository URL in Xcode or as a `package(url:)` dependency.

### 5. Docs custom domain (requires repo admin + DNS access)

The docs deploy to GitHub Pages on every merge. To serve them at
`riot4k.lowbudgetlcs.com`:

1. DNS: `CNAME` record `riot4k.lowbudgetlcs.com` → `lowbudgetlcs.github.io`
   (the docs workflow writes a matching `CNAME` file into the Pages artifact).
2. Repo **Settings → Pages → Custom domain**: `riot4k.lowbudgetlcs.com`, then
   enable **Enforce HTTPS** once the certificate provisions (minutes to an
   hour).
3. Recommended: verify the domain for the org (**Org settings → Pages →
   Verified domains**), which adds a
   `_github-pages-challenge-lowbudgetlcs.lowbudgetlcs.com` TXT record with a
   code from that screen.

The generated site uses relative links, so it works unchanged at the domain
root.

## Cutting a release

1. Make sure `main` is green.
2. Tag it (the tag defines the version; `gradle.properties` stays `-SNAPSHOT`):

   ```sh
   git tag v0.1.0
   git push origin v0.1.0
   ```

   The publish workflow builds every target on macOS, signs the artifacts, and
   uploads the deployment to the Central Portal as version `0.1.0`; in
   parallel it publishes `@lowbudgetlcs/riot4k@0.1.0` to npm and attaches the
   XCFramework to the GitHub Release, then updates `Package.swift` on `main`.
3. In [central.sonatype.com](https://central.sonatype.com) → **Deployments**,
   review the validated deployment and click **Publish**. (This manual gate can
   be removed later by switching the build to automatic release.)
4. Artifacts appear on Maven Central within minutes; the public search index
   at search.maven.org follows within a couple of hours.
5. Optionally create a GitHub Release from the tag with release notes.
6. After the release, bump `version` in `gradle.properties` to the next
   `-SNAPSHOT` so main's snapshots move ahead of the release.

## Verifying a release

- `com.lowbudgetlcs:riot4k-api:<version>` resolves from
  `https://repo1.maven.org/maven2/com/lowbudgetlcs/`.
- `npm view @lowbudgetlcs/riot4k version` prints the release, and
  `Package.swift` on `main` points at the release's XCFramework zip.
- The docs site reflects the release commit.
- Consumers on all platforms get the new version: the KMP metadata publishes
  jvm/android/ios/macos/linux/js variants from the single artifact set.

## Versioning policy

While the SDK is `0.x`, changes driven by Riot's API reference (fields added or
removed by the daily [schema sync](.github/workflows/schema-sync.yml)) bump the
**minor** version, as Riven does; everything else follows semver. CocoaPods and
Carthage are intentionally not supported: CocoaPods trunk becomes read-only in
December 2026 and Carthage is unmaintained, so SPM is the only Apple channel.
