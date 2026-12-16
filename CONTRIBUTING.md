# Contributing

Thank you for helping with OpenTenancy – the property management software for private landlords and management companies. This page tells you how to build and test it and what a pull request needs.

## Before you start

- For a bug, open an issue with the steps to reproduce it. For a new function, open an issue first and describe the need: the scope follows `docs/roadmap.md`, and domain rules (tenancy law, utility statements) are decided before they are built (`docs/domain-model.md`).
- Security problems are reported privately, see [SECURITY.md](SECURITY.md).
- Be kind; see the [code of conduct](CODE_OF_CONDUCT.md).

## Building and testing

You need Docker, Java 25 and Node.js 26 (`.nvmrc`). The developer documentation is in [`docs/developer/`](docs/developer/README.md); the commands in short:

```bash
docker compose -f infra/docker-compose.yml up -d        # PostgreSQL, Keycloak, SeaweedFS, Mailpit
cd backend && ./gradlew bootRun                          # backend with demo data (profile dev)
cd frontend && npm start                                 # frontend on http://localhost:4200
cd backend && ./gradlew build                            # backend tests (needs Docker)
cd frontend && npm run test:ci && npm run lint           # frontend unit tests and lint
cd frontend && npm run e2e                               # end-to-end tests (Chromium)
cd desktop && npm test && npm run e2e                    # desktop app
```

Demo logins of the development stack (password `password`) are listed in `CLAUDE.md`.

## What a pull request needs

- **One feature or fix per pull request**, on a branch `feature/<short-name>` or `fix/<short-name>`.
- **Vertical slices:** a feature brings its database migration (Liquibase changeset), API, UI and tests.
- **Tests:** new logic without tests is not accepted. Statement and billing logic needs a test case with a hand-calculated example.
- **Help, "What's new" and website:** every change users can see updates the help in German and English with its screenshots and adds a "What's new" entry; such a pull request comes with a pull request in [OpenTenancyWebsite](https://github.com/fabberner/OpenTenancyWebsite) (features and screenshots), linked in its description as `fabberner/OpenTenancyWebsite#N`. Pull requests without a visible change get the label `no-docs`, those without a website change `no-website`.
- **Conventions:** see `CLAUDE.md` – English in code and docs, the domain terms (Unit, Property, Lease, …), money as `BigDecimal`, row-level security for every tenant-scoped table, no personal data in logs, no external fonts or CDNs.
- **Checks:** lint, format, unit and integration tests, E2E, license and security scans run in CI and must be green. Run the same jobs locally before you push with `scripts/ci-local.sh` (see [CI locally](docs/developer/ci.md)).

## How changes come in

Only the maintainer pushes to this repository. To contribute, fork it, push your branch to your fork and open a pull
request. The checks of a pull request from a fork start after the maintainer approved them once; they never receive
secrets.

## Contributor License Agreement (CLA)

Before your first pull request is merged, you sign the [Contributor License Agreement](CLA.md) once: a bot asks for it
on the pull request, and you answer with the comment

> I have read the CLA Document and I hereby sign the CLA

You keep the copyright to your contribution. You allow the maintainer to offer it under the AGPL-3.0 and, in addition,
under other licenses (for example a commercial license for a company that cannot meet the AGPL-3.0); in return the
maintainer promises that every contribution stays available under the AGPL-3.0.

## License

The project is published under the GNU Affero General Public License 3.0 (AGPL-3.0, see [LICENSE](LICENSE)). Contributions are made under the same license.
