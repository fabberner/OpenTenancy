# Erste Schritte

Diese Hilfe beschreibt alle Funktionen von OpenTenancy – für private Vermieter ebenso wie für Hausverwaltungen. Jedes Kapitel erklärt, wofür eine Funktion da ist, wer sie nutzen darf, wie sie Schritt für Schritt funktioniert und welche Sonderfälle und Regeln gelten.

> **Tipp:** Viele Seiten haben neben ihrem Titel einen **?**-Knopf. Er öffnet den passenden Abschnitt dieser Hilfe.

Die Anwendung läuft auf zwei Arten: auf einem **Server oder NAS**, den alle in Ihrer Organisation mit dem Browser oder der Desktop-App erreichen, mit dem Portal für Mieter und Eigentümer (siehe [Installation und Betrieb](installation-and-operation.md)); oder als **Desktop-App auf einem Computer**, ohne Server und ohne Portal (siehe [Desktop-App auf diesem Computer](desktop-local.md)). Die Funktionen der Verwaltung sind dieselben.

Eine neue Hausverwaltung richtet ihr Administrator mit dem [Einrichtungsassistenten](setup.md) ein. <!-- requirement 154 -->

## An- und Abmelden {#login}

Sie melden sich mit Ihrem Benutzernamen oder Ihrer E-Mail-Adresse und Ihrem Passwort an. Die Anmeldeseite gehört zum zentralen Anmeldedienst Ihrer Installation; nach der Anmeldung kehren Sie automatisch in die Anwendung zurück. Hinter der Anmeldung steht eine gezeichnete Straße in den Farben der Anwendung: tagsüber hell mit Sonne und Wolken, nach Sonnenuntergang dunkel mit Mond, Sternen und erleuchteten Fenstern. <!-- requirements 139, 149 -->

![Anmeldeseite](getting-started-login.png)

