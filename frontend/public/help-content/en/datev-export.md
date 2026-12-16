# DATEV export

The DATEV export hands the bookkeeping to your tax advisor: rent receivables, payments, bills and payouts as a DATEV posting batch with the master data of debtors and creditors.

## Who may do it {#permissions}

**Administrators** and **accountants** set up DATEV clients and accounts and export.

<!-- decision 71, requirement 022 -->

## Setting up {#setup}

**Accounting** › **Tax and export** › **DATEV export**:

1. Tab **DATEV clients:** **New DATEV client** with consultant number, client number, chart of accounts (SKR 03 or SKR 04), account length, the month the fiscal year starts, the first debtor and creditor numbers and the properties of the client. By default one client covers all properties; with one client per owner (group) choose its properties.
2. Tab **Accounts:** map the accounts together with your tax advisor – a revenue account per rent line and charge type, an expense account per cost type, a financial account per bank account, clearing accounts and the deposit liability account. The application ships no default accounts.

<!-- decisions 80, 82 -->

## Exporting {#export}

1. Tab **Export:** choose the client and the months (within one fiscal year) and click **Preview**: number of postings, total, new personal accounts and warnings – for example missing accounts.
2. **Export ZIP** downloads the posting batch and the master data of debtors and creditors. The export is listed under **Exports**.

![DATEV export](datev-export-page.png)

A first test import by your tax advisor confirms the account mapping.

## What is posted {#postings}

| Event                             | Debit                            | Credit                 | Date         |
| --------------------------------- | -------------------------------- | ---------------------- | ------------ |
| Rent line, statement balance, fee | debtor of the lease              | revenue account        | due date     |
| Deposit                           | debtor of the lease              | deposit liability      | due date     |
| Payment assigned to a lease       | financial account                | debtor                 | booking date |
| Payment not assigned              | financial account                | clearing account       | booking date |
| Bill                              | expense account of the cost type | creditor of the vendor | invoice date |
| Payment of a bill                 | creditor                         | financial account      | booking date |
| Owner payout                      | owner clearing account           | financial account      | booking date |

Each lease gets a debtor number, each vendor a creditor number; they are kept for later exports. Posting texts contain references only (lease reference, invoice number); names appear only in the master data file.

<!-- decision 82, requirement 024 -->

## Good to know {#good-to-know}

- A period can be exported again; the preview warns "already exported" and lists the postings created since. Locking periods happens in DATEV.
- Postings carry no tax key. Commercial leases with VAT are not yet supported and are listed as a warning.

<!-- decisions 81, 83 -->

## Related chapters {#related}

- [Payments and bank accounts](payments.md)
- [Bills](bills.md)
- [Owner statements](owner-statements.md)
