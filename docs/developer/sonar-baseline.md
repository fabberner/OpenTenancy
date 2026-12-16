# SonarQube baseline

Local scan of 2026-12-01 with SonarQube Community Build (requirement 107, `scripts/sonar-local.sh`). Quality profile "Sonar way".

| Measure | Value |
|---|---|
| Lines of code | 148374 |
| Coverage | 74.8 % |
| Duplicated lines | 0.9 % |
| Reliability issues (bugs) | 0 |
| Security issues (vulnerabilities) | 0 |
| Security hotspots to review | 0 |
| Maintainability issues (code smells) | 22 |

## Reliability

None.

## Security

None.

## Security hotspots

None to review.

## Maintainability by rule

| Rule | Severity | Count | Example |
|---|---|---|---|
| Web:S6850 | LOW | 7 | Headings must have content and the content must be accessible by a screen reader. |
| java:S8696 | MEDIUM | 4 | Use ".equals()" instead of "==" or "!=" to compare objects of value-based types. |
| typescript:S3516 | BLOCKER | 4 | Refactor this function to not always return the same value. |
| typescript:S7059 | HIGH | 3 | Refactor this asynchronous operation outside of the constructor. |
| java:S1845 | BLOCKER | 2 | Rename field "events" to prevent any misunderstanding/clash with field "EVENTS". |
| typescript:S7773 | LOW | 1 | Prefer `Number.NaN` over `NaN`. |
| typescript:S8780 | MEDIUM | 1 | Await or return this async assertion. |
