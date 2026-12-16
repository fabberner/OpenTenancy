# Eigentümer

Hier erfassen Sie, wem eine Liegenschaft oder eine einzelne Einheit gehört, mit Anteil und Zeitraum. Hausverwaltungen brauchen das, um für mehrere Eigentümer zu verwalten – für Eigentümerabrechnungen, Briefe und das Eigentümerportal. Private Vermieter erfassen sich selbst und ihre Miteigentümer.

## Wer darf das? {#permissions}

**Administratoren**, **Objektbetreuer** und **Sachbearbeiter** erfassen, ändern und löschen Eigentümer; alle anderen sehen sie. Eigentümer einer archivierten Liegenschaft können nicht geändert werden.

<!-- decision 16, requirement 004 -->

## Einen Eigentümer erfassen {#create}

1. Legen Sie den Eigentümer zuerst als [Kontakt](contacts.md#create) an.
2. Klicken Sie auf der Seite der Liegenschaft im Abschnitt **Eigentümer** auf **Eigentümer hinzufügen**.
3. Suchen Sie den Kontakt nach Namen, wählen Sie den **Bezug** – **Ganze Liegenschaft** oder eine Einheit – und geben Sie den **Anteil** als Bruch ein, zum Beispiel 1/2. Bei einer Einheit mit mehreren Eigentümern schickt **Empfänger der Post für diese Einheit** die Briefe zur Einheit nur an diesen Eigentümer.
4. Geben Sie **Eigentümer ab** und, wenn das Eigentum geendet hat, **Eigentümer bis** ein. Klicken Sie auf **Speichern**.

![Eigentümer einer Liegenschaft](ownership-section.png)

Der Abschnitt zeigt zuerst die aktuellen Eigentümer, dann künftige und frühere (ausgegraut). Auf der Seite eines Kontakts listet der Abschnitt **Eigentum**, was dem Kontakt gehört.

## Ganze Liegenschaft oder einzelne Einheiten {#scope}

- Einem Eigentümer der **ganzen Liegenschaft** gehören alle Einheiten, zum Beispiel einem einzelnen Vermieter oder einer Erbengemeinschaft mit Anteilen.
- Eigentümern **einzelner Einheiten** gehört nur ihre Einheit, zum Beispiel einzeln verkaufte Wohnungen.
- Beides lässt sich in einer Liegenschaft mischen: Das Haus gehört A, eine Wohnung wurde an B verkauft.

<!-- decision 17 -->

## Anteile {#shares}

Anteile sind Brüche mit Zähler und Nenner (1 bis 10.000), zum Beispiel 1/2 oder 250/1.000 – nie Dezimalzahlen, damit durch Rundung nichts verloren geht. Ergeben die aktuellen Anteile der ganzen Liegenschaft oder einer Einheit nicht 1/1, zeigt der Abschnitt eine Warnung wie „Die aktuellen Anteile der ganzen Liegenschaft ergeben 1/2, nicht 1/1“. Es ist nur eine Warnung: Daten werden oft Schritt für Schritt erfasst.

<!-- decision 13 -->

## Verkauf und Eigentümerwechsel {#sale}

Erfassen Sie einen Verkauf mit **Verkauf erfassen** (siehe [Eigentümerwechsel](ownership.md#owner-change)): Der Assistent ändert die Eigentumsverhältnisse zum richtigen Tag und führt durch alles, was folgt. Korrigieren Sie ein Eigentum stattdessen von Hand, löschen Sie es nicht: Setzen Sie **Eigentümer bis** auf den letzten Tag des bisherigen Eigentümers und erfassen Sie den neuen Eigentümer ab dem Folgetag. Das alte Eigentum bleibt als früheres Eigentum erhalten, damit frühere Eigentümerabrechnungen stimmen.

## Eigentümerwechsel {#owner-change}

Wird eine Einheit, der Anteil eines Miteigentümers oder die ganze Liegenschaft verkauft, ändert der Assistent **Verkauf erfassen** die Eigentumsverhältnisse und startet den Prozess „Eigentümerwechsel“, der durch die Mieterbriefe, die Kautionen, die Eigentümerabrechnung und den Portalzugang des Käufers führt.

**Wer darf das?** **Administratoren** und **Objektbetreuer**. Die Schritte des Prozesses arbeiten Sie wie jeden [Prozess](processes.md) ab.

1. Klicken Sie auf der Seite der Liegenschaft im Reiter **Eigentümer und Abrechnung**, Abschnitt **Verkäufe** (oder auf der Seite der Einheit) auf **Verkauf erfassen**.
2. **Was wird verkauft:** Haken Sie die Eigentumsanteile der Verkäufer an – eine oder mehrere Einheiten oder einen Anteil an der ganzen Liegenschaft – und geben Sie den verkauften Anteil ein; vorgegeben ist der ganze Anteil. Auf der Seite einer Einheit sind ihre Eigentümer schon angehakt.
3. **Käufer:** Suchen Sie einen vorhandenen Kontakt oder legen Sie mit **Neuer Kontakt** einen an, und geben Sie den Teil jedes Käufers am Verkauften ein, zum Beispiel 1/2 und 1/2. Die Teile müssen zusammen 1/1 ergeben.
4. **Termine:** das Datum des **Kaufvertrags**, der **Übergang von Nutzen und Lasten** (Pflicht; darf in der Vergangenheit liegen) und, falls schon bekannt, die **Grundbucheintragung**. Bei einer vermieteten Wohnung, die zum ersten Mal nach der Aufteilung in Wohnungseigentum verkauft wird, haken Sie **Erstverkauf … (§ 577 BGB)** an.
5. **Prüfung:** Der Assistent zeigt, was sich ändert – das Eigentum des Verkäufers endet am Tag vor dem Übergang, die Käufer sind ab dem Übergang Eigentümer –, die Hausgeldkonten, die geteilt werden, die Mietverträge der verkauften Einheiten mit ihren Kautionen, Warnungen (eine Eigentümerabrechnung über den Übergang, offenes Hausgeld des Verkäufers, laufende Prozesse, Anteile, die nicht mehr 1/1 ergeben) und die Prozessschritte, die entfallen. **Verkauf erfassen** speichert alles auf einmal und öffnet die Seite des Verkaufs.

![Verkaufsassistent](ownership-sale-wizard.png)

**Die Seite des Verkaufs** zeigt, was an wen verkauft wurde, die Termine, die Mietverträge mit ihren Kautionen und den Prozess. Dort tragen Sie die **Grundbucheintragung** ein, sobald das Grundbuchamt sie bestätigt, und schreiben die Briefe: **Vermieterwechsel schreiben** schickt den Brief „Vermieterwechsel“ (§ 566 BGB) an jeden Mietvertrag der verkauften Einheiten – in der Sprache der Mieter, abgelegt beim Mietvertrag und im Portal freigegeben –; bei einer WEG, die es verlangt, schreibt **Verwalterzustimmung schreiben** die Zustimmung nach § 12 WEG.

![Seite des Verkaufs](ownership-sale-page.png)

**Der Prozess „Eigentümerwechsel“** hat diese Schritte; die Fristen zählen ab dem Übergang, sofern nichts anderes angegeben ist:

| Schritt                                          | Frist           | Hakt sich selbst ab, wenn                                                      |
| ------------------------------------------------ | --------------- | ------------------------------------------------------------------------------ |
| Kaufvertrag liegt vor                            | +7 Tage         | ein Vertrag zur Liegenschaft hochgeladen wird                                  |
| Mieter über das Vorkaufsrecht informieren        | Kaufvertrag +7  | – (nur beim Erstverkauf nach der Aufteilung)                                   |
| Zustimmung des Verwalters (§ 12 WEG)             | Kaufvertrag +14 | der Zustimmungsbrief geschrieben wird (nur wenn die Gemeinschaft sie verlangt) |
| Datum der Grundbucheintragung erfassen           | +90             | das Datum auf der Seite des Verkaufs eingetragen wird                          |
| Mieter über den Vermieterwechsel informieren     | Grundbuch +14   | die Briefe geschrieben werden; wartet auf die Grundbucheintragung              |
| Kautionen an den Käufer übergeben                | +30             | –                                                                              |
| Eigentümerabrechnung für den Verkäufer           | +60             | –                                                                              |
| Nebenkostenabrechnungen zuordnen                 | +30             | –                                                                              |
| WEG: Hausgeld und Rückstände des Verkäufers      | +30             | – (nur bei einer WEG)                                                          |
| Käufer ins Eigentümerportal einladen             | +14             | –                                                                              |
| Verwaltervertrag und Auszahlungskonto (optional) | +30             | –                                                                              |

Schritte, die nicht zutreffen – keine WEG, keine Zustimmung verlangt, kein laufender Mietvertrag, kein Erstverkauf –, werden automatisch mit der Begründung übersprungen.

**Rückgängig machen:** Solange nur der erste Schritt erledigt ist, stellt **Verkauf rückgängig machen** die Eigentumsverhältnisse und Hausgeldkonten wieder her und bricht den Prozess ab. Danach korrigieren Sie die Eigentumsverhältnisse von Hand.

<!-- requirement 063, decisions 190-194 -->

## Gut zu wissen {#good-to-know}

- Derselbe Kontakt kann denselben Bezug nicht zweimal in überlappenden Zeiträumen besitzen.
- Eine Einheit mit Eigentümern kann nicht gelöscht werden; beenden oder löschen Sie zuerst das Eigentum.
- Ein Kontakt, dem etwas gehört, kann nicht gelöscht werden.
- Bei Eigentümergemeinschaften (WEG) werden die Miteigentumsanteile der Einheiten bei der WEG-Gemeinschaft erfasst, nicht hier.
- **Verkäufe:** Bei einem Teilverkauf (A besitzt 2/3 und verkauft 1/3) behält der Verkäufer den Rest als neues Eigentum ab dem Übergang. Ein Verkauf wird abgelehnt, wenn der Verkäufer am Übergangstag nicht Eigentümer ist, mehr verkauft, als ihm gehört, oder ein späterer Verkauf derselben Einheit erfasst ist.
- **Nach dem Übergang:** Mietverträge, Mietkonten und Verwendungszwecke ändern sich nicht. Eigentümerabrechnungen teilen Einnahmen und Ausgaben nach dem Buchungsdatum (siehe [Eigentümerabrechnungen](owner-statements.md#calculation)); bereits abgeschlossene Abrechnungen und Hausgeldkonten werden nicht geändert – die Prüfung nennt sie.
- **WEG:** Das Hausgeldkonto des Verkäufers endet am Tag vor dem Übergang und behält seine Rückstände; eine nach dem Übergang beschlossene Abrechnungsspitze schuldet der Käufer. Ob ein Verkauf die Zustimmung des Verwalters braucht, legen Sie bei der Gemeinschaft fest (**Veräußerung braucht die Zustimmung des Verwalters (§ 12 WEG)**).
- **Nebenkostenabrechnungen:** Zeiträume, die vor dem Übergang endeten, rechnet die Verkäuferseite ab, den laufenden Zeitraum insgesamt die Käuferseite; die Anwendung teilt eine Abrechnung nicht.
- Ein Verkäufer mit Portalzugang sieht die Daten bis zum Übergang weiter; sein Zugang wird sechs Monate nach dem Ende seines letzten Eigentums automatisch deaktiviert.
- **Empfänger der Post:** Markieren Sie einen Eigentümer nur, wenn die Miteigentümer der Einheit ihn benannt haben, die Post für alle zu empfangen – am besten schriftlich. Je Einheit kann nur ein Eigentümer zur gleichen Zeit markiert sein; die Markierung endet mit dem Eigentum, ein Käufer beginnt ohne sie. [Mahnungen](dunning.md#good-to-know) des Hausgelds, die Einzelabrechnungen der [Jahresabrechnung](weg-annual-statement.md) und die [Einladungen zur Versammlung](weg-meetings.md#invite) gehen dann nur an diesen Eigentümer, an seine Anschrift. Vorschläge für Umlaufbeschlüsse, Eigentümerabrechnungen und Rundschreiben gehen weiter an jeden Eigentümer, und jeder Eigentümer mit Portalzugang sieht die Einheit weiter. Die Liste der Eigentümer kennzeichnet den Empfänger mit **Empfänger der Post**. <!-- decisions 610, 611 -->

<!-- requirement 004, decision 103, requirement 215 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

- **§ 566 BGB:** Der Käufer wird mit der Eintragung im Grundbuch Vermieter und übernimmt die Mietverträge, wie sie sind.
- **§ 566a BGB:** Der Käufer übernimmt die Rechte und Pflichten aus der Mietsicherheit; der Verkäufer haftet weiter, wenn der Käufer sie nicht zurückzahlen kann.
- **§ 577 BGB:** Wird eine vermietete Wohnung nach der Aufteilung in Wohnungseigentum zum ersten Mal verkauft, hat der Mieter ein Vorkaufsrecht; die Anwendung fragt nur danach und ergänzt den Schritt, sie prüft nicht, ob das Recht besteht.
- **§ 12 WEG:** Die Teilungserklärung kann die Zustimmung des Verwalters zu einem Verkauf verlangen.
- Nebenkostenabrechnungen rund um einen Verkauf folgen der üblichen Praxis (BGH VIII ZR 168/03).

Dies ist keine Rechtsberatung.

<!-- decisions 190-194 -->

## Verwandte Kapitel {#related}

- [Kontakte](contacts.md)
- [Liegenschaften und Gebäude](properties.md)
- [Prozesse](processes.md)
- [Hausgeld und Hausgeldkonten](weg-house-money.md#owner-change)
