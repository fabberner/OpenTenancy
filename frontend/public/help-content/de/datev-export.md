# DATEV-Export

Der DATEV-Export übergibt die Buchhaltung an Ihre Steuerberatung: Mietforderungen, Zahlungen, Rechnungen und Auszahlungen als DATEV-Buchungsstapel mit den Stammdaten der Debitoren und Kreditoren.

## Wer darf das? {#permissions}

**Administratoren** und **Buchhaltung** richten DATEV-Mandanten und Konten ein und exportieren.

<!-- decision 71, requirement 022 -->

## Einrichten {#setup}

**Buchhaltung** › **Steuern und Export** › **DATEV-Export**:

1. Reiter **DATEV-Mandanten:** **Neuer DATEV-Mandant** mit Beraternummer, Mandantennummer, Kontenrahmen (SKR 03 oder SKR 04), Sachkontenlänge, Beginn des Wirtschaftsjahres, ersten Debitoren- und Kreditorennummern und den Liegenschaften des Mandanten. Standardmäßig umfasst ein Mandant alle Liegenschaften; bei einem Mandanten je Eigentümer(gruppe) wählen Sie dessen Liegenschaften.
2. Reiter **Konten:** Ordnen Sie die Konten gemeinsam mit Ihrer Steuerberatung zu – ein Erlöskonto je Mietposition und Forderungsart, ein Aufwandskonto je Kostenart, ein Finanzkonto je Bankkonto, Verrechnungskonten und das Konto für Kautionsverbindlichkeiten. Die Anwendung liefert keine Standardkonten mit.

<!-- decisions 80, 82 -->

## Exportieren {#export}

1. Reiter **Export:** Wählen Sie den Mandanten und die Monate (innerhalb eines Wirtschaftsjahres) und klicken Sie auf **Vorschau**: Anzahl der Buchungen, Summe, neue Personenkonten und Hinweise – zum Beispiel fehlende Konten.
2. **ZIP exportieren** lädt den Buchungsstapel und die Stammdaten der Debitoren und Kreditoren herunter. Der Export steht danach unter **Exporte**.

![DATEV-Export](datev-export-page.png)

Ein erster Testimport durch Ihre Steuerberatung bestätigt die Kontenzuordnung.

## Was gebucht wird {#postings}

| Vorgang                                | Soll                         | Haben                    | Datum          |
| -------------------------------------- | ---------------------------- | ------------------------ | -------------- |
| Mietposition, Abrechnungssaldo, Gebühr | Debitor des Mietvertrags     | Erlöskonto               | Fälligkeit     |
| Kaution                                | Debitor des Mietvertrags     | Kautionsverbindlichkeit  | Fälligkeit     |
| Zahlung, einem Mietvertrag zugeordnet  | Finanzkonto                  | Debitor                  | Buchungstag    |
| Zahlung ohne Zuordnung                 | Finanzkonto                  | Verrechnungskonto        | Buchungstag    |
| Rechnung                               | Aufwandskonto der Kostenart  | Kreditor des Lieferanten | Rechnungsdatum |
| Zahlung einer Rechnung                 | Kreditor                     | Finanzkonto              | Buchungstag    |
| Auszahlung an Eigentümer               | Verrechnungskonto Eigentümer | Finanzkonto              | Buchungstag    |

Jeder Mietvertrag bekommt eine Debitorennummer, jeder Lieferant eine Kreditorennummer; sie bleiben für spätere Exporte erhalten. Buchungstexte enthalten nur Referenzen (Mietvertragsnummer, Rechnungsnummer); Namen stehen nur in der Stammdatendatei.

<!-- decision 82, requirement 024 -->

## Gut zu wissen {#good-to-know}

- Ein Zeitraum lässt sich erneut exportieren; die Vorschau warnt „bereits exportiert“ und listet die seitdem entstandenen Buchungen. Festgeschrieben wird in DATEV.
- Buchungen tragen keinen Steuerschlüssel. Gewerbemietverträge mit Umsatzsteuer werden noch nicht unterstützt und als Hinweis aufgeführt.

<!-- decisions 81, 83 -->

## Verwandte Kapitel {#related}

- [Zahlungen und Bankkonten](payments.md)
- [Rechnungen](bills.md)
- [Eigentümerabrechnungen](owner-statements.md)
