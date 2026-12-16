# Mieterkonto und Sollstellungen

Für jeden aktivierten Mietvertrag macht die Anwendung aus der monatlichen Miete Sollstellungen – eine je Mietposition und Monat –, ohne dass Sie etwas eingeben. Das **Mieterkonto** zeigt, was der Mieter schuldet, was bezahlt ist und was noch offen ist.

## Wer darf das? {#permissions}

Sollstellungen entstehen automatisch. **Administratoren**, **Objektbetreuer** und **Buchhaltung** erfassen manuelle Sollstellungen; alle anderen lesen das Konto.

<!-- decisions 19, 71 -->

## Das Mieterkonto {#account}

![Mieterkonto](charges-account.png)

Der Abschnitt **Mieterkonto** auf der Seite des Mietvertrags listet die Sollstellungen mit Fälligkeit, Position, Zeitraum, Betrag und offenem Betrag, oben die Summen **Soll (fällig)**, **Bezahlt** und **Offen** – oder ein **Guthaben**, wenn der Mieter mehr gezahlt hat.

Neben der Miete enthält das Konto die Kaution, Salden von Nebenkostenabrechnungen, Mahngebühren und manuelle Sollstellungen; bei Wohnungseigentümern auch Hausgeld, Sonderumlagen und Abrechnungsspitzen.

## Einnahmen und Ausgaben {#direction}

Das Konto (Bild oben) zeigt, in welche Richtung das Geld fließt: Die Sollstellungen sind Belastungen des Mieters mit „−“ und einem Pfeil nach außen, die Zahlungen Eingänge mit „+“ und einem Pfeil nach innen. Der Saldo **Offen** mit „− 5,00 €“ bedeutet, dass 5,00 € noch offen sind; ein **Guthaben** zeigt „+ …“.

Beispiel: Miete 800,00 €, Zahlung 800,00 € und eine Mahngebühr von 5,00 € erscheinen als „− 800,00 €“, „+ 800,00 €“ und „− 5,00 €“; der Saldo ist −800,00 + 800,00 − 5,00 = **Offen „− 5,00 €“**. Siehe [Einnahmen und Ausgaben](payments.md#direction).

<!-- requirement 122, decision 360 -->

## Wann Sollstellungen entstehen {#generation}

- Beim Aktivieren eines Mietvertrags entstehen die Sollstellungen vom Anfangsmonat bis zum aktuellen Monat.
- Jede Nacht kommen für alle laufenden Mietverträge die Sollstellungen des neuen Monats hinzu.
- Hat Ihre Organisation einen [Buchhaltungsbeginn](organization-settings.md#accounting-start), entstehen für Monate davor keine Sollstellungen.

<!-- requirement 007, decision 34 -->

## Fälligkeit {#due-date}

Die Miete ist am **dritten Werktag** des Monats fällig: Montag bis Freitag, ohne bundesweite Feiertage. Im ersten Monat eines Mietvertrags nicht vor dem Beginn.

Beispiel: Im Januar 2027 ist Freitag, der 1., Neujahr. Montag, der 4., ist der erste Werktag, Dienstag, der 5., der zweite – die Miete ist am **Mittwoch, 6. Januar 2027** fällig.

<!-- decision 23 -->

## Angebrochene Monate {#partial-months}

Beginnt oder endet ein Mietvertrag im Lauf eines Monats oder ändert sich die Miete im Monat, wird jede Position tageweise gestellt: Monatsbetrag × abgedeckte Tage ÷ Tage des Monats, auf Cent gerundet.

Beispiel: Einzug am 17. Februar 2027, Nettokaltmiete 750,00 €, Betriebskostenvorauszahlung 200,00 €. Der Februar hat 28 Tage, 12 davon sind abgedeckt:

| Position                    | Rechnung         | Sollstellung |
| --------------------------- | ---------------- | -----------: |
| Nettokaltmiete              | 750,00 × 12 ÷ 28 |       321,43 |
| Betriebskostenvorauszahlung | 200,00 × 12 ÷ 28 |        85,71 |
| **Summe**                   |                  |   **407,14** |

<!-- decision 24 -->

## Korrekturen {#corrections}

Sollstellungen werden nachträglich nie geändert. Ändern Sie Miete oder Zeitraum eines Mietvertrags für bereits gestellte Monate, fügt die Anwendung eine **Korrektur** über die Differenz hinzu, fällig am Tag der Änderung.

- Die Miete für März 2027 (750,00 €) wird rückwirkend ab 1. März auf 780,00 € erhöht: Korrektur **+30,00 €**.
- Der Mietvertrag wird rückwirkend zum 15. März beendet: Für März sind nur 750,00 × 15 ÷ 31 = 362,90 geschuldet; Korrektur **−387,10 €**.

<!-- decision 25 -->

## Manuelle Sollstellungen {#manual}

**Sollstellung erfassen** trägt einen einzelnen Betrag ein, zum Beispiel einen ersetzten Schlüssel oder Rückstände aus der Zeit vor dem Buchhaltungsbeginn: Bezeichnung, Betrag, Fälligkeit und auf Wunsch ein Zeitraum. Manuelle Sollstellungen können geändert oder gelöscht werden, solange ihnen keine Zahlung zugeordnet ist.

## Gut zu wissen {#good-to-know}

- Automatische Sollstellungen lassen sich nicht ändern oder löschen; ändern Sie stattdessen den Mietvertrag, die Korrektur folgt.
- Entwürfe haben keine Sollstellungen.
- Zahlungen werden zuerst den ältesten offenen Sollstellungen zugeordnet; Einzelheiten stehen im Kapitel über Zahlungen.

<!-- requirement 007, decision 28 -->

## Verwandte Kapitel {#related}

- [Mietverträge](leases.md)
- [Einstellungen der Organisation](organization-settings.md#accounting-start)
