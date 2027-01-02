# Making a release

How the self-hosting images are published (requirement 080, ADR-036). A release is made only when the maintainer asks
for it, e.g. "Release 2026.12.0-alpha.1".

## Version

Calendar versions (decision 250): `YYYY.MM.N`, while in alpha `YYYY.MM.N-alpha.N`.

| Example | Meaning |
| --- | --- |
| `2026.12.0-alpha.1` | first alpha release in December 2026 |
| `2026.12.0-alpha.2` | the next alpha in the same month (fixes or features) |
| `2027.01.0` | a release in January 2027 once out of alpha |
| `2027.01.1` | a fix of it |

Image tags: the full version and the month (`2026.12.0-alpha.1` and `2026.12-alpha`); there is no `latest`.
Builds without a tag report `0.0.0-dev+<commit>`.

## Checklist

1. `main` is green in CI (all jobs, including E2E).
2. Write the "What's new" section of the release, in German and English and only now (decision 579): the new features
   and noticeable changes since the last tag (`git log <last tag>..main --merges`), no bug fixes. Its heading names the
   version, e.g. `## Januar 2027 – Version 2027.01.0 {#2027-01-15-version-2027-01-0}`; the workflow refuses a tag without it and uses
   the section as release notes.
3. Tag the commit on `main` and push the tag:

   ```bash
   git tag -a v2026.12.0-alpha.1 -m "Release 2026.12.0-alpha.1"
   git push origin v2026.12.0-alpha.1
   ```

## What the workflow does

`.github/workflows/release.yml`:

1. **Checks:** the tag is a calendar version, the commit is on `main`, "What's new" names the version.
2. **Backend jar:** built once with `APP_VERSION` (it does not depend on the architecture).
3. **Images:** backend, frontend, postgres, installer and ocr for `linux/amd64` and `linux/arm64` with SBOM and provenance,
   pushed to `ghcr.io/<owner>/opentenancy-<image>:<version>-rc` (`<owner>` is the owner of the repository, `fabberner`). A version that exists already is refused.
4. **Smoke test:** `infra/self-hosting/test/install-test.sh` installs the `amd64` candidates with `setup.sh` (no
   questions, Mailpit as SMTP server) and checks ports, the Keycloak administration, a restart, the reported version
   and the first administrator in the browser (requirement 081); the postgres and installer images contain
   `/licenses/LICENSE`.
5. **Desktop app** (requirements 099 and 100, in parallel to the images): each package is built on a runner of its
   own system and processor (macOS arm64 and x64, Windows x64, Linux x64 and arm64), because it bundles a native
   Java runtime and PostgreSQL for the local app; unsigned during the alpha. The job is the workflow
   `desktop-packages.yml`, which also runs for pull requests that change `desktop/`.
6. **Publish:** the candidates get the version tags (no rebuild) and a GitHub release with the "What's new" section
   is created (pre-release while in alpha), with the desktop packages and their `SHA256SUMS` attached.

## When it fails

- **Checks, jar or desktop:** fix on `main`, delete the tag (`git push --delete origin vX` and `git tag -d vX`) and tag again.
- **Images or smoke test:** nothing was tagged with the version yet; only `…-rc` candidates exist. Fix, delete and
  push the tag again (the candidates are overwritten).
- **Publish:** run the job again; `imagetools create` and the release are repeatable. If the workflow itself has to be
  fixed, do not move the tag once the images have the version: they are public and would be overwritten. Create the
  GitHub release from the desktop packages of the run (kept for three days) and fix the workflow for the next release.

## Building locally

The multi-arch build can be checked without publishing (needs a `docker-container` builder):

```bash
docker buildx create --name ot-multiarch --driver docker-container   # once
(cd backend && APP_VERSION=2026.12.0-alpha.0 ./gradlew bootJar)
docker buildx build --builder ot-multiarch --platform linux/amd64,linux/arm64 \
  --build-arg APP_VERSION=2026.12.0-alpha.0 -f backend/Dockerfile .
# likewise frontend/Dockerfile, infra/images/postgres/Dockerfile, infra/images/installer/Dockerfile
```

## Access to the images

The images are public from the first release on (requirement 101); installations pull them without login. Before, they
were private (decision 249) and installations logged in with a read-only token.

## Checked before the first release (requirement 091)

The workflow has not run on GitHub yet (state of 2027-01-01). It was checked locally on 2026-11-30:

| Check | How | Result |
|---|---|---|
| Syntax, expressions, shell | `actionlint` for all workflows | passed |
| Job "Release · checks" | `act` with a tag event | passed for a correct tag; refuses a wrong tag and a missing "What's new" section. **Fixed:** the step "The tag is on main" ran `git fetch` without credentials (`persist-credentials: false`, private repository) and would have failed; `fetch-depth: 0` brings `origin/main` already |
| Job "Release · backend jar" | `APP_VERSION=… ./gradlew bootJar` | the jar reports the version (`build-info.properties`) |
| Jobs "Release · image …" | the same `docker buildx build` (amd64 and arm64, SBOM, provenance) pushing to a local registry instead of GHCR | all four images built and pushed |
| Job "Release · publish" | the same `docker buildx imagetools create` tags against the local registry | the candidates got the version and month tags without a rebuild |
| Job "Release · smoke test" | `install-test.sh` with the candidates from the local registry (`OT_TEST_IMAGES`, `OT_TEST_VERSION`) | passed (arm64 on the Mac; CI runs amd64) |

**Only the first real run can check:**
- the login to GHCR with `GITHUB_TOKEN` and the push of the packages (the packages are created private, decision 249);
- the attestations stored in GHCR;
- `gh release create` with the notes from "What's new";
- the amd64 smoke test on the runner (ports 80 and 443).

## First release – checklist

1. GitHub Actions works again, and a full CI run on `main` is green, including "E2E · browsers" and "Security · …".
2. "What's new" has the heading with the version of the tag in both languages (now
   `## January 2027 – Initial release (2027.01.0-alpha.1)`), merged to `main`.
3. Tag and push (see "Checklist" above). Watch the run; if a step fails, see "When it fails".
4. After the run:
   - GHCR lists the five packages (backend, frontend, postgres, installer, ocr) with `2027.01.0-alpha.1`, `2027.01-alpha` and the `-rc` tag;
   - they can be pulled without a login; packages published from the public repository are public, nothing has to be set;
   - the GitHub release is a pre-release with the notes.
5. **Test installation:** run `./update.sh 2027.01.0-alpha.1` in the installation folder; without a backup target add
   `--without-backup` (after a manual `pg_dump`) or configure a target first.
