# Test e-invoices (requirement 182)

| File | Source | License |
|---|---|---|
| `xrechnung-01.01a-INVOICE_ubl.xml`, `xrechnung-01.01a-INVOICE_uncefact.xml` | KoSIT XRechnung test suite, `src/test/business-cases/standard/` (github.com/itplr-kosit/xrechnung-testsuite) | Apache-2.0 |
| `zugferd-EN16931_Einfach.pdf` | Mustang project, `library/src/test/resources/EN16931_Einfach.pdf` (github.com/ZUGFeRD/mustangproject) | Apache-2.0 |
| `zugferd-E10_Gutschrift.pdf` | Mustang project, `library/src/test/resources/ZF252_Beispiele/3. EN16931/E10_Gutschrift/E10_01_Gutschrift_fx.pdf` | Apache-2.0 |

`demo-hausmeister.xml` (also `frontend/e2e/fixtures/xrechnung-hausmeister.xml`) is derived from the KoSIT file 01.01a with the demo service provider and property.

The official files are used unchanged; tests derive variants (wrong totals, credit note, labour line) in memory.
