# Eigentümerabrechnungen

Hausverwaltungen rechnen gegenüber den Eigentümern ab, was sie für sie eingenommen und ausgegeben haben. Die Eigentümerabrechnung zeigt je Eigentümer die Einnahmen und Ausgaben eines Zeitraums, die Verwaltergebühr, die Auszahlungen und den Saldo – mit einem Eigentümerbericht als Anlage.

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer**, **Sachbearbeiter** und **Buchhaltung** legen Eigentümerabrechnungen an und berechnen sie.
- Abschließen und Versenden sind Freigaben: **Administratoren**, **Objektbetreuer** und **Buchhaltung**.
- Verwaltergebühren und Auszahlungen pflegen **Administratoren**, **Objektbetreuer** und **Buchhaltung**.

<!-- decision 71, requirement 022 -->

## Eine Liegenschaft vorbereiten {#setup}

Auf der Seite der Liegenschaft, Abschnitt **Eigentümerabrechnung**:

- **Verwaltergebühr:** die Nettogebühr je Einheitenart und Monat, gültig ab einem Datum. In der Abrechnung kommen 19 % Umsatzsteuer hinzu.
- **Auszahlungen an Eigentümer:** Ordnen Sie eine importierte Ausgangszahlung mit **Als Auszahlung zuordnen** einem Eigentümer zu; die Anwendung schlägt Zahlungen anhand der IBAN des Eigentümers vor. Zur Auswahl stehen offene Ausgänge von den Konten der Liegenschaft, von Konten ohne Liegenschaft und ohne Konto erfasste; gibt es keine, sagt ein Hinweis, wo Sie die Überweisung erfassen. <!-- requirement 149 -->

Die Eigentümer selbst erfassen Sie im Abschnitt **Eigentümer** (siehe [Eigentümer](ownership.md)).

<!-- decisions 77, 78 -->

## Eine Abrechnung anlegen {#create}

1. **Buchhaltung** › **Abrechnungen** › **Eigentümerabrechnungen** › **Neue Eigentümerabrechnung**.
2. Wählen Sie die Liegenschaft und den Zeitraum – **Monat**, **Quartal** oder **Jahr** und dessen ersten Monat – und klicken Sie auf **Anlegen und berechnen**.
3. Die Abrechnung zeigt je Eigentümer Saldovortrag, Einnahmen, Ausgaben, Verwaltergebühr mit Umsatzsteuer, Korrekturen früherer Zeiträume, Auszahlungen und den sich ergebenden Saldo. Die Hinweise nennen, was zu prüfen ist:
   - **Nicht zugeordnete Zahlungen:** jede offene Zahlung des Zeitraums auf einem Bankkonto der Liegenschaft, eingehend oder ausgehend, zum Beispiel „Zahlung über 450,00 € vom 15.02.2027 ist nicht zugeordnet – sie fehlt in der Abrechnung.“ **Zahlungen öffnen** führt zur Liste aller Zahlungen, gefiltert nach Status, Liegenschaft und Zeitraum – ordnen Sie die Zahlung dem Mietvertrag zu, verknüpfen Sie sie mit einer Rechnung oder erfassen Sie sie als Auszahlung.
   - **Unbezahlte Rechnungen:** jede erfasste Rechnung der Liegenschaft ohne Zahlungsdatum mit Rechnungsdatum bis zum Ende des Zeitraums, auch ältere, zum Beispiel „Rechnung vom 20.03.2027 über 238,00 € ist nicht bezahlt – sie fehlt in der Abrechnung.“ **Rechnungen öffnen** führt zu den Rechnungen der Liegenschaft – erfassen Sie die Zahlung, sobald sie erfolgt ist.
   - Je Art werden höchstens 20 Zeilen aufgeführt, danach eine Zeile mit der Zahl der übrigen.
4. **Neu berechnen** nach Korrekturen; **Abschließen** schreibt die Zahlen fest. Die Hinweise ändern die Zahlen nicht und verhindern das Abschließen nicht.

