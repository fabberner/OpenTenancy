# Wirtschaftsplan und Hausgeld

Jedes Jahr beschließen die Eigentümer einen Wirtschaftsplan. Daraus schuldet jede Einheit monatliches Hausgeld. Die Anwendung berechnet das Hausgeld je Einheit, fordert es auf den Einheitenkonten, ordnet die Zahlungen zu und mahnt Rückstände – wie bei der Miete.

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer** und **Sachbearbeiter** bereiten Wirtschaftspläne und Rücklagen vor.
- Einen Wirtschaftsplan aktivieren und Sonderumlagen fordern: **Administratoren**, **Objektbetreuer** und **Buchhaltung**.

<!-- decision 71 -->

## Einen Wirtschaftsplan vorbereiten {#budget}

Klicken Sie auf der Seite der Gemeinschaft auf **Neuer Wirtschaftsplan**, wählen Sie das **Jahr** und ergänzen Sie die **Positionen**:

- **Kosten:** der erwartete Jahresbetrag einer Kostenart mit ihrem Schlüssel.
- **Verwaltervergütung:** je Einheit und Monat oder als Summe.
- **Rücklage:** die Zuführung zu einer Rücklage (zum Beispiel der Erhaltungsrücklage), meist nach Miteigentumsanteilen.

Die Vorschau **Hausgeld je Einheit** zeigt die Jahressumme und das monatliche Hausgeld jeder Einheit.

![Wirtschaftsplan](weg-house-money-budget.png)

**Beispiel** – WEG „Ahornweg 5“, Wirtschaftsplan 2027; Miteigentumsanteile W1 300, W2 250, W3 250, W4 200 von 1.000:

| Wirtschaftsplan 2027                                                         |           W1 |           W2 |           W3 |           W4 |         Summe |
| ---------------------------------------------------------------------------- | -----------: | -----------: | -----------: | -----------: | ------------: |
| Betriebskosten nach MEA (Versicherung 2.400, Hausmeister 3.600, Strom 1.200) |     2.160,00 |     1.800,00 |     1.800,00 |     1.440,00 |      7.200,00 |
| Verwaltervergütung je Einheit (4 × 12 × 25,00)                               |       300,00 |       300,00 |       300,00 |       300,00 |      1.200,00 |
| Rücklagenzuführung nach MEA                                                  |     1.080,00 |       900,00 |       900,00 |       720,00 |      3.600,00 |
| **Jahr**                                                                     | **3.540,00** | **3.000,00** | **3.000,00** | **2.460,00** | **12.000,00** |
| **Hausgeld je Monat**                                                        |   **295,00** |   **250,00** |   **250,00** |   **205,00** |      1.000,00 |

<!-- phase-6 reference example -->

## Den Wirtschaftsplan aktivieren {#activate}

Hat die Eigentümerversammlung den Wirtschaftsplan beschlossen, **aktivieren** Sie ihn mit **Hausgeld ab (Monat)**, Datum und Referenz des Beschlusses und, falls beschlossen, **Fortgeltung bis zum nächsten Beschluss**. Ab dann wird das Hausgeld jeden Monat gefordert, fällig am dritten Werktag.

- Ein neuer Wirtschaftsplan löst den bisherigen ab seinem Aktivierungsmonat ab; bereits entstandene Forderungen bleiben unverändert.
- Ohne neuen Wirtschaftsplan und ohne Fortgeltung wird ab Januar kein Hausgeld gefordert; eine Aufgabe erinnert Sie im Dezember. Die Aufgabe ist am 31. Dezember fällig und erledigt sich selbst, sobald der nächste Wirtschaftsplan aktiviert ist; ein Entwurf genügt nicht. <!-- decision 105, requirement 215 -->

<!-- decision 105 -->

## Einheitenkonten {#accounts}

Jede Einheit hat je Eigentümerzeitraum ein Konto mit einer Referenz wie W-000001. Es funktioniert wie das Mieterkonto: Forderungen (Hausgeld, Sonderumlagen, Abrechnungsspitzen), Zahlungen, Saldo. Zahlungseingänge werden anhand dieser Referenz oder der IBAN des Eigentümers zugeordnet; Rückstände werden wie Mieten gemahnt.

![Einheitenkonto](weg-house-money-account.png)

<!-- decision 106, ADR-020 -->

## Eigentümerwechsel {#owner-change}

Wird eine Einheit verkauft, erfassen Sie den Verkauf mit **Verkauf erfassen** (siehe [Eigentümerwechsel](ownership.md#owner-change)): Das ändert die Eigentumsverhältnisse und teilt das Konto zum Übergang von Nutzen und Lasten. Ohne erfassten Verkauf verwenden Sie **Eigentümerwechsel** mit dem **Übergabetag**. Das Konto des bisherigen Eigentümers endet, ein neues beginnt für den neuen; Forderungen nach dem Tag gehen an den neuen Eigentümer, Rückstände bleiben beim bisherigen. Die Forderung des Wechselmonats bleibt bei dem Eigentümer, der am Fälligkeitstag Eigentümer ist.

## Sonderumlagen {#levy}

**Sonderumlage fordern**: Zweck, Betrag, Schlüssel, Fälligkeit und Beschluss. Der Betrag wird nach dem Schlüssel verteilt und von den aktuellen Eigentümern der Einheiten gefordert.

<!-- decision 107 -->

## Rücklagen {#reserves}

Unter **Rücklagen** erfassen Sie jede Rücklage mit Anfangsbestand und Stichtag. Zuführungen kommen aus dem Wirtschaftsplan; Entnahmen sind Rechnungen, die per Beschluss aus der Rücklage bezahlt werden (**Aus Rücklage bezahlt** bei der Rechnung).

<!-- decision 109 -->

## Gut zu wissen {#good-to-know}

- Hausgeld je Monat = Jahresanteil der Einheit ÷ 12, auf den Cent gerundet; Rundungsdifferenzen des Jahres bleiben bei der Gemeinschaft und erscheinen in der Jahresabrechnung.
- Eine Einheit ohne Eigentümer oder ohne Miteigentumsanteil verhindert die Aktivierung; die Seite der Gemeinschaft nennt sie.
- Weitere Forderungen auf einem Einheitenkonto (zum Beispiel eine Korrektur) erfassen Sie mit **Weitere Forderung**.

<!-- requirement 029 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

§ 28 Abs. 1 WEG: Die Eigentümer beschließen die Vorschüsse (Hausgeld) auf Grundlage eines Wirtschaftsplans. § 19 Abs. 2 Nr. 4 WEG: eine angemessene Erhaltungsrücklage. Diese Hilfe ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [WEG-Gemeinschaft](weg-community.md)
- [Jahresabrechnung](weg-annual-statement.md)
- [Offene Posten und Mahnwesen](dunning.md)