- **Abmelden** können Sie mit dem Knopf oben rechts in der Werkzeugleiste.
- Solange Sie angemeldet bleiben, wird die Sitzung im Hintergrund verlängert; während der Arbeit müssen Sie sich nicht erneut anmelden.
- **Automatische Abmeldung:** Nach 30 Minuten ohne Aktivität (Tastatur, Klicken, Berühren des Bildschirms oder Scrollen) werden Sie abgemeldet; Ihr Administrator kann die Zeit ändern. Eine Minute vorher warnt ein Fenster mit einem Countdown: **Angemeldet bleiben** behält Ihre Anmeldung, **Jetzt abmelden** beendet sie. Nicht gespeicherte Änderungen gehen bei der Abmeldung verloren. Arbeit in einem anderen Tab der Anwendung zählt ebenfalls.
- Nach dem Abmelden sehen Sie gleich wieder die Anmeldeseite. Nach einer automatischen Abmeldung führt die nächste Anmeldung zurück auf die Seite, auf der Sie waren, und ein Hinweis nennt den Grund. <!-- requirement 149 -->
- Kolleginnen und Kollegen kommen per Einladung eines Administrators in Ihre Organisation (siehe [Rollen](getting-started.md#roles)). Mieter und Eigentümer haben ein eigenes Portal und sehen den Bereich der Verwaltung nie.

<!-- requirement 022, decision 72; ADR-003; requirement 113, decisions 309, 336, 337 -->

## Der Bildschirm im Überblick {#layout}

![Übersicht mit Menü](getting-started-dashboard.png)

- **Werkzeugleiste** (oben): Der Menüknopf blendet das Menü ein und aus; der Name der Anwendung führt zur **Übersicht**; der Sprachknopf mit der Flagge der aktuellen Sprache wechselt zwischen Deutsch und Englisch; daneben Ihr Bild und Ihr Name, die Ihr Menü öffnen (**Profilbild**, **Darstellung**, **Über**), und die Abmeldung.
- **Menü** (links): die Bereiche Ihrer täglichen Arbeit. Unter dem Strich finden Sie **Einstellungen** und – als letzten Eintrag – **Hilfe**. Auf Smartphones liegt das Menü über der Seite: Der Menüknopf öffnet es, und es schließt sich, wenn Sie einen Eintrag wählen.
- **Übersicht** (Startseite): die wichtigsten Kennzahlen – Leerstand, offene Posten, zu prüfende Zahlungen, Tickets, Aufgaben und die Fristen der nächsten 60 Tage. Jede Kachel führt zur Liste dahinter.

### Das Menü {#menu}

Das Menü gliedert die Bereiche Ihrer täglichen Arbeit unter vier Überschriften. Einträge, die mehrere Seiten zusammenfassen, zeigen sie als Reiter oben auf der Seite, z. B. **Kommunikation** mit **Posteingang**, **Korrespondenz** und **Sendungen**; die Adressen der Seiten bleiben gleich.

| Gruppe                          | Eintrag            | Was Sie dort finden                                                                                                                            |
| ------------------------------- | ------------------ | ---------------------------------------------------------------------------------------------------------------------------------------------- |
| **Bestand**                     | **Liegenschaften** | Liegenschaften mit Gebäuden, Einheiten, Eigentümern, Zählern, Bauteilen und – bei Eigentümergemeinschaften – der WEG-Verwaltung                |
|                                 | **Kontakte**       | Personen und Firmen: Mieter, Eigentümer, Handwerker und weitere Kontakte                                                                       |
|                                 | **Mietverträge**   | Reiter **Mietverträge** (Miete, Kaution, Sollstellungen, Mietanpassungen, Übergabeprotokolle) und **Wiedervermietung** (Inserate, Bewerbungen) |
| **Betrieb**                     | **Anliegen**       | Reiter **Tickets** (Schadensmeldungen und Reparaturen mit Handwerkeraufträgen) und **Anfragen** (Anfragen aus dem Portal)                      |
|                                 | **Aufgaben**       | Reiter **Aufgaben** (Ihre Aufgaben und die für Fristen angelegten) und **Prozesse** (laufende Prozesse mit ihren Schritten)                    |
|                                 | **Kalender**       | Termine der Organisation                                                                                                                       |
|                                 | **Instandhaltung** | Reiter **Prüfplan** (gesetzlich vorgeschriebene Prüfungen) und **Dienstleisterverträge** (Verträge mit Dienstleistern)                         |
| **Kommunikation und Dokumente** | **Kommunikation**  | Reiter **Posteingang** (E-Mails der verbundenen Postfächer), **Korrespondenz** (versendete Briefe und E-Mails) und **Sendungen** (ans Portal)  |
|                                 | **Dokumente**      | Alle Dokumente Ihrer Organisation mit Suche und Filtern sowie der Paperless-ngx-Eingang                                                        |
| **Finanzen**                    | **Buchhaltung**    | Zahlungen, Bankkonten und Kontoauszugsimport, Mahnwesen, Lastschriften, Rechnungen, Nebenkostenabrechnungen                                    |
|                                 | **Auswertungen**   | Kennzahlen und Listen zu Vermietung, Leerstand und Finanzen                                                                                    |
| _Unter dem Strich_              | **Einstellungen**  | Organisation, Benutzer und Zugänge, Vorlagen, Listen (Kostenarten), Betrieb (Sicherung, Änderungsprotokoll) – als Reiter                       |
|                                 | **Hilfe**          | diese Dokumentation                                                                                                                            |

<!-- decision 541 -->

### Sprache {#language}

Die Anwendung und diese Hilfe gibt es auf Deutsch und Englisch. Sie wechseln die Sprache mit dem Sprachknopf in der Werkzeugleiste. Die Wahl wird bei Ihrem Benutzer gespeichert und gilt auf jedem Gerät und in jedem Browser, auch für die Anmeldeseite. Solange Sie keine Sprache gewählt haben, zeigt die Anwendung die zuletzt in diesem Browser gewählte Sprache, sonst die Sprache Ihrer Organisation. Briefe und E-Mails richten sich nicht nach Ihrer Sprache, sondern nach der Korrespondenzsprache des Empfängers; siehe [Sprachen](templates.md#languages).

<!-- decision 261, requirement 087 -->

### Darstellung (heller und dunkler Modus) {#appearance}

Ihr Menü oben rechts (Ihr Name) bietet unter **Darstellung** drei Möglichkeiten; die aktuelle hat einen Haken:

- **Systemeinstellung** (Standard): Die Anwendung ist hell oder dunkel wie Ihr Computer, Tablet oder Smartphone.
- **Hell** oder **Dunkel**: immer diese Darstellung, unabhängig von der Einstellung des Geräts.

Die Wahl wird in Ihrem Browser gespeichert – ein Smartphone kann also dunkel sein und der Bürocomputer hell. Unterschriften werden immer auf Weiß gezeichnet, PDFs und Ausdrucke bleiben hell.

![Die Übersicht im dunklen Modus](getting-started-appearance-dark.png)

<!-- decision 151 -->

## So sind die Seiten aufgebaut {#pages}

Jede Seite – eine Liste wie **Mietverträge** ebenso wie ein Datensatz, etwa Liegenschaft, Einheit, Mietvertrag, Kontakt, Ticket, Anliegen oder Abrechnung – ist gleich aufgebaut:

- **Ganz oben der Weg zurück:** „← Liegenschaften“ führt zur Liste. Wo Datensätze ineinander liegen, steht ein Pfad wie **Liegenschaften › Wohnanlage Lindenhof › WE 01**; jeder Teil ist ein Link.
- **Darunter der Titel** mit Bild, Status (zum Beispiel „Aktiv“ oder „Archiviert“) und **?** für die Hilfe.
- **Rechts die Aktionen** der Seite, zum Beispiel **Bearbeiten** oder **Brief schreiben**; die wichtigste Aktion ist farbig hervorgehoben. Höchstens drei Aktionen stehen dort; weitere – und immer **Archivieren** und **Löschen** – finden Sie hinter den drei Punkten (**Weitere Aktionen**). Auf dem Smartphone stehen die Aktionen in einer Zeile unter dem Titel; außer der wichtigsten zeigen sie nur ihr Symbol.
- **Ansichten** wie Tabelle oder Kacheln, Liste oder Board, Monat oder Woche wählen Sie rechts in der Zeile mit Suche und Filtern.
- **Darunter**, wer den Datensatz angelegt und zuletzt geändert hat, und – für Administratoren und Objektbetreuer – **Historie**.
- **Auf der Übersicht** stehen die Karten nebeneinander, so viele, wie die Breite des Bildschirms zulässt; die Bezeichnungen haben in allen Karten dieselbe Breite. Tabellen nutzen die ganze Breite.
- **Leere Abschnitte** sagen, dass noch nichts da ist, und bieten – wenn Sie es dürfen – gleich den passenden Knopf an.

Verweise auf andere Datensätze (eine Liegenschaft, ein Mieter, ein Vertrag) sind farbig; ein Klick öffnet den Datensatz.

### Status und Hinweise {#status}

Ein **Status** steht überall in einem kleinen farbigen Feld, und die Farbe bedeutet auf jeder Seite dasselbe:

| Farbe | Bedeutung                            | Beispiele                                 |
| ----- | ------------------------------------ | ----------------------------------------- |
| Grün  | erledigt, in Kraft, eingegangen      | Aktiv, Erledigt, Bezahlt, Vermietet       |
| Blau  | läuft, geplant, wartet auf andere    | Neu, In Bearbeitung, Geplant, Eingegangen |
| Gelb  | braucht Aufmerksamkeit               | Wartet, Endet, Frist naht                 |
| Rot   | fehlgeschlagen oder fehlt            | Fehlgeschlagen, Überfällig, Abgelehnt     |
| Grau  | vorbei oder ohne Bedeutung für heute | Entwurf, Beendet, Storniert               |

Der Text steht immer dabei – die Farbe ist nur eine Hilfe. Zeigen Sie auf einen Status – oder tippen Sie ihn an –, um zu sehen, was er bedeutet. <!-- requirement 221, decision 633 --> **Hinweise** auf einer Seite stehen in einem Kasten mit Symbol: blau für eine Information, gelb für eine Warnung, rot nur, wenn etwas fehlgeschlagen ist oder Sie erst etwas tun müssen. Tabellen ohne Einträge zeigen das in der ersten Zeile.

<!-- requirement 133, requirement 191 (decisions 557–559) -->

## Profilbild {#profile-picture}

Ihr Menü oben rechts (Ihr Name) › **Profilbild** hinterlegt ein Bild von Ihnen. Ihre Kolleginnen und Kollegen sehen es neben Ihrem Namen – in der Werkzeugleiste, der Benutzerliste, bei Aufgaben und Anfragen; ohne Bild sehen sie Ihre Initialen.

1. Klicken Sie auf **Bild wählen** und wählen Sie eine JPEG-, PNG-, GIF- oder WebP-Datei bis 5 MB.
2. Verschieben Sie das Bild mit der Maus, dem Finger oder den Pfeiltasten und vergrößern Sie es mit dem Schieberegler (oder + und -), bis Ihr Gesicht den Kreis füllt.
3. Klicken Sie auf **Speichern**. **Bild entfernen** nimmt es wieder heraus.

- Das Bild wird als kleines Quadrat (256 × 256 Pixel) gespeichert; Standort-, Kamera- und andere Daten des Fotos werden entfernt.
- Alle Mitarbeitenden Ihrer Organisation sehen es, auch Buchhaltung und Nur-Lesen. Mieter und Eigentümer im Portal sehen keine Bilder von Mitarbeitenden: Antworten Ihrer Verwaltung erscheinen in deren Namen.
- Administratoren können das Bild eines anderen Benutzers entfernen (siehe [Benutzer und Rollen](users-and-roles.md#deactivate)); das Bild eines deaktivierten Benutzers wird gelöscht.

<!-- requirement 112, decisions 310, 332-335, 342 -->

## Zwei-Faktor-Anmeldung {#two-factor}

Mit der Zwei-Faktor-Anmeldung fragt OpenTenancy zusätzlich zum Passwort einen sechsstelligen Code aus einer Authenticator-App auf Ihrem Handy ab. Wer Ihr Passwort kennt, kann sich trotzdem nicht anmelden. Empfohlen für alle, die Bankdaten und persönliche Daten von Mietern und Eigentümern sehen.

![Das Benutzermenü mit Zwei-Faktor-Anmeldung](getting-started-two-factor.png)

1. Installieren Sie eine Authenticator-App auf Ihrem Handy, zum Beispiel FreeOTP, Google Authenticator oder Microsoft Authenticator.
2. Öffnen Sie Ihr Menü oben rechts (Ihr Name) › **Zwei-Faktor-Anmeldung**. Die Seite Ihres Logins öffnet sich in einem neuen Tab.
3. Klicken Sie unter **Zwei-Faktor-Authentifizierung** › **Authenticator-Anwendung** auf **Authenticator-Anwendung einrichten**, scannen Sie den QR-Code mit der App und geben Sie den angezeigten Code ein.
4. Ab der nächsten Anmeldung fragt OpenTenancy nach dem Passwort den aktuellen Code der App ab.

- Jede und jeder entscheidet selbst; niemand wird dazu verpflichtet. Mieter und Eigentümer richten sie im Portal genauso ein.
- Auf derselben Seite entfernen Sie die App wieder oder richten ein neues Handy ein. Ist das Handy verloren, entfernt ein Administrator der Installation den zweiten Faktor in der Keycloak-Konsole.
- Die Desktop-App hat keine Zwei-Faktor-Anmeldung: Sie läuft auf einem Rechner mit eigenen Logins.

<!-- requirement 188, decision 551 -->

## Tour {#tour}

Nach Ihrer ersten Anmeldung bietet die Anwendung eine Tour an: **Tour starten**, **Jetzt nicht** (bei der nächsten Anmeldung erneut angeboten) oder **Nicht mehr anzeigen**. Die Tour führt einmal durch alle Hauptseiten, in der Reihenfolge des Menüs: Übersicht, Liegenschaften und eine Liegenschaft, Kontakte, ein Mietvertrag, Buchhaltung, Nebenkostenabrechnungen, Tickets, Briefe, Aufgaben, Hilfe – Administratoren zusätzlich die Einstellungen. Die Tour öffnet die Seiten selbst, bei Detailseiten den ersten Eintrag der Liste.

![Ein Schritt der Tour](getting-started-tour.png)

- **Weiter** und **Zurück** wechseln zwischen den Schritten; die Anzeige nennt die Seite und den Schritt, zum Beispiel „Buchhaltung · 18 von 31“. **Nächste Seite** springt über die übrigen Schritte einer Seite, × beendet die Tour.
- **Fortsetzen:** Beenden Sie die Tour unterwegs, bietet die Hilfe oben **Tour bei … fortsetzen** an; **Tour starten** beginnt von vorn.
- Die Tour zeigt nur, was Sie sehen: Schritte zu Schaltflächen, die Ihre Rolle nicht hat, oder zu Bereichen ohne Daten entfallen.
- Jeder Start verwendet die Darstellung Ihres aktuellen Bildschirms: am Computer neben dem hervorgehobenen Element, am Tablet darunter oder darüber und am Smartphone am unteren Bildschirmrand, wobei für seine Schritte das Menü geöffnet wird. Drehen Sie das Gerät oder ändern Sie die Fenstergröße, setzt die Tour beim selben Schritt fort.
- Beendete Touren werden für Ihren Benutzer gespeichert, sodass die Tour auch auf einem anderen Gerät nicht erneut angeboten wird.

<!-- requirement 052, decision 149; requirement 140, decision 370 -->

### Touren der Seiten {#page-tours}

Wer nur eine Seite kennenlernen möchte, wählt oben in der Hilfe **Touren der Seiten**: eine Liegenschaft, ein Mietvertrag, **Buchhaltung**, ein Lauf der Nebenkostenabrechnung, **Tickets**, **Korrespondenz** oder **Einstellungen**. Die Tour öffnet zuerst die Seite. Das **?** neben einem Seitentitel öffnet direkt das passende Kapitel der Hilfe.

![Die Touren der Seiten in der Hilfe](getting-started-page-tour.png)

<!-- requirement 127, decision 359; requirement 140 -->

## Listen {#lists}

Die meisten Bereiche beginnen mit einer Liste.

![Liste mit Suche und Filter](getting-started-list.png)

- **Suche:** Tippen Sie in das Suchfeld über der Liste; die Liste aktualisiert sich nach einer kurzen Pause. Das **×** im Feld löscht die Suche.
- **Filter:** Die Knöpfe neben dem Suchfeld filtern die Liste, zum Beispiel **Status** oder **Liegenschaft**. Klicken Sie darauf und wählen Sie einen Wert; manche Filter erlauben mehrere Werte gleichzeitig (zum Beispiel „Aktiv“ und „Zukünftig“). Ein aktiver Filter zeigt seinen Wert und hat ein **×** zum Entfernen. Zeiträume bieten „Dieser Monat“, „Letzter Monat“, „Dieses Jahr“, „Letztes Jahr“ oder einen **Eigenen Zeitraum …** mit zwei Daten.
- **Filter zurücksetzen** entfernt die Suche und alle Filter auf einmal (Listen mit einem voreingestellten Filter, etwa Belege mit Status „Erfasst“, kehren zu ihm zurück).
- **Sortieren:** Klicken Sie auf einen Spaltentitel; ein zweiter Klick kehrt die Reihenfolge um. Der Pfeil zeigt die aktuelle Reihenfolge.
- **Gekürzte Texte und ausgegraute Knöpfe:** Ein Text, der mit „…“ endet, erscheint vollständig, wenn Sie darauf zeigen (oder ihn auf dem Telefon antippen). Ein ausgegrauter Knopf sagt beim Darauf-Zeigen, warum er noch nicht geht – außer das Formular zeigt es, etwa ein fehlendes Pflichtfeld. <!-- requirement 221 -->
- **Seiten:** Hat eine Liste mehr als eine Seite, wählen Sie unter ihr die Seite und die Anzahl der Zeilen pro Seite.
- **Aktionen einer Zeile:** Die häufigste Aktion steht als Symbol am Ende der Zeile; die übrigen – und immer **Löschen** – finden Sie hinter den drei Punkten (**Weitere Aktionen**). <!-- decision 567 -->
- Ein Klick irgendwo in eine Zeile öffnet den Datensatz; mit Strg oder Cmd (oder der mittleren Maustaste) in einem neuen Tab. Knöpfe in einer Zeile behalten ihre eigene Aktion.
- **Links und „Zurück“:** Suche, Filter, Sortierung und Seite stehen in der Adresse des Browsers. Neu laden behält sie, der **Zurück**-Knopf des Browsers führt zum vorherigen Filter, und Sie können die Adresse einer Kollegin schicken, um dieselbe Liste zu zeigen.

<!-- decision 131 -->

## Formulare und Speichern {#forms}

Ein kurzer Hinweis unter einem Feld sagt, wofür es da ist; der Knopf **i** am Ende mancher Felder zeigt die ganze Erklärung – beim Darüberfahren, mit der Tastatur (Tab) oder durch Antippen auf dem Smartphone. Knöpfe, die nur ein Symbol zeigen, nennen ihre Aktion, wenn Sie auf sie zeigen.

- Pflichtfelder sind gekennzeichnet; ungültige Eingaben erklärt die Anwendung direkt unter dem Feld.
- Datumsangaben geben Sie als Tag, Monat und Jahr ein – 15.03.2030 – oder wählen sie im Kalender hinter dem Kalendersymbol des Feldes. In Monatsfeldern wie dem Buchhaltungsbeginn wählen Sie zuerst das Jahr, dann den Monat.
- **Speichern** übernimmt die Änderungen; eine kurze Meldung unten am Bildschirm bestätigt das. Bestätigungen verschwinden nach 4 Sekunden, Fehler und Hinweise nach 8, Meldungen mit einer Schaltfläche wie **Neu laden** nach 10 Sekunden. <!-- decision 555 -->
- **Nichts geht verloren:** Schließen Sie einen Dialog mit geänderten Eingaben (**Abbrechen**, Esc oder ein Klick daneben) oder verlassen Sie eine Einstellungsseite mit ungespeicherten Änderungen, fragt die Anwendung **Änderungen verwerfen?** – mit **Weiter bearbeiten** bleiben Sie im Formular. Auch beim Schließen des Browser-Tabs warnt der Browser. <!-- requirement 138 -->
- Hat inzwischen jemand anderes denselben Datensatz geändert, überschreibt die Anwendung diese Änderungen nicht. Sie sehen die Meldung „Der Datensatz wurde inzwischen von jemand anderem geändert“ – wählen Sie **Neu laden** und nehmen Sie Ihre Änderungen erneut vor.
- Manche Änderungen sind in einem bestimmten Zustand nicht möglich, zum Beispiel an einer archivierten Liegenschaft. Die Meldung sagt Ihnen, was zuerst zu tun ist.

![Ein Datumsfeld mit Kalender](getting-started-date-picker.png)

<!-- ADR-013 -->

## Rollen: wer was darf {#roles}

Jede Kollegin und jeder Kollege hat eine oder mehrere Rollen; mehrere Rollen ergänzen sich. Knöpfe, die Sie nicht benutzen dürfen, werden nicht angezeigt.

| Rolle              | Darf                                         |
| ------------------ | -------------------------------------------- |
| **Administrator**  | alles, dazu Einstellungen und Benutzer       |
| **Objektbetreuer** | alle Fachfunktionen einschließlich Freigaben |
| **Sachbearbeiter** | bereitet alles vor, gibt nichts frei         |
| **Buchhaltung**    | Zahlungen, Belege, Mahnungen, Abrechnungen   |
| **Nur lesen**      | liest alles außer sensiblen Personendaten    |

„Freigaben“ sind die Schritte mit rechtlicher Wirkung, zum Beispiel eine Mieterhöhung erklären, Mahnungen freigeben oder eine Nebenkostenabrechnung abschließen. Sachbearbeiter bereiten sie vor, Objektbetreuer oder Administratoren geben sie frei.

<!-- decisions 70, 71 -->

## Erste Schritte einer neuen Organisation {#first-steps}

1. **Einstellungen:** Prüfen Sie den Namen Ihrer Organisation, den Absendernamen für Briefe und E-Mails und – wenn Sie bestehende Mietverträge übernehmen – den Buchhaltungsbeginn. Ihre Bankkonten erfassen Sie unter **Buchhaltung** › **Einnahmen** › **Zahlungen** › **Bankkonten**.
2. **Liegenschaft:** Legen Sie die Liegenschaft an; das erste Gebäude entsteht mit derselben Adresse. Ergänzen Sie die Einheiten (Wohnungen, Gewerbeeinheiten, Stellplätze …) mit ihren Flächen. Viele Liegenschaften auf einmal kommen am schnellsten aus einer Datei: siehe [Liegenschaften importieren](properties.md#import).
3. **Kontakte:** Erfassen Sie Eigentümer und Mieter.
4. **Eigentümer:** Ordnen Sie die Eigentümer der Liegenschaft oder einzelnen Einheiten zu.
5. **Mietvertrag:** Legen Sie den Mietvertrag mit Mietern, Einheiten, Miete und Kaution an und aktivieren Sie ihn. Die Anwendung erzeugt nun die monatlichen Sollstellungen.
6. **Zahlungen:** Importieren Sie Ihre Kontoauszüge; eingehende Mieten werden den Mietverträgen zugeordnet.

Danach geht es weiter mit Mahnwesen, Nebenkostenabrechnungen, Tickets und Briefen – jeweils in einem eigenen Kapitel beschrieben.

## Personenbezogene Daten {#privacy}

Die Anwendung speichert personenbezogene Daten von Mietern, Eigentümern und Handwerkern. Bitte beachten Sie:

- Sensible Felder (Geburtsdatum und -ort, Staatsangehörigkeit, Ausweisnummer) sehen nur Administratoren, Objektbetreuer und Sachbearbeiter.
- Benachrichtigungen per E-Mail enthalten einen kurzen Text und einen Link; die Einzelheiten stehen in der Anwendung. Briefe und Abrechnungen, die Sie per E-Mail senden, enthalten ihren Text und PDF-Anhänge und damit personenbezogene Daten; E-Mails sind meist nicht durchgehend verschlüsselt.
- Kontakte werden nicht automatisch gelöscht oder anonymisiert: Nicht mehr benötigte Kontakte löschen Sie selbst, siehe [Kontakte](contacts.md#good-to-know).

<!-- decisions 10, 11, 62, 85 -->

## Über diese Hilfe {#about}

Diese Hilfe ist keine Rechtsberatung. Wo sie ein Gesetz nennt (zum Beispiel § 556 BGB), erklärt sie, wie die Anwendung die Regel umsetzt. Das Kapitel [Neuigkeiten](whats-new.md) listet die Änderungen der Anwendung; das [Glossar](glossary.md) übersetzt die Fachbegriffe.

## Lizenzen {#licenses}

Die Anwendung ist freie Software unter der GNU Affero General Public License 3.0 (AGPL-3.0): Copyright © 2026 Fabian Berner. Sie dürfen sie nutzen, ändern und weitergeben; wer eine geänderte Version anderen über das Netz anbietet, muss ihnen den geänderten Quelltext zugänglich machen (siehe [Version, Lizenz und Quelltext](installation-and-operation.md#license)). Sie verwendet Komponenten anderer Urheber – Bibliotheken, Schriftarten und Dienste – unter deren eigenen Lizenzen. **Lizenzen** am Ende der Kapitelliste der Hilfe zeigt sie alle mit Version und Lizenz; das Suchfeld findet eine Komponente oder eine Lizenz. Mieter und Eigentümer finden dieselbe Seite in der Hilfe des Portals.

<!-- requirement 050 -->
