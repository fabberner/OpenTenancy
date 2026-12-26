# Einstellungen der Organisation

Die Einstellungen Ihrer Organisation gelten für alle Kolleginnen und Kollegen: Name, Buchhaltungsbeginn und Absender von Briefen und E-Mails. Von hier aus erreichen Sie außerdem die Benutzer, das Änderungsprotokoll, den DATEV-Export, die Kostenarten und die Auswahllisten des Kontaktformulars.

## Wer darf das? {#permissions}

Nur **Administratoren** ändern die Einstellungen der Organisation; alle anderen sehen sie schreibgeschützt mit dem Hinweis „Nur Administratoren können diese Einstellungen ändern“.

<!-- decision 52, requirement 022 -->

## Einstellungen ändern {#settings}

Öffnen Sie **Einstellungen** im Menü.

![Einstellungen der Organisation](organization-settings-page.png)

- **Name:** der Name Ihrer Organisation. Er erscheint in der Anwendung und – wenn Sie keinen Absendernamen eintragen – auf Briefen und E-Mails.
- **Buchhaltungsbeginn:** der erste Monat, für den die Anwendung Miete stellt (siehe [Buchhaltungsbeginn](organization-settings.md#accounting-start)).
- **Briefe und E-Mails:** der **Absendername** auf Briefen und als E-Mail-Absender sowie die **Antwortadresse (Reply-To)**, an die Antworten auf Ihre E-Mails gehen.
- **Sprache der Briefe:** Deutsch oder Englisch – für Kontakte ohne eigene Korrespondenzsprache und für Einladungen von Kollegen (siehe [Sprachen](templates.md#languages)).
- **Diagramme im Eigentümerportal anzeigen:** Eigentümer vermieteter Einheiten sehen die Seite [Entwicklung](portals-staff.md#good-to-know) mit Einnahmen, Ausgaben, Leerstand und Kosten ihrer Einheiten. Standardmäßig eingeschaltet.
- **Briefe im Portal zeigen:** Briefe an Mieter und Kontakte mit Portalzugang erscheinen beim Schreiben in deren Portal. Schalten Sie es aus, bleiben neue Briefe intern; bereits gezeigte Briefe bleiben sichtbar. Standardmäßig eingeschaltet. <!-- requirement 136 -->
- **Erscheinungsbild:** das Farbschema der Anwendung für die ganze Organisation (siehe [Farbschema](organization-settings.md#appearance)).
- **Automatisch abmelden nach:** die Minuten ohne Aktivität, nach denen Mitarbeitende und Portal-Nutzer abgemeldet werden, 5 bis 480; standardmäßig 30 (siehe [An- und Abmelden](getting-started.md#login)).
- Mit **Speichern** übernehmen Sie die Änderungen.

Die Einstellungen sind in Reitern gruppiert; jeder Reiter hat eine eigene Adresse, und Sie sehen nur die Reiter, die Ihre Rolle nutzen darf:

- **Organisation:** das Formular oben.
- **Benutzer und Zugänge:** Benutzer, Rollen und Einladungen (Administratoren, siehe [Benutzer und Rollen](users-and-roles.md#list)).
- **Vorlagen:** das **Briefbild** (Briefkopf, Logo und Fußzeile aller Briefe, siehe [Briefbild](templates.md#layout)), die **Dokumentvorlagen** (siehe [Dokumentvorlagen](templates.md#documents)) die **Prozessvorlagen** (siehe [Prozesse](processes.md#templates)) und die **Checklisten** der Objektbegehungen (siehe [Objektbegehung](site-inspection.md#checklists)).
- **Listen:** die **Auswahllisten** und die **Kostenarten für Nebenkostenabrechnungen**.
- **Betrieb:** der Status der **Sicherung** (Administratoren) und das **Änderungsprotokoll**.

Den **DATEV-Export** finden Sie unter **Buchhaltung**.

## Benachrichtigungen {#notifications}

**Standard-Benachrichtigungen** öffnet die Auswahl je Anlass – E-Mail sofort, tägliche Zusammenfassung oder aus – für alle Benutzer, die nichts anderes gewählt haben. Siehe [Benachrichtigungen](notifications.md#defaults).

## E-Mail {#email}

Der Abschnitt **E-Mail** zeigt Absenderadresse und Mailserver, über den die Anwendung ihre E-Mails versendet – Benachrichtigungen, Einladungen, Erinnerungen und Dokumente aus dem Postausgang. **Test-E-Mail senden** probiert das aus (siehe [Installation und Betrieb](installation-and-operation.md#email)).

Hat Ihre Organisation ein [gemeinsames Postfach](email.md#connect), können Administratoren es unter **E-Mails der Anwendung senden über** wählen. Die Auswahl wird sofort gespeichert:

- **Mailserver der Installation:** wie bisher über den Server, den der Betreiber eingetragen hat.
- **Ein gemeinsames Postfach:** Die E-Mails gehen über den Server des Postfachs, mit seiner Adresse als Absender und Ihrem Absendernamen; die Antwortadresse bleibt die oben eingetragene. Die Test-E-Mail nimmt denselben Weg, so sehen Sie sofort, ob das Postfach funktioniert.

Nimmt das Postfach die E-Mails nicht an, werden sie wie üblich erneut versucht und zuletzt als nicht zugestellt markiert; sie weichen nicht auf den Server der Installation aus. Die Übersicht nennt das Postfach bei den [technischen Problemen](installation-and-operation.md#operating-problems). Wird das Postfach entfernt, gilt wieder der Server der Installation.

<!-- requirement 218, decisions 624 and 625 -->

## Paperless-ngx {#paperless}

Nutzt Ihre Verwaltung Paperless-ngx, verbinden Administratoren es im Abschnitt **Paperless-ngx**. Die Verbindung ist freiwillig. Siehe [Paperless-ngx](paperless.md#connect).

<!-- requirement 163, decision 420 -->

## Volltextsuche {#full-text}

Der Abschnitt **Volltextsuche** zeigt, wie viele Dokumente Ihrer Organisation über ihren Text durchsuchbar sind und ob Ihre Installation Text in Scans und Fotos erkennt. Siehe [Volltextsuche](documents.md#full-text).

<!-- requirement 167 -->

## Daten exportieren und importieren {#data}

Unter **Daten exportieren und importieren** nehmen Administratoren alle Daten der Organisation mit – zum Beispiel für ein Archiv, für einen Steuerberater oder für den Umzug in eine andere OpenTenancy-Installation.

![Daten exportieren und importieren](organization-settings-data.png)

1. **Alle Daten exportieren** stellt den Export in die Warteschlange; nach wenigen Sekunden bis Minuten steht er mit **Herunterladen** in der Liste.
2. Die ZIP-Datei enthält je Bereich eine **CSV-Datei** (durch Semikolon getrennt, öffnet in Excel), **alle Dokumente** in Ordnern nach Liegenschaft und Kategorie und die Daten für einen Import. Eine Datei **README.txt** erklärt den Aufbau.
3. Der Export steht **24 Stunden** zum Herunterladen bereit und wird dann gelöscht.

**Export importieren** erscheint, solange die Organisation noch keine Liegenschaften und Kontakte hat – etwa direkt nach der Einrichtung einer neuen Installation. Wählen Sie die ZIP-Datei eines Exports und bestätigen Sie; der Import läuft im Hintergrund, und die Liste zeigt, wie viele Datensätze übernommen wurden. Benutzer und Portalzugänge werden nicht übernommen: Laden Sie Ihre Kollegen und die Mieter und Eigentümer danach neu ein.

Der Import prüft jede Datei an ihrem Inhalt, so wie beim Hochladen. Eine Datei, die kein PDF, Bild, Word- oder Excel-Dokument ist (oder eine E-Rechnung bzw. E-Mail der passenden Kategorie), wird **nur als Download** übernommen: Sie wird in der Anwendung nie angezeigt, und die Liste nennt, wie viele solche Dateien es waren.

**Wenn etwas fehlt,** nennt die Liste es unter dem Export oder Import:

- **Dokumente ohne Datei:** Die Datei fehlt im Speicher Ihrer Installation, etwa nach einer unvollständigen Wiederherstellung. Die Datei **missing-documents.csv** im Export nennt die Dokumente. Laden Sie die Dateien neu hoch oder löschen Sie die Einträge. Bis ein Export alle Dateien findet, steht der Hinweis auch auf der Übersicht.
- **Nicht importierte Datensätze:** Die Liste nennt die betroffenen Bereiche mit den Namen der CSV-Dateien. Vergleichen Sie die Angaben dort und ergänzen Sie sie von Hand.

Schlägt ein Export oder Import fehl, erhalten Sie eine [Benachrichtigung](notifications.md#occasions). Nach einem fehlgeschlagenen Import ist die Organisation weiterhin leer. Wird die Anwendung währenddessen beendet, beginnt der Lauf beim nächsten Start von vorn, aber nur einmal.

Nach einem Import sind veröffentlichte Inserate Entwürfe: Veröffentlichen Sie sie neu, um einen neuen Link zu erhalten. Bewerber werden ohne ihre hochgeladenen Dateien übernommen.

<!-- requirement 155, decisions 408, 409, ADR-048; requirement 188, decision 545; requirement 210, decisions 593–595 -->

## Automatischer Export in einen Ordner {#automatic-export}

OpenTenancy kann denselben Export regelmäßig von selbst in einen Ordner schreiben, zum Beispiel in einen Cloud-Speicher. **Administratoren** richten ihn unter **Daten exportieren und importieren** ein.

![Die Einstellungen des automatischen Exports](organization-settings-automatic-export.png)

1. **Ordner festlegen:** Auf einem Server macht das, wer ihn betreibt, mit `./setup.sh export-folder` (Handbuch der Installation, Kapitel „Automatischer Export in einen Ordner“). In der Desktop-App wählen Sie ihn im Menü **OpenTenancy** › **Ordner für den Export …**; die App startet dafür neu.
2. Klicken Sie auf **Automatischen Export einrichten**, und wählen Sie unter **Wie oft**: täglich, wöchentlich am Sonntag oder monatlich am 1., jeweils um 5:00 Uhr.
3. Legen Sie mit **Aufbewahrte Exporte** fest, wie viele Dateien im Ordner bleiben. Ältere löscht die Anwendung; andere Dateien im Ordner fasst sie nie an.
4. Schalten Sie **Dokumente mitnehmen** aus, wenn die Dateien klein bleiben sollen. Der Export enthält dann alle Daten, aber keine Dokumentdateien; ein Import übernimmt dann auch die Einträge der Dokumente nicht.
5. Vergeben Sie ein **Passwort des Exports**, wenn der Ordner Ihren Rechner verlässt, und klicken Sie auf **Speichern**. Den ersten Export schreibt die Anwendung sofort; die Liste zeigt, ob es geklappt hat.

**Jetzt in den Ordner exportieren** schreibt zwischendurch einen weiteren Export.

- **Geschützte Dateien öffnen:** Der Windows-Explorer kann sie nicht öffnen; verwenden Sie zum Beispiel **7-Zip** (Windows) oder **Keka** (Mac). Darin liegt der Export als weitere ZIP-Datei, damit auch die Namen der Dokumente geschützt sind. Beim **Importieren** fragt die Anwendung nach dem Passwort.
- **Passwort verloren:** Ohne Passwort lassen sich die Dateien nicht öffnen, auch nicht durch uns. Ein neues Passwort gilt nur für neue Dateien.
- **Wenn es nicht klappt** – etwa weil das Laufwerk nicht verbunden oder voll ist –, erhalten alle Administratoren eine [Benachrichtigung](notifications.md#occasions), und die Anwendung versucht es jeden Tag um 5:00 Uhr erneut. Bis es klappt, steht das Problem auf der [Übersicht](installation-and-operation.md#operating-problems). War der Computer zur festgelegten Zeit aus, holt sie den Export nach dem nächsten Start nach.
- **Keine Datensicherung:** Zugänge, das Änderungsprotokoll und Verbindungen wie Postfächer sind nicht enthalten. Behalten Sie die Sicherung Ihrer Installation.
- **Datenschutz:** Der Export enthält personenbezogene Daten. Liegt der Ordner bei einem Cloud-Anbieter, verarbeitet dieser Daten in Ihrem Auftrag; dafür brauchen Sie in der Regel einen Vertrag zur Auftragsverarbeitung (Art. 28 DSGVO). Gelöschte Daten bleiben in älteren Exporten, bis diese gelöscht werden. Dies ist keine Rechtsberatung.

<!-- requirement 206, decisions 583–586, ADR-063 -->

## Farbschema {#appearance}

Unter **Erscheinungsbild** wählen Administratoren die Farben der Anwendung für die ganze Organisation: **Blau** (Standard), **Grün**, **Petrol**, **Violett**, **Weinrot** oder **Graphit**. Jedes Schema bestimmt die Farbe von Schaltflächen, Links, ausgewählten Reitern und Hervorhebungen; die drei kleinen Felder neben dem Namen zeigen die Hauptfarbe, ihre helle Variante und ihre Variante für den Dunkelmodus.

![Farbschemata](organization-settings-appearance.png)

- Das Schema gilt nach **Speichern** – für Sie sofort, für Kolleginnen und Kollegen sowie für das Mieter- und Eigentümerportal beim nächsten Öffnen der Anwendung.
- Hell- und Dunkelmodus wählt weiterhin jeder Benutzer selbst (im Benutzermenü); jedes Schema hat beide. Wer im System mehr Kontrast einstellt, erhält die kontrastreiche Variante des Schemas.
- Jedes Schema ist im Hell- und Dunkelmodus gegen die Kontrastregeln der Barrierefreiheit (WCAG 2.2 AA) geprüft.
- Briefe, PDFs und die Farben von Diagrammen, Einnahmen und Ausgaben ändern sich mit dem Schema nicht.

<!-- requirement 126, decisions 354, 365, 367 -->

## Auswahllisten {#selection-lists}

**Auswahllisten** legt fest, was das Kontaktformular zur Auswahl anbietet. **Administratoren** und **Objektbetreuer** ändern die Listen; alle anderen sehen sie.

- **Anreden:** Haken Sie die Anreden an, die das Formular anbietet – **Herr**, **Frau**, **Divers**, **Keine Angabe**. Mindestens eine bleibt angehakt.
- **Titel:** die akademischen Titel des Feldes **Titel**, zum Beispiel „Dr.“ oder „Prof. Dr.“. Mit **Hinzufügen** ergänzen Sie einen Titel, mit den Pfeilen ändern Sie die Reihenfolge, mit dem Papierkorb entfernen Sie ihn.
- **Bildtypen:** die Typen, die beim Hinzufügen von Bildern angeboten werden. Die eingebauten Typen wie „Außenansicht" werden übersetzt; eigene Typen erscheinen wie eingegeben.
- **Gewerke von Dienstleistern:** die Gewerke des Feldes **Gewerk** bei Dienstleistern, zum Beispiel „Elektro“ oder „Schlüsseldienst“; ergänzt, sortiert und entfernt wie die Titel.
- **Schlagworte von Sendungen:** die Schlagworte, die beim Senden von Dokumenten ans Portal angeboten werden, zum Beispiel „Information“ oder „Wartung“; sie erscheinen wie eingegeben. Siehe [Dokumente ans Portal senden](documents.md#dispatch).
- **Häufige Länder:** die Länder, die in den Feldern **Land** (Adressen) und **Staatsangehörigkeit** oben stehen; alle anderen Länder folgen alphabetisch.

Jede Änderung einer Liste wird sofort gespeichert – ein neuer Titel steht danach gleich im Kontaktformular zur Wahl. Der letzte Eintrag einer Liste lässt sich nicht entfernen.

<!-- requirement 131 -->

![Auswahllisten](organization-settings-selection-lists.png)

Bereits gespeicherte Werte bleiben, wie sie sind: Ein Kontakt, dessen Titel nicht mehr in der Liste steht, behält ihn, und das Formular bietet ihn für diesen Kontakt weiter an.

<!-- decision 130 -->

## Buchhaltungsbeginn {#accounting-start}

Wenn Sie mit der Anwendung beginnen, bestehen Ihre Mietverträge meist schon. Damit nicht jahrelang Miete gestellt wird, die längst bezahlt ist, setzen Sie den Buchhaltungsbeginn auf den ersten Monat, den Sie in der Anwendung verwalten wollen:

- Ab diesem Monat wird die Miete gestellt; frühere Monate bestehender Verträge nicht.
- Bleibt das Feld leer, wird jeder Vertrag ab seinem Beginn gestellt.
- Offene Beträge aus der Zeit davor (zum Beispiel Rückstände) erfassen Sie als einzelne Sollstellungen beim Mietvertrag.
- Eine Nebenkostenabrechnung für einen Zeitraum vor dem Buchhaltungsbeginn zählt für die Monate ohne Sollstellungen die im Mietvertrag vereinbarten Vorauszahlungen.

<!-- decision 34 -->

## Gut zu wissen {#good-to-know}

- Ihre **Bankkonten** erfassen Sie unter **Buchhaltung** › **Einnahmen** › **Zahlungen** › **Bankkonten**, nicht hier, weil sie zu den Zahlungen gehören.
- Die **Mahnstufen**, Gebühren und Fristen legen Sie unter **Buchhaltung** › **Einnahmen** › **Offene Posten und Mahnwesen**, Reiter **Einstellungen**, fest, nicht hier, weil sie zum Mahnwesen gehören; siehe [Mahneinstellungen](dunning.md#settings).
- E-Mails werden über den Mailserver Ihrer Installation versendet – oder über das unter [E-Mail](organization-settings.md#email) gewählte gemeinsame Postfach; die Organisation wählt Absendername und Antwortadresse. E-Mails zur Sicherung der Installation gehen immer über den Server der Installation. E-Mails enthalten außer der Anrede keine personenbezogenen Daten, Dokumente hängen als PDF an.
- Die Daten verschiedener Organisationen sind strikt getrennt: Kolleginnen und Kollegen einer anderen Organisation sehen Ihre Daten nie, auch nicht auf derselben Installation.

<!-- decisions 61, 62; ADR-002, ADR-014 -->

## Verwandte Kapitel {#related}

- [Touren der Seiten](getting-started.md#page-tours) – in der Hilfe unter **Touren der Seiten**: diese Seite in wenigen Schritten
- [Installation und Betrieb](installation-and-operation.md) – Sicherungsstatus und Updates der eigenen Installation
- [Erste Schritte](getting-started.md#first-steps) – die ersten Schritte einer neuen Organisation
- [Liegenschaften](properties.md)
- [Offene Posten und Mahnwesen](dunning.md#settings) – Mahnstufen, Gebühren und Fristen
