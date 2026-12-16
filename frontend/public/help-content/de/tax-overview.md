# Steuerübersicht

Die Steuerübersicht zeigt die Einnahmen und Werbungskosten einer Liegenschaft für ein Jahr und einen Eigentümer, gegliedert wie die „Anlage V“ der Einkommensteuererklärung. Sie oder Ihre Steuerberatung können die Steuererklärung daraus ausfüllen. Sie ist eine Vorbereitung – keine Steuerberatung und kein Steuerformular.

![Steuerübersicht einer Liegenschaft](tax-overview-page.png)

## Wer darf das? {#permissions}

Administratoren, Verwalter, die Buchhaltung und Nur-Lesen sehen die Steuerübersicht. Administratoren, Verwalter und die Buchhaltung exportieren sie und erfassen die Abschreibungsdaten der Gebäude. Sachbearbeiter sehen keine Finanzdaten.

<!-- decision 236 -->

## Schritt für Schritt {#steps}

1. Öffnen Sie **Buchhaltung** › **Steuern und Export** › **Steuerübersicht**.
2. Wählen Sie das **Jahr** (voreingestellt: das Vorjahr), die **Liegenschaft** und den **Eigentümer**. Als privater Vermieter lassen Sie **Die Organisation** stehen; bei mehreren Eigentümern wählen Sie den Eigentümer, dessen Erklärung Sie vorbereiten.
3. Lesen Sie **Einnahmen**, **Werbungskosten** und das **Ergebnis**. Ein Klick auf den Pfeil einer Zeile zeigt jeden Betrag dahinter mit Datum.
4. Erfassen Sie unter **Abschreibung der Gebäude** die Daten jedes Gebäudes, das **nicht erfasst** zeigt (siehe [Abschreibung](tax-overview.md#depreciation)).
5. **Exportieren** Sie die Übersicht als Excel oder CSV für Ihre Steuerberatung.

## Die Zeilen {#lines}

- **Mieteinnahmen**: Grundmiete und weitere Mietbestandteile wie Stellplätze, nach dem Tag des Eingangs.
- **Umlagen (Vorauszahlungen)**: die eingegangenen Vorauszahlungen für Betriebs- und Heizkosten.
- **Nachzahlungen und Erstattungen aus Nebenkostenabrechnungen**: eingegangene Nachzahlungen; an Mieter erstattete Guthaben mindern die Zeile.
- **Sonstige Einnahmen**.
- **Abschreibung (AfA)**: der Gebäude und der Modernisierungen.
- **Schuldzinsen**: die Zinsen der im Jahr fälligen Raten der [Kredite](loans.md) des Eigentümers.
- **Grundsteuer**, **Betriebskosten**, **Verwaltungskosten**, **Versicherungen**, **Geldbeschaffungs- und Kontoführungskosten**, **Sonstige Werbungskosten**: die im Jahr bezahlten Rechnungen, nach der Steuerkategorie ihrer [Kostenart](cost-types.md#expense-groups).
- **Erhaltungsaufwand**: im Jahr bezahlte Reparaturen oder der Jahresanteil verteilten Erhaltungsaufwands.

Kautionen sind keine Einnahmen und erscheinen nicht.

## Abschreibung {#depreciation}

Klicken Sie neben einem Gebäude auf **Erfassen** und füllen Sie **Angeschafft am**, **Kaufpreis inkl. Nebenkosten**, **Anteil Grund und Boden** und **Baujahr (Fertigstellung)** aus. Die Anwendung schlägt den **AfA-Satz** nach dem Baujahr vor:

- fertiggestellt vor 1925: 2,5 %,
- fertiggestellt ab 1925: 2 %,
- fertiggestellt ab 2023: 3 %.

Mit einem Gutachten können Sie einen anderen **AfA-Satz** oder die **Bemessungsgrundlage (von Hand)** eintragen. Im Jahr der Anschaffung zählen nur die Monate ab dem Monat der Anschaffung.

**Beispiel:** gekauft für 450.000,00 € mit 90.000,00 € für Grund und Boden, fertiggestellt 1972: (450.000,00 − 90.000,00) × 2 % = 7.200,00 € im Jahr. Gekauft am 15. April: 7.200,00 × 9 ÷ 12 = 5.400,00 € im ersten Jahr.

Rechnungen von Kostenarten der Gruppe **Modernisierung** sind Herstellungskosten: Sie werden nicht sofort abgezogen, sondern ab dem Jahr der Zahlung zur Bemessungsgrundlage addiert.

<!-- decision 239 -->

### Verkauf im Laufe des Jahres {#sale}

Wechselt ein Anteil an der Liegenschaft im Laufe des Jahres den Eigentümer, folgt die AfA jedes Eigentümers seinen Monaten:

- Ein Monat zählt für einen Eigentümer, wenn er an mindestens einem Tag des Monats einen Anteil hielt, und zwar mit dem höchsten Anteil dieses Monats. Der Verkäufer zählt die Monate bis einschließlich des Monats des Übergangs von Nutzen und Lasten, der Käufer die Monate ab diesem Monat. Beim üblichen Übergang am 1. eines Monats überschneiden sich die Monate nicht.
- AfA des Eigentümers = Jahresbetrag × Summe seiner Monatsanteile ÷ 12. Modernisierung wird nach denselben Monaten aufgeteilt.
- Die Gebäudedaten beschreiben eine Anschaffung. Ein Käufer aus einem [erfassten Verkauf](ownership.md#owner-change) nach dieser Anschaffung erhält aus ihnen keine AfA, auch nicht aus Modernisierung, die vor seinem Übergang bezahlt wurde; die Zeile des Gebäudes sagt „Erworben am … – die AfA Ihres eigenen Kaufpreises wird hier nicht berechnet.“ Berechnen Sie die AfA des eigenen Kaufpreises des Käufers mit Ihrer Steuerberatung. Ein von Hand erfasster Eigentümer (zum Beispiel ein Erbe) führt die Daten fort.

**Beispiel:** Jahresbetrag 7.200,00 €, A und B gehört je die Hälfte, A verkauft an C mit Übergang am 15. April. A: Januar bis April, 4 × ½ = 2 Monate → 7.200,00 × 2 ÷ 12 = 1.200,00 €. B: 12 × ½ = 6 Monate → 3.600,00 €. C: eigener Kauf, hier nicht berechnet. Bei einem Übergang am 1. Juli erhält A 6 × ½ = 3 Monate → 1.800,00 €.

<!-- decisions 601, 602 -->

## Erhaltungsaufwand verteilen {#spread}

Größerer Erhaltungsaufwand kann auf 2 bis 5 Jahre verteilt werden (§ 82b EStDV). Wählen Sie in der [Rechnung](bills.md#create) einer Instandhaltungs-Kostenart **Steuerlich verteilen**. Die Steuerübersicht zeigt dann in jedem dieser Jahre den Jahresanteil.

**Beispiel:** 4.500,00 €, bezahlt 2026, verteilt auf 3 Jahre: 1.500,00 € in 2026, 2027 und 2028.

<!-- decision 240 -->

## Gut zu wissen {#good-to-know}

- **Nach Zahlungsdatum:** Einnahmen zählen im Jahr des Eingangs, Ausgaben im Jahr, in dem die Rechnung bezahlt wurde. Rechnungen ohne Zahlungsdatum sind nicht enthalten; die Übersicht nennt ihre Anzahl.
- **Jahreswechsel:** Miete, die innerhalb der 10 Tage um den 1. Januar bezahlt und fällig ist, zählt zum Jahr der Fälligkeit – zum Beispiel die Januarmiete, die am 28. Dezember bezahlt wurde.
- **Miteigentümer:** Jeder Eigentümer sieht seinen Anteil an den Beträgen der Liegenschaft, nach dem Eigentumsanteil am Tag der Zahlung; die AfA nach den Monaten des Eigentums (siehe [Verkauf im Laufe des Jahres](tax-overview.md#sale)). Ein Kredit gehört nur seinem Eigentümer.
- **Selbstnutzung:** Selbst genutzte oder ohne Vermietungsabsicht leer stehende Einheiten werden nicht berücksichtigt; ihre Kosten sind dann eventuell nur teilweise abziehbar.
- **Stornierte Rechnungen** zählen nicht mehr, auch nicht ihre verteilten Anteile.
- Nur für Liegenschaften in Deutschland; für andere Länder wird die Übersicht nicht berechnet (siehe [Rechtsordnungen](jurisdictions.md)).

<!-- decisions 237, 238, requirement 071 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

Einkünfte aus Vermietung und Verpachtung (§ 21 EStG) sind der Überschuss der Einnahmen über die Werbungskosten (§ 9 EStG), nach dem Zufluss- und Abflussprinzip (§ 11 EStG). Gebäude werden linear abgeschrieben (§ 7 Abs. 4 EStG); im Jahr der Anschaffung und eines Verkaufs zählen nur die Monate des Eigentums (§ 7 Abs. 1 Satz 4 EStG, R 7.4 Abs. 8 EStR); Erhaltungsaufwand kann auf 2–5 Jahre verteilt werden (§ 82b EStDV). Das ist eine Vorbereitung der Steuererklärung und keine Steuerberatung; fragen Sie im Zweifel Ihre Steuerberatung.

## Verwandte Kapitel {#related}

- [Kredite](loans.md)
- [Rechnungen](bills.md)
- [Kostengruppen](cost-types.md#expense-groups)
- [Auswertungen](reports.md#finances)
