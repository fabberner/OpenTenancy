# Prozesse

Viele Aufgaben einer Hausverwaltung bestehen aus mehreren Schritten mit Fristen – ein Auszug, die jährliche Nebenkostenabrechnung, eine Reparatur. Ein **Prozess** ist eine solche Aufgabe als Checkliste: Sie starten eine Prozessvorlage an einem Mietvertrag, einer Einheit, einer Liegenschaft oder einem Ticket, und ihre Schritte werden Aufgaben mit Fristen und einer zuständigen Person. Jeder Schritt hat einen Knopf zur Funktion, die er braucht, und viele Schritte haken sich selbst ab, wenn Sie diese Funktion nutzen. Es gibt keine Bedingungen oder Verzweigungen: Ein Prozess ist eine geordnete Checkliste.

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer**, **Sachbearbeiter** und **Buchhalter** starten Prozesse, erledigen und überspringen Schritte, geben Schritte an Kolleginnen und Kollegen und brechen Prozesse ab.
- **Administratoren** und **Objektbetreuer** ändern Prozessvorlagen und planen Prozesse für eine Liegenschaft.
- **Nur-Lese-Benutzer** sehen Prozesse und ihren Fortschritt.
- Die zuständige Person eines Schritts sieht ihn in ihren Aufgaben. Ob sie auch die Funktion des Schritts nutzen darf – zum Beispiel den Brief schreiben –, hängt von der Berechtigung dieser Funktion ab.

<!-- decisions 184, 185 -->

## Einen Prozess starten {#start}

