# GitHub Actions

Which workflows run when, and how the jobs of the two big ones depend on each other. The source of truth is
`.github/workflows/`; update these diagrams when a workflow gains or loses a job or trigger. To run the CI jobs on your
own machine see [CI locally](ci.md).

## Workflows and their triggers

```mermaid
flowchart LR
    PR([pull request])
    PUSH([push to main])
    TAG([tag v*])
    MONDAY([Monday 02:23 UTC])
    WEEKLY([Monday 05:17 UTC])
    MANUAL([manual run])
    COMMENT([PR comment])

    CI[ci.yml<br/>CI]
    SEC[security.yml<br/>Security]
    BAK[backup.yml<br/>Backup]
    DOCS[docs.yml<br/>User documentation]
    CLOC[cloc.yml<br/>Lines of code]
    CLA[cla.yml<br/>CLA]
    RELEASE[release.yml<br/>Release]

    PR --> CI & SEC & DOCS & CLOC & CLA
    PR -- "infra/**, db changelog" --> BAK
    PUSH --> CI & SEC
    PUSH -- "infra/**, db changelog" --> BAK
    MONDAY --> CI
    WEEKLY --> SEC
    MANUAL --> CI & SEC
    COMMENT -- "recheck / CLA signature" --> CLA
    TAG --> RELEASE
```

| Workflow | Purpose | Notes |
| --- | --- | --- |
| `ci.yml` | Build, tests, checks, images, E2E | Pull requests run only the jobs of the changed areas (requirement 106); push to `main`, the weekly run and a manual run run everything |
| `security.yml` | gitleaks over the history, Trivy on the dependencies | `dependencies` only when a dependency file changed |
| `backup.yml` | Self-hosting backup, restore and update | Only for changes in `infra/` or the database changelog |
| `docs.yml` | Help and "What's new" updated with the UI; a new "What's new" entry links a pull request of `fabberner/OpenTenancyWebsite` | Skipped with the labels `no-docs` / `no-website`; the website check also for forks (the website repository is private) |
| `cloc.yml` | Lines of code of the pull request | Not for Dependabot |
| `cla.yml` | Contributor licence agreement signed | `pull_request_target`; re-run with the comment `recheck` |
| `desktop-packages.yml` | Packages of the desktop app on macOS, Windows and Linux | Pull requests that change `desktop/`; called by `release.yml` |
| `release.yml` | Jar, desktop packages, Android app, images, smoke test, GitHub release | Tags `v*` |

Dependabot (`.github/dependabot.yml`) opens weekly pull requests for Gradle, npm, GitHub Actions, Docker and Docker
Compose; they run through the same workflows.

## CI jobs (`ci.yml`)

`changes` decides the areas (`.github/scripts/changed-areas.sh`); every job runs only when its area changed. Dashed
boxes run only weekly, on `main` or on a manual run, not on pull requests (requirement 129).

```mermaid
flowchart LR
    changes[Changes]

    subgraph backend [Backend]
        compile[Backend · compile]
        unit[Backend · unit tests]
        integration[Backend · integration tests]
        checks[Backend · OpenAPI and changelog checks]
    end

    subgraph clients [Clients]
        frontend[Frontend · lint, unit tests and build]
        desktop[Desktop · checks]
        desktopLocal[Desktop · local app]
        mobile[Mobile · checks]
        android[Mobile · Android]
        ios[Mobile · iOS<br/>macOS runner]
    end

    subgraph other [Other]
        shell[Self-hosting · shellcheck]
        licenses[Licenses · check]
    end

    subgraph e2eGroup [Images and E2E]
        images[Docker · images]
        e2e[E2E · shard 1–3]
        browsers[E2E · browsers]
        scenarios[E2E · scenarios]
        accessLog[E2E · access log check]
    end

    report[Test report]
    sonar[Quality · SonarQube]
    result{{CI · result}}
    weekly[CI · weekly report<br/>issue on failure]

    changes --> compile & frontend & desktop & mobile & android & ios & shell & licenses
    compile --> unit & integration & checks & desktopLocal
    compile --> images
    frontend --> images
    images --> e2e & browsers & scenarios
    e2e --> accessLog
    unit & integration & frontend & e2e & browsers --> report
    unit & integration --> sonar
    unit & integration & checks & frontend & desktop & desktopLocal & shell & licenses --> result
    e2e & browsers & scenarios & accessLog & report & sonar --> result
    result --> weekly

    classDef offPr stroke-dasharray: 5 5
    class ios,browsers,scenarios,sonar,weekly offPr
```

- `CI · result` is the one check to require on `main`: it fails when a job it needs failed; skipped jobs count as passed.
  The mobile jobs (`Mobile · checks`, `Android`, `iOS`) are not among its needs.
- `Mobile · iOS` runs only when `mobile/ios/` changed or everything runs; `Mobile · Android` is skipped with the
  repository variable `CI_LOCAL_NO_ANDROID_SDK=true`.
- `Quality · SonarQube` also needs the repository variable `SONAR_ENABLED=true`.
- `CI · weekly report` opens an issue when the weekly run fails, comments while it stays red and closes it when it is
  green again.
- A newer push to the same branch cancels the running build (`concurrency`).

## Release jobs (`release.yml`)

```mermaid
flowchart LR
    check[Release · checks]
    jar[Release · backend jar]
    desktop["Release · desktop<br/>macOS arm64 · macOS x64 · Windows x64 · Linux x64 · Linux arm64"]
    android[Release · Android app]
    images["Release · image<br/>backend · frontend · postgres · installer · ocr"]
    smoke[Release · smoke test amd64]
    publish[Release · publish]
    homebrew[Release · Homebrew cask]

    check --> jar & android
    jar --> desktop & images
    images --> smoke
    smoke & desktop & android --> publish
    publish --> homebrew

    classDef optional stroke-dasharray: 5 5
    class homebrew optional
```

The images go to `ghcr.io/<repository owner>`; the Homebrew cask only with the repository variable `HOMEBREW_TAP=true`.
Releases are never cancelled by a newer push.
