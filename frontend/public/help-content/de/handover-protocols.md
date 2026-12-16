# Übergabeprotokolle

Bei Ein- und Auszug hält das Protokoll den Zustand der Räume mit Fotos, die Zählerstände, die Schlüssel und die Unterschriften fest – auf dem Tablet vor Ort, mit einem PDF für beide Seiten.

## Wer darf das? {#permissions}

**Administratoren**, **Objektbetreuer** und **Sachbearbeiter** legen Protokolle an, füllen sie aus und schließen sie ab; **Buchhaltung** und **Nur lesen** lesen sie.

<!-- decision 52, requirement 022 -->

## Ein Protokoll beginnen {#start}

Auf der Seite des Mietvertrags beginnen Sie im Abschnitt **Übergabeprotokolle** ein **Einzugsprotokoll** oder – sobald der Mietvertrag ein Ende hat – ein **Auszugsprotokoll**. Das Datum ist mit Beginn bzw. Ende des Mietvertrags vorbelegt.

![Übergabeprotokoll](handover-protocols-page.png)

Während Sie arbeiten, wird das Protokoll als Entwurf gespeichert; Sie können unterbrechen und später weitermachen. Ein Entwurf kann gelöscht werden.

## Das Protokoll ausfüllen {#fill-in}

1. **Beteiligte:** Die Mieter des Mietvertrags und Sie als Vermieter sind vorbelegt; ergänzen Sie bei Bedarf Zeugen.
2. **Räume:** Je nach Art der Einheit wird eine Raumliste vorgeschlagen; Räume lassen sich hinzufügen, umbenennen und entfernen. Für jeden Raum markieren Sie Wände, Boden, Decke, Fenster, Türen und Einbauten als **In Ordnung**, **Mangel** oder **Nicht geprüft**, ergänzen eine Bemerkung und machen Fotos mit **Foto hinzufügen**.
3. **Zählerstände:** Alle Zähler der Mietobjekte stehen mit ihrem letzten Stand in der Liste. Tragen Sie den aktuellen Stand ein oder warum er nicht ablesbar war.
4. **Schlüssel:** die übergebenen oder zurückgegebenen Schlüssel mit Anzahl. Führt die Liegenschaft ein [Schlüsselverzeichnis](keys.md#handover), haken Sie die Schlüssel aus dem Verzeichnis an: beim Einzug vorrätige Schlüssel, beim Auszug die Schlüssel des Mietvertrags. Mit dem Abschluss werden sie ausgegeben bzw. zurückgenommen.
5. Beim Auszug: die **Neue Anschrift der Mieter**.
6. **Bemerkungen** für alles Weitere.

Um den Übergabetermin abzustimmen, wählen Sie, solange das Protokoll ein Entwurf ist, **Weitere Aktionen** › **Termin planen** (die aktuellen Mieter werden eingeladen, siehe [Einen Termin anlegen](calendar.md#create)) oder **Termine anbieten** (die Mieter wählen ein Zeitfenster im Portal, siehe [Termine anbieten](calendar.md#offer)).

## Abschließen und unterschreiben {#complete}

- **Mit Unterschriften abschließen:** Alle Beteiligten unterschreiben am Bildschirm; das PDF enthält die Unterschriften.
- **Abschließen und auf Papier unterschreiben:** Das PDF wird zum Unterschreiben auf Papier erstellt; laden Sie die unterschriebene Fassung danach in die Dokumente des Mietvertrags hoch.

Vor dem Abschluss listet die Anwendung, was noch fehlt, zum Beispiel ein Zähler ohne Stand oder eine Unterschrift.

Beim Abschluss

- wird das PDF in den Dokumenten des Mietvertrags gespeichert,
- werden die Zählerstände als Einzugs- bzw. Auszugsablesungen übernommen,
- werden Schlüsselübergabe und Einzug (bzw. Auszug und Schlüsselrückgabe) beim Mietvertrag eingetragen, wenn sie leer sind,
- wird die neue Anschrift als Nachsendeadresse der Mieter gespeichert.

Danach lässt sich das Protokoll nicht mehr ändern.

Das Protokoll ist eine Dokumentvorlage; siehe [Dokumentvorlagen](templates.md#documents).

<!-- decisions 65, 66, 67 -->

## Nach dem Abschluss {#after}

- **PDF** öffnet das Protokoll; **Per E-Mail senden** schickt es den Mietern als Anhang.
- **Tickets für … Mängel anlegen** macht aus den Mängeln eines Auszugsprotokolls Tickets.
- **Per Link zur Bestätigung senden** (das Symbol in der Liste der Protokolle) lässt die Mieter das Protokoll online statt auf Papier bestätigen – siehe [Bestätigung per Link](confirmations.md#send).

## Gut zu wissen {#good-to-know}

- Ein Mietvertrag hat höchstens ein abgeschlossenes Einzugs- und ein abgeschlossenes Auszugsprotokoll.
- Zählerstände müssen zu den anderen Ablesungen des Zählers passen (kein niedrigerer Wert als zuvor, eine Ablesung pro Tag); Konflikte werden vor dem Abschluss angezeigt.
- Unterschriften werden nur so lange gespeichert, bis das PDF erstellt ist.
- Fotos werden als Dokumente des Mietvertrags gespeichert.

<!-- requirement 020 -->

## Verwandte Kapitel {#related}

- [Bestätigung per Link](confirmations.md)
- [Mietverträge](leases.md#end)
- [Dokumente](documents.md)
