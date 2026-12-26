# Vorlagen

Briefe und E-Mails entstehen aus Vorlagen und werden in das Briefbild Ihrer Organisation gesetzt. Dieses Kapitel erklärt den Vorlageneditor – er hebt Platzhalter hervor, schlägt beim Tippen die verfügbaren vor und markiert Fehler an ihrer Zeile, bevor Sie speichern – und das Briefbild mit Briefkopf, Fußzeile und Bilderbibliothek.

## Wer darf das? {#permissions}

- **Administratoren** und **Verwalter** ändern und ergänzen Briefvorlagen (**Korrespondenz** → **Vorlagen**).
- Nur **Administratoren** ändern das Briefbild und die Bilderbibliothek; alle anderen sehen sie.
- Wer Briefe schreiben darf, sieht die Vorlagen beim Schreiben eines Briefs.

<!-- decision 152 -->

## Der Vorlageneditor {#editor}

1. Öffnen Sie **Korrespondenz** → **Vorlagen** und klicken Sie auf das Stiftsymbol einer Vorlage oder auf **Neue Vorlage**.
2. Schreiben Sie den Text im Feld **Text**. Platzhalter werden farbig angezeigt, ebenso `**` für fetten Text.
3. Tippen Sie `{{`, um die Liste der Platzhalter der Kategorie zu erhalten. Tippen Sie weiter, um die Liste einzugrenzen, wählen Sie einen Platzhalter mit den Pfeiltasten und drücken Sie die Eingabetaste – die schließenden Klammern werden ergänzt. Ein Klick auf einen Platzhalter unter dem Editor fügt ihn ebenfalls an der Cursorposition ein.
4. Während Sie tippen, wird die Vorlage geprüft. Eine Wellenlinie markiert einen Fehler; zeigen Sie mit der Maus darauf, um die Meldung zu lesen. Alle Befunde stehen außerdem mit ihrer Zeile unter dem Editor:
   - **Fehler** (rot): zum Beispiel ein Platzhalter, den die Kategorie nicht anbietet. Eine Vorlage mit Fehler lässt sich nicht speichern.
   - **Warnung** (orange): zum Beispiel `**` ohne Gegenstück im Absatz oder Klammern, die kein Platzhalter sind. Sie werden so gedruckt; die Vorlage lässt sich speichern.
5. Klicken Sie auf **Speichern**.

![Der Vorlageneditor schlägt die Platzhalter der Kategorie vor](templates-editor.png)

<!-- requirement 054, decisions 153, 160 -->

## Rundschreiben {#circulars}

