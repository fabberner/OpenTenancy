# Frontend

Angular application (standalone components, zoneless, TypeScript strict, Angular Material).

## Commands

| Command                           | Purpose                                                                                             |
| --------------------------------- | --------------------------------------------------------------------------------------------------- |
| `npm start`                       | Dev server on http://localhost:4200; `/api` and `/actuator` are proxied to the backend on port 8080 |
| `npm test`                        | Unit tests (Vitest), watch mode                                                                     |
| `npm run test:ci`                 | Unit tests, single run                                                                              |
| `npm run e2e`                     | End-to-end tests (Playwright, Chromium); starts backend and dev server itself                       |
| `npm run e2e:stack`               | End-to-end tests against the Docker Compose stack on http://localhost:8000                          |
| `npm run generate:api`            | Generates the API client from `../backend/openapi.yaml` (runs before start, build and tests)        |
| `npm run lint`                    | ESLint (angular-eslint, incl. template accessibility rules)                                         |
| `npm run format` / `format:check` | Prettier                                                                                            |
| `npm run build`                   | Production build into `dist/`                                                                       |

First-time setup for E2E tests: `npx playwright install chromium`.

## Structure

```
src/app/api/        Generated API client (not checked in, see ADR-012)
src/app/core/       App-wide infrastructure (auth, forms and errors, lists, i18n, navigation)
src/app/pages/      Routed pages (lazy loaded)
src/testing/        Test helpers (not part of the app build)
public/i18n/        Translation files (en.json, de.json)
e2e/                Playwright tests
```

## Conventions

- UI texts only via Transloco keys; every key exists in `en.json` and `de.json`.
- Fonts and icons are self-hosted (`@fontsource/roboto`, `material-symbols`); no requests to Google Fonts (GDPR).
- Use `data-testid` attributes for elements that tests interact with.
