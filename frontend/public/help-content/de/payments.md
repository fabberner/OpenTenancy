# Zahlungen und Bankkonten

Eingehende Mieten werden aus Ihren Kontoauszügen importiert und den offenen Sollstellungen der Mietverträge zugeordnet – meist automatisch, sodass Sie nur die Ausnahmen bearbeiten. Barzahlungen und andere Zahlungen erfassen Sie von Hand.

Die Buchhaltung hat vier Bereiche als Reiter oben auf jeder ihrer Seiten; darunter stehen die Seiten des Bereichs: **Einnahmen** (Zahlungen, Lastschriften, Offene Posten und Mahnwesen, Kautionen), **Ausgaben** (Rechnungen, Kredite), **Abrechnungen** (Nebenkostenabrechnungen, Eigentümerabrechnungen, Eigentümerberichte) und **Steuern und Export** (Steuerübersicht, DATEV-Export). <!-- decision 565 -->

<!-- requirement 134 -->

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer** und **Buchhaltung** importieren Kontoauszüge, erfassen Zahlungen und ordnen sie zu.
- Die eigenen **Bankkonten** ändern **Administratoren** und **Buchhaltung**.
- Alle anderen sehen die Zahlungen. **Nur lesen** sieht von einer IBAN die letzten vier Zeichen.

<!-- decisions 19, 71; requirement 022 -->

## Bankkonten {#bank-accounts}

Öffnen Sie **Buchhaltung** und den Reiter **Bankkonten**.

![Bankkonten](payments-accounts.png)

1. Klicken Sie auf **Bankkonto hinzufügen** und geben Sie eine **Bezeichnung** (zum Beispiel „Mietkonto Lindenhof“) und die IBAN ein.
2. Wählen Sie, für welche Liegenschaften das Konto **Verwendet für Liegenschaften** ist. Zahlungen auf dem Konto lassen sich dann nur Mietverträgen und Einheitenkonten dieser Liegenschaften zuordnen, seine Importe ordnen nur deren Verträge zu, und Mahnschreiben nennen dieses Konto für die Zahlung. Ein Konto ohne Liegenschaften gilt für alle.
3. Exportiert Ihre Bank statt (oder neben) CAMT auch CSV, kreuzen Sie **Bank exportiert auch CSV** an und beschreiben die Datei: Trennzeichen, Zeichensatz, Datumsformat, Dezimaltrennzeichen und die Spaltenüberschriften. Für Sparkassen füllt **Sparkassen-Format (CSV-CAMT) übernehmen** alles aus. **Mit Datei testen** zeigt die ersten Zeilen so, wie sie importiert würden: Wählen Sie eine CSV-Datei der Bank, und die Tabelle unter der Zuordnung zeigt Datum, Betrag, Absender oder Empfänger, IBAN und Verwendungszweck der ersten fünf Umsätze. Spaltenüberschriften, die in der Datei fehlen, werden zusammen mit den Überschriften der Datei genannt, sodass Sie die richtige übernehmen können; ein Datum oder Betrag, der sich nicht lesen lässt, ist in seiner Zeile markiert. Nach einer Änderung der Zuordnung klicken Sie auf **Erneut testen**. Dabei wird nichts importiert, und die Datei wird nicht aufbewahrt.

![Test der CSV-Zuordnung](payments-csv-mapping.png)

<!-- decisions 26, 27, 339; requirement 115; requirement 214 -->

## Kontoauszüge importieren {#import}

1. Laden Sie den Kontoauszug in Ihrem Online-Banking als **CAMT.053** (XML oder ZIP) oder als CSV herunter.
2. Klicken Sie auf der Seite der Zahlungen auf **Kontoauszug importieren**, wählen Sie das **Bankkonto**, klicken Sie auf **Datei wählen** und dann auf **Importieren**. Haben Sie oben auf der Seite zuerst mit dem Filter **Liegenschaft** eine Liegenschaft gewählt, stehen nur ihre Konten und die Konten für alle Liegenschaften zur Wahl. Bei allen Liegenschaften sind die Konten nach Liegenschaft gruppiert; ein Konto für mehrere Liegenschaften steht unter jeder von ihnen, die Konten ohne Liegenschaft stehen in der letzten Gruppe **Für alle Liegenschaften**.

