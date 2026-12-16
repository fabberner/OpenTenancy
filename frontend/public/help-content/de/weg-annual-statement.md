# Jahresabrechnung

Nach Ende des Jahres rechnet die Gemeinschaft ihre tatsächlichen Kosten ab: die Jahresabrechnung mit einer Einzelabrechnung je Einheit und dem Vermögensbericht. Die Eigentümer beschließen über die Abrechnungsspitzen; danach fordert die Anwendung sie auf den Einheitenkonten.

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer** und **Sachbearbeiter** erstellen und berechnen Jahresabrechnungen.
- Abschließen nach dem Beschluss und Fordern der Abrechnungsspitzen: **Administratoren**, **Objektbetreuer** und **Buchhaltung**.

<!-- decision 71 -->

## Die Abrechnung erstellen {#prepare}

Auf der Seite der Gemeinschaft **Jahresabrechnungen** › **Abrechnung erstellen** für ein Jahr. Die Abrechnung zeigt:

- **Gesamtabrechnung:** die Ausgaben des Jahres von den Gemeinschaftskonten nach Kostenart und Rücklage, die Verwaltervergütung und die Rücklagenzuführungen; Heizung nach Heizkostenverordnung.
- **Einzelabrechnungen:** je Einheit die verteilten Kosten, das geschuldete Hausgeld (**Hausgeld-Soll**), das gezahlte Hausgeld (zur Information) und die **Abrechnungsspitze**.
- **Vermögensbericht:** Rücklagen, Kontostände zum 31. Dezember, offene Forderungen und offene Verbindlichkeiten.
- **Prüfung:** Hinweise wie Rechnungen, die von einem Konto außerhalb der Gemeinschaft bezahlt wurden, ein geänderter Schlüssel oder ein fehlender Wirtschaftsplan. Fehler verhindern den Abschluss.

![Jahresabrechnung](weg-annual-statement-page.png)

**Neu berechnen** nach Korrekturen. **Gesamtabrechnung (PDF)** und **Einzelabrechnung (PDF)** erstellen die Unterlagen für die Eigentümerversammlung.

<!-- decision 108, requirement 030 -->

## So wird gerechnet {#calculation}

- **Zu- und Abfluss:** was die Gemeinschaftskonten im Kalenderjahr bezahlt haben.
- **Verteilung:** jede Kostenart nach dem im Jahr gültigen Schlüssel der Gemeinschaft, je Einheit auf den Cent gerundet; die Rundungsdifferenz geht an die Einheit mit der größten Grundlage.
- **Abrechnungsspitze** = verteilte Kosten (einschließlich geschuldeter Rücklagenzuführung) − Hausgeld-Soll. Positiv: Nachzahlung; negativ: Guthaben.
- **Nicht gezahltes Hausgeld** gehört nicht zur Abrechnungsspitze: Es bleibt offene Forderung des Einheitenkontos und erscheint im Vermögensbericht.

**Beispiel** – WEG „Ahornweg 5“, 2027 (Wirtschaftsplan siehe [Wirtschaftsplan und Hausgeld](weg-house-money.md#budget)): tatsächliche Betriebskosten 7.800,00 (Versicherung 2.400, Hausmeister 4.000, Strom 1.400), Verwaltervergütung 1.200,00, Rücklagenzuführung 3.600,00; W4 hat nur elf Monate gezahlt.

| Einzelabrechnungen      |         W1 |         W2 |         W3 |         W4 |      Summe |
| ----------------------- | ---------: | ---------: | ---------: | ---------: | ---------: |
| Betriebskosten nach MEA |   2.340,00 |   1.950,00 |   1.950,00 |   1.560,00 |   7.800,00 |
| Verwaltervergütung      |     300,00 |     300,00 |     300,00 |     300,00 |   1.200,00 |
| Rücklagenzuführung      |   1.080,00 |     900,00 |     900,00 |     720,00 |   3.600,00 |
| Verteilt                |   3.720,00 |   3.150,00 |   3.150,00 |   2.580,00 |  12.600,00 |
| Hausgeld-Soll           |   3.540,00 |   3.000,00 |   3.000,00 |   2.460,00 |  12.000,00 |
| **Abrechnungsspitze**   | **180,00** | **150,00** | **150,00** | **120,00** | **600,00** |

Die nicht gezahlten 205,00 € von W4 bleiben offene Vorschussforderung und erscheinen im Vermögensbericht als Forderung, nicht in der Abrechnungsspitze. **Rücklage:** 20.000,00 am 1. Januar + 3.600,00 geschuldete Zuführung − 5.000,00 Dachreparatur (per Beschluss) = **18.600,00** am 31. Dezember; der Rückstand von W4 wird nicht von der Rücklage abgezogen.

<!-- decisions 108, 109; phase-6 reference example -->

## Nach dem Beschluss abschließen {#finalize}

Hat die Eigentümerversammlung die Abrechnungsspitzen beschlossen, klicken Sie auf **Nach Beschluss abschließen**, wählen das Datum **Abrechnungsspitzen fällig am** (Standard: 30 Tage nach dem Beschluss) und dann **Abschließen und fordern**. Die Abrechnungsspitzen werden zu Forderungen auf den Einheitenkonten – Guthaben als negative Forderungen. Eine abgeschlossene Abrechnung lässt sich nicht ändern; eine Korrektur ist eine neue Fassung nach einem neuen Beschluss.

## Eigentümerwechsel im Jahr {#owner-change}

Die Abrechnung einer Einheit geht an den Eigentümer zur Zeit des Beschlusses; er schuldet die Abrechnungsspitze. Hausgeld-Soll eines früheren Eigentümers im Jahr zählt als Hausgeld-Soll der Einheit und wird mit dem früheren Eigentümer zur Information angezeigt.

<!-- decision 110 -->

## Gut zu wissen {#good-to-know}

- Die Einzelabrechnung zeigt je Kostenart „davon umlagefähig“ und die Arbeitskosten für haushaltsnahe Dienstleistungen (§ 35a EStG), damit vermietende Eigentümer sie für ihre Nebenkostenabrechnung verwenden können.
- Die Grundsteuer gehört nicht in eine WEG-Abrechnung; jeder Eigentümer zahlt sie selbst.
- Ein im Jahr geänderter Schlüssel wird am Änderungstag tageweise aufgeteilt; die Prüfung weist darauf hin.

<!-- requirement 030 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

§ 28 Abs. 2 WEG: Die Eigentümer beschließen über die Einforderung von Nachschüssen (Abrechnungsspitzen) und die Anpassung der Vorschüsse. § 28 Abs. 4 WEG: der Vermögensbericht nach Ablauf des Jahres. Diese Hilfe ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Wirtschaftsplan und Hausgeld](weg-house-money.md)
- [Versammlungen und Beschlüsse](weg-meetings.md)
- [Heizkosten](heating-costs.md)