Die Liste **Eigentümerabrechnungen** lässt sich nach Liegenschaft durchsuchen, nach Liegenschaft, Jahr und Status filtern und nach Liegenschaft, Zeitraum oder Status sortieren.

![Eigentümerabrechnung](owner-statements-page.png)

## So wird gerechnet {#calculation}

- **Zu- und Abfluss:** Einnahmen sind, was im Zeitraum eingegangen ist (Zahlungen, die Sollstellungen der Mietverträge der Liegenschaft zugeordnet sind), Ausgaben die im Zeitraum bezahlten Rechnungen.
- **Kautionen** sind Treuhandgeld und keine Einnahmen.
- **Wer was bekommt:** Einnahmen und Rechnungen einer Einheit mit eigenen Eigentümern gehen an diese; alles andere wird nach den Anteilen der Eigentümer der ganzen Liegenschaft verteilt, am Tag jeder Buchung.
- **Verwaltergebühr:** Monatsgebühr je Einheitenart × Monate; leere Einheiten zählen mit. Sie wird wie die Ausgaben verteilt.
- **Rundung:** Der Anteil jedes Eigentümers wird auf den Cent gerundet; der Rest geht an den größten Anteil, damit die Anteile genau aufgehen.
- **Saldo:** Vortrag + Anteil der Einnahmen − Anteil der Ausgaben − Anteil der Gebühr − Auszahlungen. Ein positiver Saldo steht dem Eigentümer zu, ein negativer schuldet der Eigentümer.

**Beispiel** – erstes Quartal 2027: A und B gehört die ganze Liegenschaft je zur Hälfte; C gehört die Einheit WE 03 allein; Gebühr 25,00 € netto je Wohnung und Monat.

|                                                          | Ganze Liegenschaft (A, B) |    WE 03 (C) |
| -------------------------------------------------------- | ------------------------: | -----------: |
| Einnahmen                                                |                  5.400,00 |     2.640,00 |
| Ausgaben (Versicherung, Hausmeister; Reparatur in WE 03) |                 −1.904,00 |      −297,50 |
| Verwaltergebühr inkl. 19 % Umsatzsteuer                  |                   −178,50 |       −89,25 |
| **Ergebnis**                                             |              **3.317,50** | **2.253,25** |

| Eigentümer  | Vortrag | Anteil am Ergebnis | Auszahlungen |                 Saldo |
| ----------- | ------: | -----------------: | -----------: | --------------------: |
| A (1/2)     |  120,00 |           1.658,75 |    −1.500,00 | **278,75** steht A zu |
| B (1/2)     |    0,00 |           1.658,75 |    −1.700,00 | **−41,25** schuldet B |
| C (Einheit) |    0,00 |           2.253,25 |    −2.200,00 |  **53,25** steht C zu |

<!-- decisions 75, 76, 78; phase-5 reference example -->

## Schreiben und Versand {#send}

**Anschreiben (PDF)** erstellt die Abrechnung je Eigentümer mit dem Eigentümerbericht als Anlage: Mieterliste, Leerstand, Rückstände, offene Tickets und Vertragsenden der nächsten sechs Monate. **Alle Anschreiben drucken** erstellt eine Datei; **Per E-Mail senden** schickt das Schreiben an den Eigentümer. Die Schreiben werden beim Kontakt des Eigentümers gespeichert und im Eigentümerportal freigegeben.

<!-- decision 79 -->

## Monatlicher Eigentümerbericht {#monthly-report}

Eigentümer, deren Einheiten oder Mietobjekte Sie vermieten, erhalten am 5. einen kurzen Bericht über den Vormonat – automatisch, ohne Freigabe. Eigentümer, die hier nur eine Wohnung in einer WEG haben, erhalten keinen.

**Buchhaltung** › **Abrechnungen** › **Eigentümerberichte** listet die Eigentümer eines Monats mit dem Stand ihres Berichts.

![Eigentümerberichte](owner-statements-monthly-reports.png)