![Import von Kontoauszügen](payments-import.png)

Das Ergebnis nennt, wie viele Umsätze gelesen, automatisch zugeordnet, zu prüfen und bereits importiert waren. Alle Umsätze werden importiert – eingehende und ausgehende –, aber nur eingehende Zahlungen werden Mietverträgen zugeordnet.

- Dieselbe Datei lässt sich nicht zweimal importieren; Umsätze, die schon aus einer anderen Datei importiert wurden, werden übersprungen.
- Die Datei selbst wird nicht gespeichert, nur die Umsätze.

<!-- decision 27, requirement 008 -->

## Wie Zahlungen ihren Mietvertrag finden {#matching}

Die Anwendung sucht den Mietvertrag in dieser Reihenfolge:

1. Der Verwendungszweck enthält den **Verwendungszweck** eines Mietvertrags (zum Beispiel M-000123).
2. Die IBAN des Absenders gehört genau einem Mieter eines aktiven Mietvertrags.
3. Name des Absenders und Betrag passen zu genau einem Mietvertrag.

Automatisch zugeordnet wird eine Zahlung nur, wenn der Mietvertrag eindeutig ist **und** der Betrag dem offenen Betrag oder der aktuellen Monatsmiete entspricht. Alles andere wird ein Vorschlag unter **Zu prüfen**.

<!-- decision 29 -->

## Zahlungen prüfen {#check}

Der Reiter **Zu prüfen** listet die eingehenden Zahlungen, die noch nicht zugeordnet sind. Wählen Sie oben auf der Seite mit dem Filter **Liegenschaft** eine Liegenschaft, um nur ihre Zahlungen zu sehen: die ihren Verträgen zugeordneten und die offenen auf ihren Konten (und auf Konten für alle Liegenschaften).

![Zu prüfende Zahlungen](payments-check.png)

- **Zuordnen** öffnet die Vorschläge (mit Grund: Verwendungszweck, IBAN des Mieters oder Name und Betrag). Wählen Sie einen Vorschlag oder suchen Sie den Mietvertrag und klicken Sie auf **Zuordnen und verrechnen**.
- **Keine Mietzahlung** nimmt eine Zahlung aus der Liste, zum Beispiel eine Erstattung des Energieversorgers. **Wieder prüfen** holt sie zurück.
- **Alle Zahlungen** lassen sich durchsuchen (Absender, IBAN, Verwendungszweck), nach Status, Richtung, Bankkonto und Buchungszeitraum filtern und nach Buchungstag, Absender oder Betrag sortieren.
- Unter **Alle Zahlungen** lässt sich eine Zuordnung aufheben; die Zahlung und die damit bezahlten Sollstellungen werden wieder offen.