1. Öffnen Sie den Mietvertrag, die Einheit, die Liegenschaft oder das Ticket und den Reiter **Prozesse** (bei einem Ticket: den Abschnitt **Prozesse** unter den Daten). Oder klicken Sie in der [Prozessübersicht](processes.md#overview) auf **Prozess starten** und wählen Sie dort zuerst, wofür: einen Mietvertrag, eine Liegenschaft oder ein Ticket über die Suche, eine Einheit über ihre Liegenschaft. **Weiter** öffnet denselben Dialog.
2. Klicken Sie auf **Prozess starten** und wählen Sie den Prozess. Angeboten werden nur Prozesse für diese Art von Objekt.
3. Prüfen Sie das **Bezugsdatum**. Die Fristen zählen ab diesem Datum – bei „Kündigung und Auszug“ zum Beispiel ab dem Mietende. Bleibt es leer, wird es aus dem Objekt übernommen. Hat das Objekt kein solches Datum, ist das Feld ein Pflichtfeld mit dem Hinweis „Pflichtfeld: Dieses Objekt hat kein solches Datum.“ – bei den mitgelieferten Prozessen heißt es nach seiner Bedeutung, zum Beispiel **Ablesedatum** bei der Zählerablesung oder **Termin der Begehung** bei der Jahresbegehung. **Starten** wird erst mit dem Datum möglich; zeigen Sie auf den Knopf, um zu sehen, was noch fehlt.
4. Der Dialog listet die Schritte mit ihren Fristen. Schritte, die schon erledigt aussehen – der Mietvertrag ist bereits aktiviert, die Kaution eingegangen, das Übergabeprotokoll abgeschlossen, der Vertrag hochgeladen –, sind als **Bereits erledigt** markiert und werden beim Start abgehakt. Entfernen Sie den Haken, wenn sie noch zu erledigen sind.
5. Klicken Sie auf **Starten**.

![Einen Prozess starten](processes-start.png)

![Prozess starten aus der Übersicht: wofür?](processes-start-object.png)

Der Reiter zeigt außerdem **Vorschläge**, die nichts von selbst starten: Ein neuer aktivierter Mietvertrag schlägt „Neuvermietung“ vor, ein Mietvertrag mit Enddatum „Kündigung und Auszug“ und ein Ticket mit hoher Priorität „Reparatur“.

**Kündigung erfassen** am Brief eines Mieters startet „Kündigung und Auszug“ von selbst, mit erledigtem ersten Schritt „Kündigung prüfen …“ (siehe [Eine Kündigung aus dem Brief erfassen](leases.md#termination)).

<!-- requirement 062, decision 186; requirement 171 -->

## Die Schritte abarbeiten {#section}

Der Reiter **Prozesse** zeigt jeden laufenden Prozess mit einem Fortschrittsbalken („4 von 9 Schritten“) und seinen Schritten mit Frist und zuständiger Person. Überschrittene Fristen sind rot.

- **Der Funktionsknopf** eines Schritts – zum Beispiel **Brief schreiben**, **Übergabeprotokoll** oder **Dokument hochladen** – öffnet den Briefdialog mit der passenden Vorlage oder die Seite, auf der Sie den Schritt erledigen.
- **Erledigt** hakt den Schritt von Hand ab. Jeder Schritt lässt sich von Hand abhaken.
- **⋮** → **Überspringen** überspringt einen optionalen Schritt; Sie geben eine Begründung an, die der Schritt behält.
- **⋮** → ein Name gibt den Schritt an eine Kollegin oder einen Kollegen, **Niemand** lässt ihn ohne Zuständigkeit.

Ein Schritt mit **wartet auf den vorigen Schritt** wird erst zur Aufgabe, wenn der Schritt davor erledigt oder übersprungen ist. Sind alle Schritte erledigt oder übersprungen, ist der Prozess **Erledigt**. **Prozess abbrechen** auf der Seite des Prozesses beendet ihn mit einer Begründung; seine offenen Aufgaben werden abgebrochen.

Jeder offene Schritt ist auch eine Aufgabe unter **Aufgaben**; wer die Aufgabe dort erledigt, erledigt den Schritt, und die Aufgabe verlinkt auf den Prozess.

![Prozessschritte an einem Mietvertrag](processes-section.png)

<!-- decisions 185, 187 -->

## Schritte, die sich selbst abhaken {#automatic}

Ein Schritt hakt sich selbst ab, wenn die verknüpfte Funktion für dasselbe Objekt genutzt wird, während der Schritt offen ist. Der Schritt zeigt dann „Automatisch erledigt“ mit dem Auslöser:

| Aktion des Schritts                                 | Abgehakt, wenn                                                                               |
| --------------------------------------------------- | -------------------------------------------------------------------------------------------- |
| Brief schreiben (Vorlage)                           | ein Brief mit dieser Vorlage für den Mietvertrag oder das Ticket geschrieben wird            |
| Dokument hochladen (Kategorie)                      | ein Dokument dieser Kategorie zum Objekt hochgeladen wird                                    |
| Mietvertrag aktivieren                              | der Mietvertrag aktiviert wird                                                               |
| Kaution eingegangen / zurückgezahlt                 | das Eingangs- oder Rückzahlungsdatum eingetragen wird                                        |
| Übergabeprotokoll (Einzug / Auszug)                 | das Protokoll dieser Art abgeschlossen wird                                                  |
| Schlüssel zurücknehmen                              | der letzte an das Mietverhältnis ausgegebene Schlüssel zurückgegeben wird                    |
| Wohnungsgeberbestätigung                            | eine Wohnungsgeberbestätigung für den Mietvertrag erstellt wird                              |
| Mahnung (Stufe)                                     | eine Mahnung dieser Stufe für den Mietvertrag freigegeben wird                               |
| Mieterhöhung erklärt / wirksam                      | die Mieterhöhung erklärt oder wirksam wird                                                   |
| Ableseauftrag                                       | ein Ableseauftrag der Liegenschaft geöffnet oder geschlossen wird                            |
| Abrechnungslauf (anlegen / abschließen / versenden) | ein Lauf der Liegenschaft angelegt, abgeschlossen oder seine letzte Abrechnung versandt wird |
| Tickets                                             | ein Ticket für die Liegenschaft angelegt wird                                                |
| Ticket abschließen                                  | das Ticket des Prozesses erledigt ist                                                        |

Schritte, die eine Seite öffnen (zum Beispiel „Offene Posten prüfen“), und Schritte ohne Aktion haken Sie von Hand ab. Eine Aktion hakt je Prozess höchstens einen Schritt ab: den ersten offenen Schritt mit dieser Aktion.

<!-- decision 187 -->

## Die Prozessübersicht {#overview}

**Aufgaben** › **Prozesse** im Menü listet die laufenden Prozesse mit Objekt, Fortschritt, nächster Frist und überfälligen Schritten. Filtern Sie nach Status, Prozess, Liegenschaft und **Zuständig** – **Ich** oder ein Benutzer, der noch einen Schritt zu erledigen hat (offen oder wartend) –, oder suchen Sie nach Prozess, Liegenschaft oder Vertragsnummer. <!-- requirement 221 --> **Prozess starten** startet einen Prozess für ein Objekt, das Sie hier auswählen (siehe [Einen Prozess starten](processes.md#start)).

![Prozessübersicht](processes-overview.png)

## Prozessvorlagen {#templates}

**Einstellungen** › **Vorlagen** › **Prozessvorlagen** listet die mitgelieferten Vorlagen, Ihre eigenen Kopien und Ihre eigenen Vorlagen. Öffnen Sie eine Vorlage, um sie zu bearbeiten:

- **Name**, **Beschreibung**, das **Objekt** und das **Bezugsdatum** – Objekt und Bezugsdatum einer mitgelieferten Vorlage bleiben fest.
- Die **Schritte** in ihrer Reihenfolge – ziehen Sie sie am Griff, um sie zu verschieben. Jeder Schritt hat einen Titel, einen Checklistentext, die **Tage** ab dem Bezugsdatum (negativ: davor; oder **Tage ab Prozessstart**), die **Zuständigkeit** (die zuständige Person der Liegenschaft, die Person, die den Prozess startet, eine feste Person oder niemand), **Optional**, **Wartet auf den vorigen Schritt** und eine **Aktion** mit ihrem Parameter.
- Das **Beispieldatum** zeigt die Fristen der Schritte für dieses Datum.

Die erste Änderung einer mitgelieferten Vorlage legt Ihre eigene Kopie an; **Zurücksetzen** kehrt zur mitgelieferten Fassung zurück, und ein Hinweis zeigt, wenn es eine neuere mitgelieferte Fassung gibt. **Neue Vorlage** legt eine eigene Vorlage an; Sie können sie löschen, solange kein Prozess mit ihr läuft. Änderungen wirken nie auf laufende Prozesse: Ein Prozess kopiert seine Schritte beim Start.

![Vorlageneditor](processes-template-editor.png)

<!-- decision 188 -->

## Geplante Prozesse {#schedules}

Jährliche und halbjährliche Prozesse einer Liegenschaft – die Jahresbegehung, die Zählerablesung, die Nebenkostenabrechnung, die Absperrventile – planen Sie im Reiter **Prozesse** der Liegenschaft unter **Geplante Prozesse**: Wählen Sie den Prozess, den ersten Termin und das Intervall (alle 12 oder alle 6 Monate). Der Prozess startet von selbst 30 Tage vor jedem Termin, mit dem Termin als Bezugsdatum, und nur einmal je Termin. Ein Termin in der Vergangenheit startet ihn in der nächsten Nacht.

<!-- decision 189 -->

## Die mitgelieferten Vorlagen {#shipped}

| Prozess                        | Objekt       | Bezugsdatum                    | Schritte                                                                                                                                                                                                                                                                 |
| ------------------------------ | ------------ | ------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| Neuvermietung                  | Mietvertrag  | Mietbeginn                     | Vertrag, WBS-Prüfung, Aktivierung, Kaution, Einzugsprotokoll, Wohnungsgeberbestätigung, Messdienst, Portaleinladung, Begrüßungsschreiben                                                                                                                                 |
| Kündigung und Auszug           | Mietvertrag  | Mietende (Auszug)              | Kündigung prüfen, bestätigen, Vorabnahme, Weitervermietung, Auszugsprotokoll, Schlüssel zurücknehmen, neue Anschrift, Messdienst, Kaution abrechnen                                                                                                                      |
| Mahnung                        | Mietvertrag  | Prozessstart                   | offene Posten prüfen, drei Mahnstufen, Kündigung wegen Zahlungsverzugs, Rückstand ausgeglichen                                                                                                                                                                           |
| Mieterhöhung                   | Mietvertrag  | Prozessstart                   | prüfen, erklären, Zustimmung oder Wirksamkeit, Klage, Eigentümer informieren                                                                                                                                                                                             |
| Nebenkostenabrechnung          | Liegenschaft | Datum                          | Ablesung, Rechnungen, Heizkosten, Lauf anlegen, abschließen und versenden, Vorauszahlungen                                                                                                                                                                               |
| Reparatur                      | Ticket       | Ticketdatum                    | Schaden aufnehmen, Angebote, Freigabe des Eigentümers, Auftrag, Termin, Abnahme, Rechnung, abschließen, Versicherung                                                                                                                                                     |
| Jahresbegehung                 | Liegenschaft | Datum                          | Ankündigung, Begehung, Wartung, Bilder, Tickets für Mängel, Bericht                                                                                                                                                                                                      |
| Instandhaltungsbedarf erfassen | Liegenschaft | Prozessstart                   | sammeln, schätzen, priorisieren, Freigabe des Eigentümers, WEG-Beschlussvorlage, Tickets                                                                                                                                                                                 |
| Zählerablesung                 | Liegenschaft | Datum                          | Ableseauftrag, Stände freigeben, fehlende Zähler ablesen, Messdienst                                                                                                                                                                                                     |
| Absperrventile                 | Liegenschaft | Datum                          | Ankündigung, Ventile betätigen, Prüfung festhalten, Tickets für Mängel                                                                                                                                                                                                   |
| Eigentümerwechsel              | Verkauf      | Übergang von Nutzen und Lasten | Kaufvertrag, Vorkaufsrecht, Verwalterzustimmung, Grundbuch, Mieterbriefe, Kautionen, Eigentümerabrechnung, Nebenkostenabrechnungen, Hausgeld, Portalzugang des Käufers, Verwaltervertrag – startet mit dem Verkauf, siehe [Eigentümerwechsel](ownership.md#owner-change) |

## Gut zu wissen {#good-to-know}

- **Verschobene Termine:** Ändert sich das Mietende oder das Auszugsdatum, wandern die Fristen der offenen Schritte und ihre Aufgaben mit; beendete Schritte behalten ihre Termine.
- **Ein Prozess je Objekt:** Derselbe Prozess läuft an einem Objekt nur einmal gleichzeitig („Dieser Prozess läuft bereits“); ist er erledigt oder abgebrochen, können Sie ihn erneut starten.
- **Vor dem Start:** Was vor dem Start des Prozesses erledigt wurde – zum Beispiel wurde der Mietvertrag schon vorher aktiviert –, hakt keinen Schritt von selbst ab; der Startdialog bietet diese Schritte als **Bereits erledigt** an.
- Die Schritte eines Prozesses werden beim Start in der Sprache der Organisation kopiert; die mitgelieferten Vorlagen gibt es auf Deutsch und Englisch.
- Die Seite der Liegenschaft zeigt auch die Prozesse ihrer Mietverträge, Einheiten und Tickets, jeweils als eine Zeile.
- Archivierte Liegenschaften erlauben keine neuen Prozesse; laufende bleiben sichtbar.
- Prozessschritte sind Aufgaben: Sie gehen an die zuständige Person der Liegenschaft, sofern die Vorlage nichts anderes sagt; ohne zuständige Person bleiben sie ohne Zuständigkeit.
- **Deaktivierte Benutzer:** Ein Schritt für einen festen Benutzer, der deaktiviert wurde, geht an die zuständige Person der Liegenschaft oder bleibt ohne Zuständigkeit. Das wird beim Start des Prozesses geprüft und erneut, wenn ein wartender Schritt öffnet. <!-- requirement 222 -->

<!-- decisions 185, 186, 187 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

Die Fristen der mitgelieferten Vorlagen sind praktische Vorgaben, zum Beispiel zwei Wochen für die Wohnungsgeberbestätigung (§ 19 BMG), zwölf Monate für den Versand der Nebenkostenabrechnung (§ 556 Abs. 3 BGB) oder die Zustimmungsfrist einer Mieterhöhung (§ 558b BGB). Prüfen Sie die Fristen im Einzelfall selbst. Dies ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Aufgaben](tasks.md)
- [Mietverträge](leases.md)
- [Tickets](tickets.md)
- [Liegenschaften](properties.md)
- [Nebenkostenabrechnungen](utility-statements.md)
