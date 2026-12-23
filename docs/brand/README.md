# OpenTenancy brand

The icon and colors of OpenTenancy (requirement 104, decision 326). The icon is a key whose ring is the O of "Open":
OpenTenancy opens the door to the work of landlords and is open source.

## Icon
- **Source:** [`icon.svg`](icon.svg) – a 64 × 64 grid, white key on a tile in the primary color with corners of radius 14.
- **Every other file is generated** from it: `node scripts/brand-assets.mjs` (needs `npm ci` in `frontend/` and in the
  website; `--website` writes only the files of the website and the social preview). Change only `icon.svg` and run the script again; check the output in.

| File | Size | Used for |
|---|---|---|
| `frontend/public/favicon.svg` | vector | browser tab; lighter tile in dark mode |
| `frontend/public/favicon.ico` | 16, 32, 48 | older browsers, bookmarks |
| `frontend/public/apple-touch-icon.png` | 180 | home screen on iPhone and iPad (square, the system rounds it) |
| `frontend/public/icons/icon-192.png`, `icon-512.png`, `icon-maskable-512.png` | 192, 512 | web manifest |
| `public/favicon.svg`, `logo.svg`, `apple-touch-icon.png` of the website repository (`OT_WEBSITE_DIR`, default `../OpenTenancyWebsite`, ADR-065) | | website tab and header |
| `public/og-image.png`, `og-image-en.png` of the website repository | 1200 × 630 | link preview (Open Graph), German and English, in the statement look of the website |
| `desktop/build/icon.svg`, `icon.png` | 1024 | desktop app; electron-builder makes `.icns` and `.ico` from it |
| `infra/self-hosting/keycloak-themes/opentenancy/login/resources/img/logo.svg` | vector | Keycloak login page |
| `backend/src/main/resources/desktop-login/logo.svg` | vector | login page of the local desktop app |
| `desktop/static/street/`, `backend/src/main/resources/desktop-login/*.svg` | vector | street on the loading screen and the login page of the desktop app; drawn by `node scripts/loading-street.mjs` (requirement 212) |
| `docs/brand/github-avatar.png` | 500 | GitHub organization (uploaded by hand) |
| `docs/brand/social-preview.png` | 1280 × 640 | GitHub repository (uploaded by hand), in the look of the website |

- **Small sizes:** the key has no fine details, so the same drawing works from 16 px on.
- **Word mark:** "Open" in the text color and "Tenancy" in the primary color, Roboto Medium (the bundled font of the
  application); in pictures it is rendered, so no font is loaded from elsewhere.
- **Don't:** change the proportions, put the key on another color than the tile, or add effects (shadows, gradients).

## Colors
Contrast ratios after WCAG 2.1 (AA: 4.5:1 for text, 3:1 for graphics).

| Token | Light | Dark | Contrast |
|---|---|---|---|
| Primary | `#2f4db3` | `#afc0ff` | light: 7.4:1 against white, 7.1:1 against the surface `#f9f9ff`; dark: 10.5:1 against `#111318` |
| On primary (text on primary) | `#ffffff` | `#102466` | 7.4:1 / 8.1:1 |
| Primary hover (darker / lighter) | `#22398a` | `#dde3ff` | 10.4:1 against white / 14.6:1 against `#111318` |
| Primary container (surfaces) | `#dde3ff` | `#22398a` | primary on it 5.8:1 (light) |
| On primary container | `#0b1a4d` | `#dde3ff` | 13.0:1 / 8.2:1 |
| Favicon tile in dark mode | – | `#5877e0` | 3.2:1 against a dark tab `#2d3138`, white key on it 4.1:1 |

- **Now:** the website and the login pages (Keycloak, local desktop login) use these colors.
- **Phase 19:** the Material theme of the application changes to this primary color (redesign).