**Exportieren** speichert die Liste mit Suche, Filtern und Sortierung als Excel oder CSV; siehe [Exportieren](reports.md#export).

## Zahlung aufteilen {#split}

Manchmal bezahlt eine Überweisung mehrere Mietverträge: Ein Mieter zahlt Wohnung und Garage auf einmal, ein Jobcenter überweist die Miete mehrerer Mieter, ein Eigentümer zahlt das Hausgeld zweier Wohnungen. Teilen Sie eine solche Zahlung auf, damit jeder Mietvertrag oder jedes Hausgeldkonto seinen Teil erhält.

1. Klicken Sie im Reiter **Zu prüfen** bei der Zahlung auf **Zuordnen**.
2. Klicken Sie auf **Auf mehrere Mietverträge aufteilen**. Zwei Zeilen erscheinen; **Teil hinzufügen** ergänzt weitere (bis zu 10).
3. Wählen Sie in jeder Zeile den Mietvertrag oder das Hausgeldkonto – die Vorschläge werden angeboten, oder Sie tippen, um die Mietverträge zu suchen – und geben Sie den Betrag ein. **Noch aufzuteilen** zeigt laufend, was übrig ist.
4. Steht **Noch aufzuteilen** auf 0,00 €, klicken Sie auf **Aufteilen und verrechnen**.

![Zahlung aufteilen](payments-split.png)

Die Teile müssen zusammen genau den Betrag der Zahlung ergeben. Unter **Alle Zahlungen** hat die Zahlung danach den Status **Aufgeteilt** und zeigt ihre Teile darunter; die Mieterkonten zeigen jeden Teil als Zahlung mit dem Hinweis „Teil einer Zahlung über …“. Eine Aufteilung lässt sich nicht ändern: Öffnen Sie unter **Alle Zahlungen** das Menü „⋮“ der Zahlung, wählen Sie **Aufteilung aufheben** und teilen Sie sie neu auf. Das Aufheben entfernt die Teile und ihre Verrechnungen; die Zahlung ist wieder offen.

Beispiel: Ein Mieter mit Wohnung (offen: Nettokaltmiete 750,00 € und Vorauszahlung 200,00 €) und Garage (offen: 60,00 €) überweist 1.010,00 €. Aufgeteilt in 950,00 € für die Wohnung und 60,00 € für die Garage sind beide Mietverträge vollständig bezahlt. Aufgeteilt in 900,00 € / 110,00 € sind bei der Wohnung die Nettokaltmiete 750,00 € und 150,00 € der Vorauszahlung bezahlt (50,00 € bleiben offen), bei der Garage die 60,00 €, und 50,00 € werden ihr Guthaben.

Gut zu wissen:

- Jeder Teil bezahlt seinen Mietvertrag in der gesetzlichen Reihenfolge wie eine zugeordnete Zahlung (siehe [Reihenfolge der Verrechnung](payments.md#allocation-order)); ein Teil über dem offenen Betrag wird Guthaben dieses Mietvertrags.
- Die Bank sieht eine Buchung: Der Kontostand steigt einmal um den ganzen Betrag, und ein zweiter Import desselben Auszugs erkennt sie wieder. Eigentümerabrechnungen, Steuerübersicht, Auswertungen und DATEV-Export sehen die Teile.
- Jeder Mietvertrag und jedes Hausgeldkonto muss zu den Liegenschaften gehören, für die das Konto verwendet wird – wie bei einer einzelnen Zuordnung.
- Nur offene eingehende Zahlungen lassen sich aufteilen. Um eine zugeordnete Zahlung aufzuteilen, heben Sie zuerst ihre Zuordnung auf.

<!-- requirement 214, decisions 605, 606 -->

## Reihenfolge der Verrechnung {#allocation-order}

Ist eine Zahlung einem Mietvertrag zugeordnet, bezahlt sie die offenen Sollstellungen in der gesetzlichen Reihenfolge – sofern der Mieter nichts anderes bestimmt hat:

1. offene Mahngebühren,
2. dann die älteste fällige Sollstellung zuerst,
3. bei gleicher Fälligkeit: Nettokaltmiete, weitere Mietpositionen, Kaution, Sonstiges.

Beispiel: Offen sind Februar und März, jeweils Nettokaltmiete 750,00 € und Vorauszahlung 200,00 €. Der Mieter zahlt 1.200,00 €:

| Sollstellung           | Bezahlt | Noch offen |
| ---------------------- | ------: | ---------: |
| Februar Nettokaltmiete |  750,00 |       0,00 |
| Februar Vorauszahlung  |  200,00 |       0,00 |
| März Nettokaltmiete    |  250,00 |     500,00 |
| März Vorauszahlung     |    0,00 |     200,00 |

Wäre zusätzlich eine Mahngebühr von 2,50 € offen, würde sie zuerst bezahlt, und die März-Nettokaltmiete bekäme 247,50 €.

<!-- decision 28; §§ 366, 367 BGB -->

## Überzahlungen und Guthaben {#credit}

Was von einer zugeordneten Zahlung nach allen offenen Sollstellungen übrig bleibt, wird **Guthaben** des Mietvertrags. Es bezahlt die nächsten Sollstellungen automatisch, sobald sie entstehen – nach einer Änderung des Mietvertrags und jede Nacht. Das Mieterkonto zeigt das Guthaben.

<!-- decision 29 -->

## Zahlungen von Hand erfassen {#manual}

Auf der Seite des Mietvertrags erfasst **Zahlung erfassen** im Abschnitt **Mieterkonto** eine Barzahlung oder eine Überweisung auf ein Konto, das Sie nicht importieren. Der Betrag bezahlt die ältesten offenen Sollstellungen; ein Rest wird Guthaben. **Bankkonto** bietet die Konten der Liegenschaft des Vertrags an (das einzige ist vorausgewählt); wählen Sie **Keines (z. B. bar)** für Bargeld.

## Ausgehende Zahlungen {#outgoing}

Ausgehende Umsätze (von Ihnen bezahlte Rechnungen) werden ebenfalls importiert und als **Ausgang** gekennzeichnet. Sie werden keinem Mietvertrag zugeordnet; Sie verknüpfen sie mit den Rechnungen der Nebenkosten, Auszahlungen an Eigentümer mit der Eigentümerabrechnung.

<!-- decisions 49, 77 -->

## Einnahmen und Ausgaben {#direction}

Alle Tabellen mit Beträgen zeigen auf einen Blick, in welche Richtung das Geld fließt:

- **Einnahmen** – ein Zahlungseingang, ein Guthaben oder eine Erstattung an Sie – haben ein Pluszeichen, einen Pfeil nach innen und grüne Schrift: „+ 800,00 €“.
- **Ausgaben** – eine von Ihnen geleistete Zahlung, eine Rechnung, eine Belastung auf dem Konto eines Mieters – haben ein Minuszeichen, einen Pfeil nach außen und rote Schrift: „− 350,00 €“.
- Beträge ohne Richtung (eine Miete, ein Wirtschaftsplan, ein Kostenrahmen) sehen aus wie bisher.

Vorzeichen und Pfeil tragen die Bedeutung, sie ist also auch ohne Farben klar; Screenreader lesen „Einnahme“ oder „Ausgabe“ vor. Im Mietkonto sind die Sollstellungen „−“ und die Zahlungen „+“; der Saldo „− 5,00 €“ bedeutet, dass 5,00 € noch offen sind, „+“ steht für ein Guthaben. Exporte (CSV, Excel, DATEV) behalten einfache Zahlen mit Vorzeichen.

![Zahlungen mit Einnahmen und Ausgaben](payments-list.png)

<!-- requirement 122, decision 360 -->

## Gut zu wissen {#good-to-know}

- **Lastschrift:** Einzüge aus einem [Lastschriftlauf](direct-debit.md) werden über ihre Ende-zu-Ende-Referenz zugeordnet; eine Rücklastschrift erhält den Status **Rücklastschrift** und macht die Beträge wieder offen. Siehe [Einzüge und Rücklastschriften](direct-debit.md#returns).
- **Falsche Liegenschaft:** Eine Zahlung auf einem Konto, das für andere Liegenschaften verwendet wird, lässt sich diesem Vertrag nicht zuordnen – die Meldung sagt es. Ergänzen Sie die Liegenschaft beim Konto oder ordnen Sie die Zahlung einem Vertrag der Liegenschaften des Kontos zu. Wofür ein Konto verwendet wird, zeigt auch die Seite der Liegenschaft unter **Bankkonten**.
- Bitten Sie Ihre Mieter, bei jeder Überweisung den Verwendungszweck ihres Mietvertrags anzugeben – das ist der sicherste Weg zur automatischen Zuordnung.
- Hausgeld von Wohnungseigentümern wird genauso zugeordnet und gemahnt, auf dem Hausgeldkonto der Einheit.
- Ein Import löscht nie Zahlungen; eine manuell erfasste Zahlung kann mit ihrer Verrechnung gelöscht werden.
- Eine [Kautionsabrechnung](leases.md#deposit-settlement) begleicht offene Posten aus der Kaution: Sie erscheint als Zahlung der Herkunft **Kaution** auf dem Mieterkonto.

<!-- decision 106, requirement 008 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

§ 366 BGB: Bestimmt der Schuldner nicht, welche Schuld eine Zahlung tilgt, legt das Gesetz die Reihenfolge fest (fällige Schulden zuerst, dann die mit geringerer Sicherheit, die lästigere, die ältere). § 367 BGB: Kosten und Zinsen werden vor der Hauptschuld getilgt. Die Anwendung setzt diese Reihenfolge wie oben beschrieben um. Diese Hilfe ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Lastschrift](direct-debit.md)
- [Touren der Seiten](getting-started.md#page-tours) – in der Hilfe unter **Touren der Seiten**: diese Seite in wenigen Schritten
- [Mieterkonto und Sollstellungen](charges.md)
- [Offene Posten und Mahnwesen](dunning.md)
