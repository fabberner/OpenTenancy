# SonarQube baseline

Local scan of 2026-12-23 with SonarQube Community Build (requirement 107, `scripts/sonar-local.sh`). Quality profile "Sonar way".

| Measure | Value |
|---|---|
| Lines of code | 232687 |
| Coverage | 76.6 % |
| Duplicated lines | 0.5 % |
| Reliability issues (bugs) | 30 |
| Security issues (vulnerabilities) | 5 |
| Security hotspots to review | 0 |
| Maintainability issues (code smells) | 51 |

## Reliability

| Severity | Rule | Where | Message |
|---|---|---|---|
| MEDIUM | java:S6218 | `backend/src/main/java/org/opentenancy/communication/Correspondence.java:34` | Override equals and hashCode to consider array's content in the method |
| MEDIUM | java:S8786 | `backend/src/main/java/org/opentenancy/communication/TemplateRenderer.java:30` | Simplify this regular expression to reduce its runtime, as it has super-linear performance due to backtracking. |
| MEDIUM | java:S8786 | `backend/src/main/java/org/opentenancy/documents/OcrClient.java:64` | Simplify this regular expression to reduce its runtime, as it has super-linear performance due to backtracking. |
| MEDIUM | java:S8786 | `backend/src/main/java/org/opentenancy/mail/HtmlText.java:39` | Simplify this regular expression to reduce its runtime, as it has super-linear performance due to backtracking. |
| MEDIUM | java:S6218 | `backend/src/main/java/org/opentenancy/mail/MailConnector.java:222` | Override equals and hashCode to consider array's content in the method |
| MEDIUM | java:S6218 | `backend/src/main/java/org/opentenancy/organization/UserPictureRepository.java:62` | Override equals and hashCode to consider array's content in the method |
| MEDIUM | java:S6218 | `backend/src/main/java/org/opentenancy/paperless/PaperlessClient.java:174` | Override equals and hashCode to consider array's content in the method |
| MEDIUM | java:S6218 | `backend/src/main/java/org/opentenancy/paperless/PaperlessClient.java:278` | Override equals and hashCode to consider array's content in the method |
| MEDIUM | java:S6218 | `backend/src/main/java/org/opentenancy/portal/PortalPictureRepository.java:21` | Override equals and hashCode to consider array's content in the method |
| MEDIUM | java:S8786 | `backend/src/main/java/org/opentenancy/property/HouseRulesText.java:26` | Simplify this regular expression to reduce its runtime, as it has super-linear performance due to backtracking. |
| MEDIUM | java:S6218 | `backend/src/main/java/org/opentenancy/tenancy/ListingService.java:529` | Override equals and hashCode to consider array's content in the method |
| MEDIUM | java:S6218 | `backend/src/main/java/org/opentenancy/tenancy/PublicListingService.java:101` | Override equals, hashCode and toString to consider array's content in the method |
| MEDIUM | java:S6218 | `backend/src/main/java/org/opentenancy/tickets/ContractorOrderService.java:78` | Override equals and hashCode to consider array's content in the method |
| MEDIUM | java:S8786 | `backend/src/test/java/org/opentenancy/accounting/Pain008WriterTest.java:60` | Simplify this regular expression to reduce its runtime, as it has super-linear performance due to backtracking. |
| MEDIUM | java:S8786 | `backend/src/test/java/org/opentenancy/portal/ConfirmationLinkIntegrationTest.java:354` | Simplify this regular expression to reduce its runtime, as it has super-linear performance due to backtracking. |
| MEDIUM | java:S8786 | `backend/src/test/java/org/opentenancy/shared/logging/PersonalDataLogGuard.java:26` | Simplify this regular expression to reduce its runtime, as it has super-linear performance due to backtracking. |
| MEDIUM | typescript:S8786 | `desktop/src/local/folders.ts:70` | Simplify this regular expression to reduce its runtime, as it has super-linear performance due to backtracking. |
| MEDIUM | typescript:S8786 | `frontend/src/app/core/contact-links.ts:24` | Simplify this regular expression to reduce its runtime, as it has super-linear performance due to backtracking. |
| MEDIUM | typescript:S8786 | `frontend/src/app/core/runtime-config.ts:33` | Simplify this regular expression to reduce its runtime, as it has super-linear performance due to backtracking. |
| MEDIUM | Web:TableHeaderHasIdOrScopeCheck | `frontend/src/app/pages/accounting/dunning-page.html:176` | Add either an 'id' or a 'scope' attribute to this <th> tag. |
| MEDIUM | Web:TableHeaderHasIdOrScopeCheck | `frontend/src/app/pages/accounting/dunning-page.html:177` | Add either an 'id' or a 'scope' attribute to this <th> tag. |
| MEDIUM | Web:S5256 | `frontend/src/app/pages/bills/bill-dialog.html:74` | Add "<th>" headers to this "<table>". |
| MEDIUM | Web:InputWithoutLabelCheck | `frontend/src/app/pages/bills/bills-page.html:14` | Add an "id" attribute to this input field and associate it with a label. |
| MEDIUM | typescript:S8786 | `frontend/src/app/pages/bills/e-invoice.ts:80` | Simplify this regular expression to reduce its runtime, as it has super-linear performance due to backtracking. |
| MEDIUM | typescript:S8786 | `frontend/src/app/pages/circulars/circulars.ts:33` | Simplify this regular expression to reduce its runtime, as it has super-linear performance due to backtracking. |
| MEDIUM | typescript:S8786 | `frontend/src/app/pages/reletting/reletting-dialogs.ts:158` | Simplify this regular expression to reduce its runtime, as it has super-linear performance due to backtracking. |
| MEDIUM | typescript:S6544 | `frontend/src/app/pages/site-inspections/site-inspection-page.ts:173` | Promise-returning method provided where a void return was expected by extended/implemented type 'OnInit'. |
| MEDIUM | typescript:S9383 | `frontend/src/offline-main.ts:34` | Promises must be awaited, end with a call to .catch, end with a call to .then with a rejection handler or be explicitly marked as ignored with the `void` operator. |
| MEDIUM | css:S4649 | `frontend/src/styles.scss:452` | Missing generic font family |
| HIGH | css:S4670 | `frontend/src/styles.scss:1090` | Unknown type selector "markdown" |

