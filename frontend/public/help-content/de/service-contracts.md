# Verträge

Hausmeister, Reinigung, Gartenpflege, Winterdienst, Aufzugs- und Heizungswartung laufen über Verträge, die über Jahre gelten. Erfassen Sie diese Dienstleistungsverträge je Liegenschaft: mit Laufzeit, Kündigungsfrist, Preisentwicklung und Vertragsdokument. OpenTenancy berechnet den letzten Kündigungstag und erinnert rechtzeitig daran. Fehlt zu einem laufenden Vertrag eine Rechnung, sagt es die Prüfung der Nebenkostenabrechnung.

![Liste der Verträge](service-contracts-list.png)

## Wer darf das? {#permissions}

**Administratoren**, **Objektbetreuer** und **Sachbearbeiter** erfassen und ändern Verträge. Alle anderen Rollen – auch die Buchhaltung und Nur-Lesen – sehen die Verträge mit ihren Beträgen.

<!-- decision 477 -->

## Die Liste der Verträge {#list}

**Instandhaltung** › **Dienstleisterverträge** im Hauptmenü zeigt die Verträge aller Liegenschaften, der Reiter **Verträge** einer Liegenschaft nur ihre. Die Liste zeigt Gegenstand, Dienstleister, den heute gültigen Betrag, den **Status** (**Läuft**, **Gekündigt**, **Beendet**) und den **Letzten Kündigungstag**. Liegt er in den nächsten 30 Tagen, ist er mit einer Uhr markiert.

Filtern Sie nach Status, Liegenschaft, **Dienstleister** und **Gewerk** – auch im Reiter einer Liegenschaft – oder suchen Sie nach Gegenstand, Dienstleister, Vertragsnummer oder Liegenschaft. <!-- requirement 221 --> Ohne Filter zeigt die Liste die laufenden Verträge.

## Einen Vertrag erfassen {#create}

