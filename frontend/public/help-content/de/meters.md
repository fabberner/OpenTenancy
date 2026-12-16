# Zähler und Ablesungen

Zähler messen den Verbrauch von Wasser, Wärme, Gas oder Strom – für ein Gebäude oder eine einzelne Einheit. Ihre Stände sind die Grundlage der Umlage nach Verbrauch und der Heizkostenberechnung.

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer** und **Sachbearbeiter** legen Zähler an, ändern, tauschen und löschen sie.
- Zählerstände erfassen **Administratoren**, **Objektbetreuer**, **Sachbearbeiter** und **Buchhaltung**.
- **Nur lesen** sieht Zähler und Stände.

<!-- decision 71, requirement 022 -->

## Zähler einer Liegenschaft {#list}

Die Seite der Liegenschaft hat einen Abschnitt **Zähler**: die Zähler ihrer Gebäude und Einheiten mit Art, Zählernummer, Einheit, Eichung und letztem Stand.

Die Zähler einer Einheit und ihres Gebäudes stehen auch auf der [Einheitenseite](units.md#unit-page), Reiter **Zähler und Komponenten**.

![Zähler](meters-section.png)

**Zähler hinzufügen**: Wählen Sie **Gebäude oder Einheit**, die **Art** (Wasser, Kaltwasser, Warmwasser, Strom, Gas, Wärmemengenzähler, Heizkostenverteiler), die **Zählernummer**, die **Einheit** (m³, kWh, Einheiten), **Eingebaut am** und **Geeicht bis**.

## Zählerstände erfassen {#readings}

**Stände** in der Zeile eines Zählers öffnet seine Zählerstände. **Stand erfassen** mit Datum, Wert, Anlass (Regelablesung, Einzug, Auszug, Zählerwechsel, Sonderablesung), wer abgelesen hat, einem Kommentar und auf Wunsch einem Foto.

![Zählerstände eines Zählers](meters-readings.png)

- Zählerstände können nur steigen: Ein Wert unter einem früheren (oder über einem späteren) Stand wird abgelehnt.
- Bei Ein- und Auszug listet **Ein-/Auszugsstände erfassen** auf der Seite des Mietvertrags alle Zähler der vermieteten Einheiten auf einmal. Auch das Übergabeprotokoll erfasst sie.

## Verbrauch zwischen Ablesungen {#consumption}

Der Verbrauch eines Zeitraums ist der Stand an seinem Ende minus der Stand an seinem Anfang. Gibt es an einem Tag, den die Abrechnung braucht – zum Beispiel einem Auszug –, keinen Stand, wird der Wert tageweise interpoliert.

Beispiel: 120,000 m³ am 1. Januar, 170,000 m³ am 31. Dezember (364 Tage später), Auszug am 30. Juni ohne Ablesung (180 Tage nach dem ersten Stand): 50,000 × 180 ÷ 364 = **24,725 m³** bis 30. Juni.

In einer Nebenkostenabrechnung entscheidet der nächste Stand (Entscheidung 604):

- **Innerhalb von 7 Tagen** um den benötigten Tag – Beginn oder Ende des Zeitraums, Mieterwechsel, Aus- oder Einbau eines Zählers – wird der Wert nach Tagen geschätzt und die Abrechnung weist darauf hin.
- **Mehr als 7 Tage entfernt** oder gar kein Stand: [Schritt 2](utility-statements.md#step-2) zeigt einen Fehler mit Zähler und Datum, zum Beispiel „WE 03: Für Zähler WZ-03 gibt es innerhalb von 7 Tagen um den 30.06.2025 (Nutzerwechsel) keinen Stand“. **Zählerstand erfassen** öffnet die Stände des Zählers mit diesem Datum. Lässt sich kein Stand beschaffen, **Mit Notiz akzeptieren**: Der Wert wird dann wie oben nach Tagen geschätzt. Im Beispiel liegt der Auszugsstand 180 Tage entfernt – ein Fehler, bis er erfasst oder akzeptiert ist.

<!-- decision 39, requirement 013; requirement 213, decisions 603, 604 -->

## Einen Zähler tauschen {#replace}

**Zähler tauschen** erfasst den Endstand des alten Zählers und Nummer und Anfangsstand des neuen am selben Tag. Der alte Zähler bleibt erhalten; der Verbrauch läuft über beide Zähler weiter. Fehlen dieser End- und Anfangsstand, fehlen einer Nebenkostenabrechnung die Stände beim Aus- und Einbau: Liegt der nächste Stand mehr als 7 Tage entfernt, zeigt Schritt 2 einen Fehler, bis sie erfasst oder mit einer Notiz akzeptiert sind (siehe [Verbrauch zwischen Ablesungen](meters.md#consumption)).

## Geschätzte Stände {#estimated}

Ist ein Gerät ausgefallen, erfassen Sie den Stand als **Geschätzt (Gerät ausgefallen)** mit der **Grundlage der Schätzung**, zum Beispiel Vorperiode oder vergleichbare Räume. Die Heizkostenberechnung behandelt ihn wie einen Stand, achtet aber auf den Anteil der geschätzten Fläche.

<!-- decision 100 -->

## Zählerstände von Mietern {#tenant-readings}

Mieter melden die Stände der Zähler ihrer Einheiten im Portal, jeweils mit Foto. Ein Zähler, der in seinem Formular als **Wird vom Messdienst abgelesen** markiert ist (zum Beispiel Funk-Heizkostenverteiler), wird ihnen nicht angeboten.

1. Das Portal prüft jeden Wert sofort. Es lehnt ab: ein Datum in der Zukunft, vor dem Mietvertrag oder nicht nach der letzten Ablesung, einen Wert unter dem letzten Stand und zu viele Nachkommastellen (m³ und kWh drei, Einheiten keine).
2. Es warnt bei ungewöhnlichem Verbrauch: Der Verbrauch pro Tag seit der letzten Ablesung wird mit dem zwischen den letzten beiden Ablesungen verglichen. Mehr als das 2,0-Fache oder weniger als das 0,5-Fache ist ungewöhnlich, und der Mieter muss den Wert bestätigen.
3. Die Stände eines Mietvertrags kommen als eine Anfrage der Art **Zählerstände** unter **Anfragen** an. Jeder Zähler zeigt das Foto, den Wert, die zwei früheren Stände vor dem gemeldeten Datum (**Frühere Stände**, mit dem Ableser) und den Faktor, markiert als üblich oder ungewöhnlich. Klicken Sie auf das Foto, um es in voller Größe zu sehen; **Nach links drehen** und **Nach rechts drehen** drehen die Ansicht, das gespeicherte Foto bleibt unverändert.
4. **Genehmigen** speichert je Zähler eine Ablesung mit dem Ableser „Mieter (Portal)“; das Foto wandert zu den Bildern der Einheit. Entfernen Sie das Häkchen **Diesen Zähler freigeben**, um einen Zähler auszulassen, oder tragen Sie einen **Korrigierten Wert** ein – etwa bei einer falsch gelesenen Ziffer auf dem Foto – mit einem **Hinweis an den Mieter**. Der korrigierte Wert wird schon beim Tippen geprüft, mit eigenem Faktor unter dem Feld. Ist ein korrigierter Wert ungewöhnlich, fragt **Genehmigen** nach einer Bestätigung.
5. In der Liste der Anfragen, gefiltert auf offene Zählerstände, gibt **Alle plausiblen freigeben** jede Meldung ohne Warnung auf einmal frei; die übrigen bleiben zur Prüfung.

![Zählerstände prüfen](meters-tenant-review.png)

Beispiel: Ein Kaltwasserzähler stand am 31.12.2025 auf 950,000 m³ und am 31.12.2026 auf 1.000,000 m³ – 0,137 m³ pro Tag. Der Mieter meldet am 30.06.2027 1.075,500 m³: 75,500 m³ in 181 Tagen, 0,417 m³ pro Tag, etwa das 3,0-Fache. Das Portal bittet den Mieter, den Wert zu prüfen, und Sie sehen „Ungewöhnlich hoch: 3 × der übliche Verbrauch“ neben dem Foto. Hätte der Mieter 1.035,000 m³ gemeldet (35,000 m³ in 181 Tagen, Faktor 1,4, üblich) und Sie korrigieren nach einem Blick auf das Foto auf 1.075,500 m³, fragt **Genehmigen**: „Der korrigierte Wert von Zähler … entspricht etwa dem 3-Fachen des üblichen Verbrauchs. Trotzdem genehmigen?“ Eine Korrektur auf 1.030,000 m³ (Faktor 1,2) wird ohne Rückfrage gespeichert.

Wurde der Zähler nach der Meldung ausgetauscht, sagt die Prüfung es: Ein Stand von vor dem Tausch wird wie gewohnt beim alten Zähler gespeichert. Wurde der Tausch mit einem Datum vor dem Ablesedatum erfasst, kann der Stand nicht beim alten Zähler gespeichert werden – der Zähler ist dann nicht angehakt; lassen Sie ihn weg und bitten Sie um einen Stand des neuen Zählers.

<!-- requirement 060, decisions 179-182; requirement 220 -->

## Ableseaufforderungen {#reading-requests}

Fordern Sie die Mieter vor der Jahresabrechnung zur Ablesung auf: Klicken Sie im Reiter **Zähler und Komponenten** der Liegenschaft unter **Ableseaufforderungen** auf **Zählerstände anfordern**, wählen Sie die ganze Liegenschaft oder ein Gebäude, das Ablesedatum, den Termin zum Melden und den Anlass (regelmäßige Ablesung oder Zwischenablesung) und klicken Sie auf **Mieter auffordern**.

- Die Mieter mit Portalzugang erhalten eine E-Mail mit einem Link, und das Portal zeigt die Aufforderung auf seiner Startseite und auf der Seite **Zählerstände**.
- Die Aufforderung listet jede Einheit mit Zählern, die Mieter melden: **gemeldet**, **freigegeben**, **abgelehnt** oder **fehlt**.
- Nach dem Termin sendet **Fehlende erinnern** eine Erinnerung an die Mieter der noch fehlenden Einheiten. Lesen Sie die übrigen Zähler wie gewohnt selbst ab und **schließen** Sie die Aufforderung ab.

![Ableseaufforderungen](meters-reading-request.png)

<!-- decision 183 -->

Aus einer Nebenkostenabrechnung heraus legt **Zählerstände bei Mietern anfragen** in Schritt 2 eine solche Anfrage zum Ende des Zeitraums an. Siehe [Vollständigkeit](utility-statements.md#step-2).

## Gut zu wissen {#good-to-know}

- Eine abgelaufene Eichung wird als „Eichfrist abgelaufen“ gekennzeichnet; drei Monate vor dem Ende der Eichung legt die Anwendung eine Aufgabe an.
- Ein Zähler mit Ständen wird beim Tausch nicht gelöscht, damit frühere Abrechnungen nachvollziehbar bleiben.

<!-- decisions 50, 51 -->

## Verwandte Kapitel {#related}

- [Heizkosten](heating-costs.md)
- [Verbrauchsinformation](consumption-information.md) – Monatswerte vom Messdienst
- [Übergabeprotokolle](handover-protocols.md#fill-in)
- [Die Einheitenseite](units.md#unit-page)
