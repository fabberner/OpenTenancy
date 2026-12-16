# SEPA schemas for tests

`pain.008.001.08.xsd` is the schema of the EPC SEPA Direct Debit Core implementation guidelines
(EPC130-08, 2023 version 1.0, customer-to-PSP), based on ISO 20022 pain.008.001.08. The schemas are published
for free use by the European Payments Council and ISO 20022; this copy was taken from a bank's public download
page on 2026-12-07 unchanged. Tests validate generated direct debit files against it after one repair: this copy defines
`ServiceLevel8Choice` as a sequence with a mandatory `Prtry`, while ISO 20022 defines a choice of `Cd` or `Prtry`; the
test restores the choice (requirement 181, ADR-055).