- Vorlagen für Rundschreiben sind Briefvorlagen der Kategorie **Rundschreiben**. Sie werden wie alle Briefvorlagen unter **Korrespondenz** › **Vorlagen** bearbeitet.
- Sie kennen nur die Platzhalter der Liegenschaft, der Organisation und des Rundschreibens, etwa Datum, Uhrzeiten und Ort (siehe [Platzhalter](letters.md#placeholders)).
- Der Aushang hat keine eigene Vorlage: Er zeigt den Text des Rundschreibens in einem festen Layout in großer Schrift, mit dem Gebäude und unten Ihrer Organisation und ihrem Kontakt – ohne Namen von Mietern.

<!-- requirement 178 -->

## Briefbild {#layout}

Das Briefbild gibt allen Briefen und PDF-Dokumenten das Aussehen Ihres Briefpapiers: Mahnungen, Betriebskostenabrechnungen, Eigentümerabrechnungen, WEG-Dokumente, Übergabeprotokolle und die Briefe, die Sie schreiben. Sie finden es unter **Einstellungen** › **Vorlagen** › **Briefbild**.

1. Wählen Sie im Reiter **Gestaltung** das **Logo** aus der Bilderbibliothek und seine Position (**Links** oder **Rechts**). Ohne Logo steht der Name Ihrer Organisation im Briefkopf.
2. **Absenderzeile**: die kleine Zeile über der Anschrift im Fenster des Umschlags, zum Beispiel „Demo Hausverwaltung A · Lindenstraße 12 · 10115 Berlin“. Leer wird der Absendername aus den Organisationseinstellungen verwendet.
3. **Fußzeile**: bis zu vier Spalten mit je bis zu sechs Zeilen – Anschrift, Telefon und E-Mail, Bankverbindung, Geschäftsführung und Handelsregister.
4. **Akzentfarbe** (zum Beispiel `#1f4e79`) für den Namen im Briefkopf und die Linien von Kopf- und Fußzeile; **Falz- und Lochmarken**; **Seitenzahlen** („Seite 1 von 2“).
5. Klicken Sie auf **Vorschau**: Rechts (auf kleinen Bildschirmen darunter) erscheint ein Beispielbrief mit zwei Seiten. Mit **Vorschau mit** sehen Sie auch ein echtes **Mahnschreiben** oder eine echte **Nebenkostenabrechnung** im Briefbild, das Sie gerade ändern: Wählen Sie in der zweiten Liste eines der 20 neuesten freigegebenen Mahnschreiben oder eine der 20 neuesten Abrechnungen. Es erscheint in der Sprache des Empfängers, so wie es versendet würde; gespeichert wird nichts. Gibt es noch keines, steht in der Liste „Noch kein Mahnschreiben“ oder „Noch keine Abrechnung“.
6. Klicken Sie auf **Speichern**. Neue Dokumente verwenden das Briefbild; vorher erstellte Dokumente bleiben unverändert.

![Briefbild mit Vorschau](templates-layout.png)

Die Positionen folgen DIN 5008 (Form B): Das Anschriftfeld beginnt 45 mm vom oberen und 20 mm vom linken Rand und passt in einen Fensterumschlag (DL); der Briefkopf steht nur auf der ersten Seite, Folgeseiten haben eine kleine Kopfzeile; die Fußzeile steht auf jeder Seite. **Auf mitgeliefertes Briefbild zurücksetzen** kehrt zum neutralen Briefbild der Anwendung zurück; Ihre Bilder bleiben erhalten.

<!-- requirement 055, decision 154; requirement 217 -->

## Eigenes HTML und CSS {#advanced}

Im Reiter **Erweitert (HTML und CSS)** können Sie Briefkopf, Kopfzeile der Folgeseiten oder Fußzeile durch eigenes HTML ersetzen und CSS ergänzen:

1. Klicken Sie bei einem Teil auf **Als HTML bearbeiten**. Der Editor beginnt mit dem HTML, das die Anwendung aus Ihren Feldern erzeugt.
2. Ändern Sie es. Tippen Sie `${` für die Liste der Variablen, zum Beispiel `${layout.name}` oder `${images.unterschrift}`.
3. Fehler werden beim Tippen markiert und über den Teilen gezählt. Ein Briefbild mit Fehlern lässt sich nicht speichern.
4. **Zurück zum Formular** verwirft das eigene HTML dieses Teils, **CSS entfernen** das zusätzliche CSS.

![Eigenes HTML der Fußzeile](templates-layout-advanced.png)

<!-- requirement 055, ADR-027 -->

## Vorlagensprache {#language}

Eigenes HTML ist HTML mit einem kleinen Teil von Thymeleaf. Erlaubt sind:

- `th:text="${layout.name}"` – zeigt einen Wert (maskiert, Werte können das Layout also nie verändern);
- `th:if="${layout.logo}"` und `th:unless="${…}"` – zeigt ein Element nur, wenn der Wert vorhanden ist (oder mit `not ${…}`, wenn nicht);
- `th:each="column : ${layout.footerColumns}"` – wiederholt ein Element für jeden Eintrag einer Liste; darin steht `${column.lines}` zur Verfügung; höchstens vier Schleifen dürfen ineinander liegen;
- `th:src="${images.logo}"` an einem `img` – ein Bild aus der Bilderbibliothek;
- `th:class="${…}"` – CSS-Klassen aus einem Wert;
- `[[${layout.name}]]` innerhalb eines Textes.

Verwendet werden können nur Variablen aus der Liste, geschrieben als einfacher Pfad. Nicht erlaubt – und beim Speichern abgelehnt – sind Methodenaufrufe, Berechnungen, Texte in Ausdrücken, andere `th:`-Attribute wie `th:utext`, Skripte, Formulare, Ereignis-Attribute wie `onclick`, Dateien von Internetadressen, `@import` in CSS und Thymeleaf-Kommentare `<!--/* … */-->` (normale HTML-Kommentare `<!-- … -->` sind erlaubt). Bilder werden nur aus der Bilderbibliothek eingebettet.

<!-- ADR-027, decisions 153, 159 -->

## Bilderbibliothek {#images}

Der Reiter **Bilderbibliothek** enthält die Bilder Ihres Briefbilds – das Logo, eine Unterschrift, einen Stempel:

- **Bild hinzufügen**: ein PNG oder JPEG mit höchstens 1 MB und 4.000 × 4.000 Pixeln, mit einem **Namen** aus Kleinbuchstaben und Ziffern (zum Beispiel `logo` oder `unterschrift2`). Standortdaten und andere Metadaten werden entfernt.
- Höchstens 20 Bilder und insgesamt 5 MB.
- In eigenem HTML wird ein Bild als `${images.<name>}` verwendet.
- Ein Bild, das als Logo oder in eigenem HTML verwendet wird, lässt sich nicht löschen; ein Bild, das in eigenem HTML über seinen Namen verwendet wird, lässt sich nicht umbenennen.

![Bilderbibliothek](templates-images.png)

<!-- decision 155 -->

## Dokumentvorlagen {#documents}

Jedes Dokument, das die Anwendung erzeugt – Mahnungen, Abrechnungen, WEG-Dokumente, Protokolle und der Rahmen Ihrer Briefe –, entsteht aus einer Vorlage. Unter **Einstellungen** › **Vorlagen** › **Dokumentvorlagen** sehen Sie alle mit ihrem Status:

- **Mitgeliefert**: Die Vorlage der Anwendung wird verwendet.
- **Geändert**: Ihre eigene Kopie wird verwendet.
- **Neuere Fassung**: Ihre eigene Kopie wird verwendet, aber ein Update brachte eine neuere mitgelieferte Fassung. Mit **Mit mitgelieferter Fassung vergleichen** sehen Sie die Unterschiede nebeneinander, übernehmen, was Sie brauchen, oder setzen zurück.
- **Korrektur nötig**: Ihre Kopie funktioniert mit dieser Version der Anwendung nicht mehr, zum Beispiel weil eine Variable umbenannt wurde. Dokumente dieser Art lassen sich erst wieder erzeugen, wenn sie korrigiert oder zurückgesetzt ist; die Meldung beim Erzeugen nennt die Vorlage.

So ändern Sie eine Vorlage (Administratoren):

1. Klicken Sie auf die Vorlage. Der Editor zeigt die verwendete Vorlage; rechts finden Sie die **Vorschau** mit Beispieldaten in Ihrem Briefbild und die Liste der **Variablen** mit Beschreibungen und Beispielen.
2. Ändern Sie Formulierung, Reihenfolge oder Gestaltung. Texte wie `${text.intro}` kommen aus der Sprachdatei der Anwendung; ersetzen Sie sie durch eigenen Text, um eine Formulierung zu ändern. Beträge, Daten und Anteile berechnet die Anwendung – eine Vorlage zeigt sie nur an.
3. Fehler und fehlende Pflichtinhalte werden beim Tippen markiert. Mit **Vorschau** prüfen Sie das Ergebnis. Eine Vorschau, die länger als 10 Sekunden dauert, wird mit einer Meldung abgebrochen; kürzen Sie die Vorlage oder versuchen Sie es später noch einmal. Speichern bleibt möglich.
4. Klicken Sie auf **Speichern**. Ab jetzt verwenden Dokumente dieser Art Ihre Kopie. **Auf mitgelieferte Fassung zurücksetzen** löscht Ihre Kopie.

![Dokumentvorlagen](templates-documents.png)

![Vorlage ändern mit Vorschau](templates-document-edit.png)

<!-- requirement 056, decisions 156-159 -->

## Liste der Vorlagen {#list}

| Vorlage                               | Wofür                                                                                                      | Pflichtinhalte                                                                                 |
| ------------------------------------- | ---------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------- |
| Brief                                 | Rahmen von Einzel- und Serienbriefen: Betreff und Text der Briefvorlage                                    | Betreff, Text                                                                                  |
| Mahnung                               | Zahlungserinnerung und Mahnungen                                                                           | offene Posten, Gesamtbetrag, Frist                                                             |
| Betriebskostenabrechnung              | Abrechnung der Betriebskosten an den Mieter                                                                | Kostenarten mit Kosten, Schlüsseln und Anteilen, Kosten des Mieters, Vorauszahlungen, Ergebnis |
| Eigentümerabrechnung                  | Abrechnung an den Eigentümer mit Objektbericht                                                             | Übersicht                                                                                      |
| Monatlicher Eigentümerbericht         | Monatsbericht an einen Eigentümer mit Miete, Rückständen, Leerstand, Tickets, Rechnungen und Prüfungen     | Abschnitte, Summen                                                                             |
| Einzelabrechnung (WEG)                | Jahresabrechnung einer Einheit                                                                             | Zeilen, Abrechnungsspitze                                                                      |
| Gesamtabrechnung (WEG)                | Jahresabrechnung der Gemeinschaft mit Vermögensbericht                                                     | Zeilen                                                                                         |
| Einladung zur Versammlung             | Einladung zur Eigentümerversammlung                                                                        | Tagesordnung                                                                                   |
| Protokoll der Versammlung             | Protokoll der Eigentümerversammlung                                                                        | Tagesordnungspunkte mit Ergebnis, Anwesenheit                                                  |
| Beschlusssammlung                     | Alle Beschlüsse der Gemeinschaft                                                                           | Beschlüsse                                                                                     |
| Übergabeprotokoll                     | Protokoll des Ein- oder Auszugs                                                                            | Räume, Zähler, Beteiligte                                                                      |
| Wohnungsgeberbestätigung              | Bestätigung für die Meldebehörde (§ 19 BMG)                                                                | Wohnungsgeber, Vorgang, Datum, Anschrift, Personen                                             |
| Mietvertrag (Deutschland)             | Wohnraummietvertrag mit Klauseln (Muster, keine Rechtsberatung)                                            | Vermieter, Mieter, Anschrift, Miete                                                            |
| Mietvertrag (Österreich, Grundgerüst) | Struktur und Daten ohne rechtlich geprüften Text                                                           | Vermieter, Mieter, Anschrift, Miete                                                            |
| Mietvertrag (Schweiz, Grundgerüst)    | Struktur und Daten ohne rechtlich geprüften Text                                                           | Vermieter, Mieter, Anschrift, Miete                                                            |
| Hausordnung                           | Hausordnung einer Liegenschaft aus dem Muster (keine Rechtsberatung)                                       | Themen                                                                                         |
| Exposé                                | Inserat mit Bildern, Eckdaten und Energieangaben (§ 87 GEG)                                                | Titel, Eckdaten, Energieangaben                                                                |
| E-Mail mit Dokument                   | Begleittext von E-Mails mit Abrechnung, Mahnung, Protokoll oder Einladung                                  | Text                                                                                           |
| Einladung eines Kollegen              | E-Mail, die einen neuen Benutzer einlädt                                                                   | Link                                                                                           |
| Portaleinladung für Mieter            | E-Mail, die einen Mieter in das Mieterportal einlädt                                                       | Link                                                                                           |
| Portaleinladung für Eigentümer        | E-Mail, die einen Eigentümer in das Eigentümerportal einlädt                                               | Link                                                                                           |
| Portalbenachrichtigung                | E-Mail zu einem neuen Dokument, einer Schadensmeldung oder der Sozialbindung                               | Link                                                                                           |
| Problem mit der Sicherung             | E-Mail an die Administratoren der Installation, wenn Sicherungen fehlschlagen, und als tägliche Erinnerung | Link, Probleme                                                                                 |
| Problem mit der Sicherung behoben     | E-Mail an die Administratoren der Installation, wenn die Sicherungen wieder funktionieren                  | Link, Probleme                                                                                 |
| Benachrichtigung von Mitarbeitenden   | E-Mail mit neuen Benachrichtigungen, sofort oder als tägliche Zusammenfassung                              | Link, Zeilen                                                                                   |
| E-Mail an Bewerber                    | Eingangsbestätigung, Besichtigung, Selbstauskunft, Unterlagen mit persönlichem Link                        | Link                                                                                           |
| Absage an Bewerber                    | Absage ohne Gründe mit Hinweis zur Löschung                                                                | –                                                                                              |

Die Variablen jeder Vorlage stehen neben dem Editor.

## E-Mail-Vorlagen {#emails}

Auch die E-Mails der Anwendung sind Vorlagen, in der Gruppe **E-Mails** der Liste: der Begleittext von E-Mails mit Dokument, die Einladung eines Kollegen, die Portaleinladungen für Mieter und Eigentümer und die Portalbenachrichtigungen.

- Der **Betreff** ist der Text des `<title>`-Elements der Vorlage; der Inhalt wird zum Text der E-Mail (Absätze durch Leerzeilen getrennt).
- Die **Vorschau** zeigt Betreff und Text mit Beispieldaten.
- Portalbenachrichtigungen enden immer mit dem Hinweis, wie man sie im Portal abschaltet; eine Vorlage kann ihn nicht entfernen.
- Briefe, die per E-Mail verschickt werden, verwenden den Text des Briefs selbst; sie haben keine E-Mail-Vorlage.

<!-- requirement 056 -->

## Pflichtinhalte {#required}

Manche Dokumente wirken rechtlich nur mit bestimmten Inhalten. Eine Vorlage ohne die Variablen, die sie tragen, lässt sich nicht speichern:

- **Betriebskostenabrechnung:** Nach der Rechtsprechung (BGH) braucht sie die Gesamtkosten je Kostenart, die Umlageschlüssel, die Berechnung des Anteils des Mieters und den Abzug der Vorauszahlungen; sonst ist die Abrechnung formell unwirksam und eine Nachzahlung kann nicht verlangt werden.
- **Mahnung:** die offenen Posten, der Gesamtbetrag und die Frist.
- **Einladung zur Versammlung:** die Tagesordnung (§ 23 Abs. 2 WEG – Beschlüsse brauchen den in der Einladung angekündigten Gegenstand).
- **Protokoll und Beschlusssammlung:** die Beschlüsse und ihre Ergebnisse (§ 24 Abs. 6 und 7 WEG).
- **Übergabeprotokoll:** Räume, Zählerstände und Beteiligte.
- **Mietvertrag:** Vermieter, Mieter, Anschrift und Miete. Die Klauseln hängen an den Bedingungen `clauses.…` – eine Klausel, die Sie entfernen, fehlt in allen künftigen Verträgen. Die mitgelieferte deutsche Vorlage ist ein Muster aus den gesetzlichen Regeln; lassen Sie sie vor dem ersten Einsatz prüfen.

Dies ist keine Rechtsberatung.

<!-- decision 157 -->

## Sprachen {#languages}

Briefe, Dokumente und E-Mails werden in der **Korrespondenzsprache** des Empfängers geschrieben – Deutsch oder Englisch:

- **Sprache der Organisation** (**Einstellungen** › **Organisation** › **Sprache der Briefe**): gilt für alle Kontakte ohne eigene Sprache und für Einladungen von Kollegen. Voreinstellung: Deutsch.
- **Korrespondenzsprache** eines Kontakts (Kontaktformular, Import und Export): „Sprache der Organisation“, Deutsch oder Englisch. Mieter und Eigentümer können sie im Portalprofil selbst ändern.
- Bei einem Mietvertrag mit mehreren Mietern oder einer Einheit mit mehreren Eigentümern entscheidet die Sprache des **ersten**. Weichen die anderen ab, weist der Briefdialog darauf hin.
- **Brief schreiben:** Der Dialog beginnt in der Sprache des Empfängers und bietet die Vorlagen dieser Sprache an; die Schaltflächen **Deutsch** und **Englisch** wechseln die Sprache, eine mitgelieferte Vorlage wird dabei durch ihr Gegenstück in der anderen Sprache ersetzt. Erzeugt, archiviert und versendet wird nur die angezeigte Sprache. Bei englischen Briefen fügt **Deutsche Fassung beilegen** die deutsche Fassung der mitgelieferten Vorlage als zweites PDF bei und archiviert sie ebenfalls.
- **Mahnungen, Abrechnungen, Protokolle und E-Mails** entstehen automatisch in der Sprache des Empfängers; Serienbriefe und Massenläufe entscheiden je Brief. WEG-Dokumente für die ganze Gemeinschaft (Einladung, Protokoll, Beschlusssammlung, Gesamtabrechnung) werden in der Sprache der Organisation geschrieben, die E-Mails an die Eigentümer in deren Sprache.
- **Vorlagen:** Jede Brief- und Dokumentvorlage gibt es auf Deutsch und Englisch; Ihre eigenen Kopien gelten je Sprache (siehe [Dokumentvorlagen](templates.md#documents)).
- Englische Datumsangaben lauten im Fließtext „15 January 2027“, in Tabellen „15/01/2027“, Beträge „€1,234.56“; wichtige deutsche Rechtsbegriffe stehen in Klammern, zum Beispiel „base rent (Nettokaltmiete)“.

![Brief in der Sprache des Mieters](templates-language.png)

Die englischen Texte der mitgelieferten Vorlagen sind eine Übersetzung ohne rechtliche Prüfung. Lassen Sie sie vor dem ersten Einsatz von einer Person mit englischer Muttersprache und mietrechtlichen Kenntnissen lesen.

<!-- requirement 057, decisions 161-165 -->

## Gut zu wissen {#good-to-know}

- Brieftexte bleiben einfacher Text: Eine Leerzeile beginnt einen neuen Absatz, `**Text**` ist fett, Platzhalter stehen in doppelten geschweiften Klammern. Bedingungen oder Tabellen gibt es nicht.
- Auf dem Handy lassen sich Vorlagen nur ansehen; ändern Sie sie auf einem Tablet oder Computer.
- Strg+Z / Cmd+Z macht eine Änderung rückgängig, die Tabulatortaste rückt eine Zeile ein.
- Schreiben Sie keine personenbezogenen Daten von Mietern oder Eigentümern in Vorlagen; sie werden beim Schreiben eines Briefs über die Platzhalter eingesetzt.
- Funktioniert eigenes HTML des Briefbilds nicht mehr – zum Beispiel weil ein Update eine Variable umbenannt hat –, wird kein Dokument erzeugt, bis ein Administrator es korrigiert hat; die Meldung nennt den Teil des Briefbilds.
- Eine Vorlage, die korrigiert werden muss, hält einen [Massenlauf](bulk-runs.md#run) für Abrechnungsschreiben oder Mieterhöhungsschreiben vor dem ersten Brief an und die Freigabe von Mahnungen, bevor eine Gebühr gebucht wird; die Meldung nennt die Vorlage und ihre Sprache. <!-- requirement 217 -->
- Die Vorlage **Betriebskostenabrechnung** hat seit November 2026 einen neuen Aufbau mit Ergebnis, Positionen, Heizkostenseite und Steuerbescheinigung (siehe [Das Schreiben](utility-statements.md#letter)). Haben Sie die Vorlage vorher geändert, bleibt Ihre Fassung und zeigt **Neuere Fassung**; ihre Variablen gibt es weiterhin.

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

Das deutsche Recht verlangt nicht, dass Schreiben an Mieter oder Eigentümer auf Deutsch sind; ein englischer Brief ist ebenso wirksam. Im Streitfall verhandelt das Gericht jedoch auf Deutsch – für verbindliche Erklärungen (Mieterhöhung, Kündigung, Mahnung vor einer Kündigung, Abrechnungen) kann die einem englischen Brief beigelegte deutsche Fassung daher helfen. Dies ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Briefe und E-Mails](letters.md#templates)
- [Platzhalter](letters.md#placeholders)
- [Organisationseinstellungen](organization-settings.md)