Der Bericht enthält je Liegenschaft (oder Einheit):

- **Miete:** je Mietvertrag die im Monat fällige Miete, was bis Monatsende darauf eingegangen ist, und die Rückstände zum Monatsende – Verträge mit ihrer Nummer, ohne Mieternamen,
- **Leerstand:** die Tage ohne Mietvertrag,
- **Tickets**, die im Monat gemeldet oder erledigt wurden, mit den Kosten ihrer Rechnungen,
- **Rechnungen**, die im Monat erfasst wurden; Eigentümer eines Anteils sehen ihren Anteil,
- **Prüfungen**, die in den nächsten zwei Monaten fällig sind, **Wiedervermietung** (im Monat offene oder vermietete Inserate) und **Auszahlungen** an den Eigentümer.

So erreicht der Bericht den Eigentümer:

- Eigentümer mit Zugang zum Eigentümerportal: unter **Dokumente**, mit der üblichen Benachrichtigung,
- andere Eigentümer mit E-Mail-Adresse: per E-Mail mit dem PDF,
- Eigentümer ohne beides: Das PDF wird nur beim Kontakt abgelegt. Sie erhalten eine [Benachrichtigung](notifications.md#occasions), wie viele Berichte Sie per Post verschicken müssen. <!-- requirement 211, decision 599 -->

**Vorschau** zeigt die Zahlen eines Eigentümers mit dem heutigen Stand, auch vor dem 5.; **PDF** lädt den Bericht herunter. **Fehlende Berichte für … jetzt erstellen** erstellt die Berichte des angezeigten Monats sofort. Der Schalter **Monatsbericht** schaltet den Bericht für einen Eigentümer ab; **Berichte am 5. automatisch erstellen und versenden** schaltet den automatischen Lauf für die Organisation ab. Das PDF ist die anpassbare Vorlage **Monatlicher Eigentümerbericht** (**Einstellungen** › **Vorlagen**).

<!-- requirement 186, decisions 536–539 -->

## Gut zu wissen {#good-to-know}

- Eine abgeschlossene Abrechnung wird nie geändert. Buchungen, die später für einen abgeschlossenen Zeitraum entstehen, erscheinen in der nächsten Abrechnung als **Korrekturen früherer Zeiträume**.
- Der Endsaldo einer abgeschlossenen Abrechnung wird in die nächste vorgetragen.
- Hausgeld, das eine vermietete Eigentumswohnung an ihre WEG zahlt, ist eine Ausgabe der Eigentümerabrechnung.
- Auszahlungen überweist die Anwendung nicht; es gibt keine SEPA-Dateien.
- **Nicht zugeordnete Zahlungen** werden auf den Bankkonten gesucht, die der Liegenschaft zugeordnet sind. Eine Zahlung auf einem Konto für mehrere Liegenschaften erscheint in den Hinweisen jeder ihrer Abrechnungen; ein Konto ohne Liegenschaft wird nicht durchsucht. Bei einer Liegenschaft mit WEG werden nur Rechnungen einzelner Einheiten als unbezahlt aufgeführt – die Rechnungen der Gemeinschaft erreichen die Eigentümer über das Hausgeld.
- **Verkauf im Zeitraum:** Einnahmen und Ausgaben gehören dem Eigentümer am Buchungstag – vor dem Übergang dem Verkäufer, ab dem Übergang dem Käufer. Beispiel: Miete von 900,00 € am 3. April und 3. Mai erhalten, eine Reparatur der Einheit von 300,00 € am 20. April bezahlt, Übergang am 16. April: Der Verkäufer erhält 900,00 €, der Käufer 900,00 € − 300,00 € = 600,00 €. Siehe [Eigentümerwechsel](ownership.md#owner-change).

<!-- decisions 75, 77, 115; requirement 213 -->

## Verwandte Kapitel {#related}

- [Eigentümer](ownership.md)
- [Zahlungen und Bankkonten](payments.md#outgoing)
- [DATEV-Export](datev-export.md)
