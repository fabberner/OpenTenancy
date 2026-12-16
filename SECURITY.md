# Security policy

## Supported versions

Security fixes are made for the **latest release** only. Please update to it before reporting; the update path is described in the handbook of the installation package (`./update.sh <version>`).

## Reporting a vulnerability

Please report vulnerabilities **privately**, never in a public issue:

- through GitHub's [private vulnerability reporting](../../security/advisories/new) of this repository, or
- by email to **opentenancy@outlook.de**.

Please include what is affected (version, component, configuration), how to reproduce it and the impact you expect. Do not include real personal data of tenants or owners; the demo data of the development stack are enough.

## What happens next

- You get an answer within **5 working days**.
- We confirm the problem, agree on a disclosure date with you (normally within 90 days) and publish a fixed release.
- We name you in the release notes if you like.

There is no bug bounty.

## Scope

The application (backend, frontend, portal), the installation package (`infra/self-hosting`), the container images and the desktop app. Findings of the automated scans (Trivy, gitleaks) that are already listed with a reason in `.trivyignore` or `.gitleaks.toml` are known.