## Security

| Severity | Rule | Where | Message |
|---|---|---|---|
| HIGH | java:S4790 | `backend/src/main/java/org/opentenancy/paperless/PaperlessExportService.java:383` | Make sure this weak hash algorithm is not used in a sensitive context here. |
| HIGH | java:S5443 | `backend/src/main/java/org/opentenancy/transfer/TransferService.java:285` | Make sure publicly writable directories are used safely here. |
| BLOCKER | typescript:S6268 | `frontend/src/app/pages/confirmations/public-confirmation-page.ts:283` | Make sure disabling Angular built-in sanitization is safe here. |
| BLOCKER | typescript:S6268 | `frontend/src/app/pages/paperless/document-inbox-page.ts:616` | Make sure disabling Angular built-in sanitization is safe here. |
| LOW | python:S5332 | `infra/images/ocr/server.py:129` | Using HTTP protocol is insecure. Use HTTPS instead. |

## Security hotspots

None to review.

## Maintainability by rule

| Rule | Severity | Count | Example |
|---|---|---|---|
| typescript:S7059 | HIGH | 16 | Refactor this asynchronous operation outside of the constructor. |
| java:S8696 | MEDIUM | 9 | Use ".equals()" instead of "==" or "!=" to compare objects of value-based types. |
| java:S1845 | BLOCKER | 8 | Rename field "events" to prevent any misunderstanding/clash with field "EVENTS". |
| Web:S6850 | LOW | 7 | Headings must have content and the content must be accessible by a screen reader. |
| typescript:S3516 | BLOCKER | 4 | Refactor this function to not always return the same value. |
| javascript:S7767 | HIGH | 4 | Use `Math.trunc` instead of `<< 0`. |
| typescript:S7773 | LOW | 1 | Prefer `Number.parseInt` over `parseInt`. |
| typescript:S7767 | HIGH | 1 | Use `Math.trunc` instead of `\| 0`. |
| typescript:S7737 | MEDIUM | 1 | Do not use an object literal as default for parameter `browser`. |