1. Klicken Sie auf **Vertrag erfassen**.
2. Wählen Sie die **Liegenschaft** und den **Dienstleister**. Angeboten werden nur Kontakte, die als [Dienstleister](contacts.md#service-providers) markiert sind; ihre Gewerke stehen daneben.
3. Geben Sie den **Gegenstand** ein, zum Beispiel „Hausmeisterdienst“, und wählen Sie das **Gewerk**. Die **Vertragsnummer** ist freiwillig.
4. **Gilt für Gebäude/Einheiten**: Leer lassen, wenn der Vertrag für die ganze Liegenschaft gilt.
5. Wählen Sie die **Kostenart**, wenn die Kosten in die Nebenkostenabrechnung gehören, und ob sie **umlagefähig** sind.
6. Unter **Laufzeit und Kündigung** geben Sie **Beginn**, eine **Mindestlaufzeit**, die **Automatische Verlängerung** und die **Kündigungsfrist** ein – zum Beispiel „3 Monate zum Ende der Laufzeit“. Bei einer festen Laufzeit tragen Sie stattdessen das **Ende** ein.
7. Geben Sie den **Betrag (brutto)** und seinen **Zeitraum** ein (monatlich, vierteljährlich, halbjährlich, jährlich) und **Speichern** Sie.

## Die Seite eines Vertrags {#contract}

![Ein Vertrag mit Preisentwicklung](service-contracts-contract.png)

Oben stehen der Status, der **Letzte Kündigungstag** mit dem Ende, das eine Kündigung bis dahin erreicht, und der heute gültige Betrag. Darunter folgen die Vertragsdaten, die **Preisentwicklung**, die **Vertragsdokumente** und die **Belege** des Vertrags.

- **Dokument hochladen** legt die Datei als Vertragsdokument bei der Liegenschaft ab und verknüpft sie mit dem Vertrag. **Vom Vertrag lösen** entfernt nur die Verknüpfung; das Dokument bleibt bei der Liegenschaft.
- **Bearbeiten** ändert die Vertragsdaten; die Beträge ändern Sie über die Preisentwicklung.

## Preisänderungen {#price-change}

**Preisänderung erfassen** fügt einen neuen Betrag mit **Gültig ab** hinzu. Die bisherigen Beträge bleiben in der **Preisentwicklung** stehen, so sehen Sie, wie sich der Preis entwickelt hat. Je Tag gibt es höchstens einen Betrag; der erste gilt nicht vor dem Beginn.

## Kündigung und Erinnerung {#notice}

- Für laufende Verträge berechnet OpenTenancy den **Letzten Kündigungstag**: An diesem Tag muss die Kündigung beim Dienstleister eingegangen sein, damit der Vertrag zum genannten Ende endet.
- 30 Tage vorher erscheint die [Aufgabe](tasks.md) „Letzter Kündigungstag“ bei der zuständigen Person der Liegenschaft. Sie erledigt sich selbst, wenn Sie die Kündigung erfassen oder der Tag verstrichen ist – dann gilt der Termin der nächsten Laufzeit.
- **Kündigung erfassen** fragt nach dem Tag, an dem die Kündigung eingegangen ist, und schlägt das Ende vor, das sie erreicht. Das Ende lässt sich ändern. Danach steht der Vertrag auf **Gekündigt** und nach dem Ende auf **Beendet**.

## Rechnungen zum Vertrag {#bills}

**Rechnung erfassen** öffnet die [Rechnung](bills.md) mit Dienstleister, Liegenschaft, Kostenart und dem aktuellen Betrag vorausgefüllt; die Rechnung gehört dann zum Vertrag. Automatische Rechnungen gibt es nicht – erfasst wird, was tatsächlich in Rechnung gestellt wurde.

Die [Vollständigkeitsprüfung](utility-statements.md#step-2) der Nebenkostenabrechnung warnt, wenn ein Vertrag mit Kostenart im Abrechnungszeitraum läuft und weder eine Rechnung des Vertrags noch eine Rechnung des Dienstleisters mit dieser Kostenart vorliegt.

<!-- decision 476 -->

## Gut zu wissen {#good-to-know}

- **So wird gerechnet:** Mit einer Mindestlaufzeit endet die erste Laufzeit am Tag vor dem Beginn plus Mindestlaufzeit; jede Verlängerung schiebt das Ende um ihre Monate weiter. Ohne Verlängerung endet der Vertrag nach der Mindestlaufzeit von selbst – eine Erinnerung gibt es dann nicht. Ohne Mindestlaufzeit endet ein Vertrag mit Kündigung zum Monats-, Quartals- oder Jahresende am ersten solchen Ende, das mindestens die Kündigungsfrist entfernt ist.
- **Beispiel:** Beginn 1. Januar 2026, Mindestlaufzeit 24 Monate, Verlängerung um 12 Monate, Kündigungsfrist 3 Monate zum Ende der Laufzeit: Die erste Laufzeit endet am 31. Dezember 2027, der letzte Kündigungstag ist der 30. September 2027. Ab dem 1. Oktober 2027 gilt das Ende 31. Dezember 2028.
- Ein Vertrag mit Rechnungen lässt sich nicht löschen; erfassen Sie stattdessen sein Ende.
- Der Dienstleister eines Vertrags bleibt als Dienstleister markiert.

<!-- decisions 474, 475, requirement 174 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

Maßgeblich ist der Vertrag selbst: Kündigungsfristen, Verlängerungen und Formvorschriften können abweichen, und für Verbraucherverträge gelten besondere Regeln (§ 309 Nr. 9 BGB). Die Berechnung ist eine Hilfe und keine Rechtsberatung. Ob Kosten auf die Mieter umgelegt werden dürfen, richtet sich nach der Betriebskostenverordnung und dem Mietvertrag – siehe [Kostenarten](cost-types.md).

## Verwandte Kapitel {#related}

- [Kontakte](contacts.md#service-providers)
- [Rechnungen](bills.md)
- [Aufgaben](tasks.md)
- [Nebenkostenabrechnung](utility-statements.md#step-2)
