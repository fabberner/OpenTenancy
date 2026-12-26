# Objektbegehung

Eine regelmäßige Begehung des Gebäudes findet Mängel, bevor Schäden entstehen, und belegt, dass Sie Ihre Verkehrssicherungspflicht wahrnehmen. Die Begehung läuft auf dem Telefon oder Tablet nach einer Checkliste – auch in Kellern und Hinterhöfen ohne Netz. Am Ende wird jeder Mangel zum Ticket, und das Protokoll wird bei der Liegenschaft abgelegt.

![Begehung auf dem Telefon](site-inspection-walk.png)

## Wer darf das? {#permissions}

Administratoren, Verwalter und Sachbearbeiter starten, führen und schließen Begehungen ab. Administratoren ändern die Checklisten. Alle Mitarbeiterrollen lesen die Protokolle.

## Eine Begehung starten {#start}

1. Öffnen Sie die Liegenschaft, Reiter **Prüfplan**, und wählen Sie unter **Objektbegehungen** **Begehung starten**. Enthält der [Prüfplan](inspection-plan.md) eine Prüfung der Art **Objektbegehung**, starten Sie sie auch über deren Menü (⋮); der Abschluss erledigt dann diese Prüfung.
2. Wählen Sie die **Checkliste** und bei mehreren Gebäuden die **Gebäude**.
3. **Begehung starten** lädt die Begehung auf dieses Gerät und öffnet sie. Tun Sie das, solange Sie Netz haben, z. B. im Büro oder vor der Haustür.

Die Checkliste wird beim Start kopiert; spätere Änderungen an der Checkliste wirken sich auf eine laufende Begehung nicht aus.

<!-- decisions 494, 495, 498 -->

## Vor Ort {#walk}

Die Seite zeigt einen Abschnitt nach dem anderen, mit großen Schaltflächen für den Daumen:

- Wählen Sie je Punkt **In Ordnung**, **Mangel** oder **Nicht geprüft**. Ein zweites Tippen nimmt die Auswahl zurück.
- **Notiz und Ort** öffnet eine Notiz; bei einem Mangel außerdem **Gebäude**, **Einheit**, **Ort (z. B. Kellerflur)** und **Priorität**.
- **Foto** öffnet die Kamera. Fotos werden auf 1600 Pixel verkleinert und bleiben auf dem Gerät, bis sie gesendet sind.
- **Mangel hinzufügen** erfasst einen Mangel, der nicht auf der Checkliste steht; er erscheint unter **Weitere Mängel**.
- **Weiter** und **Zurück** oder das Feld **Abschnitt** wechseln zwischen den Abschnitten; der Balken oben zeigt, wie viele Punkte geprüft sind.

Vermeiden Sie Fotos, auf denen Personen zu erkennen sind.

<!-- decisions 494, 496 -->

## Ohne Netz {#offline}

![Offline auf dem Telefon](site-inspection-offline.png)

Solange die Begehung geöffnet ist, wird alles, was Sie eingeben, zuerst auf dem Gerät gespeichert. Ohne Netz zeigt der Hinweis **Offline – auf diesem Gerät gespeichert**, wie viele Fotos warten. Sobald wieder Netz da ist, werden die Eingaben einzeln gesendet, und **Synchronisiert** bestätigt es. Wenn Sie die App schließen, geht nichts verloren: Öffnen Sie die Begehung wieder und machen Sie weiter.

Die Seite öffnet sich auch ohne Netz, wenn die Begehung vorher auf das Gerät geladen wurde – in der installierten Web-App und in den Apps für iPhone, iPad und Android, auch nachdem die App geschlossen war. Öffnen Sie die Installation wie gewohnt: Statt nur **Keine Verbindung zu Ihrer Installation** zeigt die Seite die **Objektbegehungen auf diesem Gerät** mit Objekt, Checkliste, Beginn und den wartenden Fotos. Tippen Sie auf eine, um sie fortzusetzen; **Erneut versuchen** öffnet die Anwendung, sobald die Verbindung wieder da ist.

![Die Objektbegehungen auf diesem Gerät ohne Netz](site-inspection-offline-list.png)

In den Apps für iPhone und iPad geht das, sobald die Installation einmal mit der aktuellen Version der App geöffnet wurde: Die App behält dann eine Kopie der Seite der Objektbegehung (Programmcode, keine Daten). Andere Seiten brauchen eine Verbindung.

<!-- decision 495, ADR-053; requirement 223, decision 643 -->

## Ein anderes Gerät {#device}

Eine laufende Begehung gehört zu einem Gerät. Ein anderes Gerät oder ein anderer Browser zeigt **Läuft auf einem anderen Gerät (iPad von …) seit …**. **Übernehmen** setzt sie dort nach einer Bestätigung fort. Das erste Gerät zeigt dann beim nächsten Sendeversuch **Auf einem anderen Gerät übernommen**; Eingaben, die es noch nicht gesendet hatte, sichern Sie mit **Eingaben herunterladen** (eine Datei mit Eingaben und Fotos) und entfernen sie danach mit **Von diesem Gerät entfernen**.

<!-- decision 495 -->

## Abschließen {#complete}

![Abschließen](site-inspection-complete.png)

Zum Abschließen ist eine Verbindung nötig. Wählen Sie im letzten Abschnitt **Abschließen**:

1. Tragen Sie bei Bedarf **Teilnehmer** und **Wetter** ein; sie erscheinen im Protokoll.
2. Wählen Sie je Mangel **Neues Ticket** (Vorgabe: Titel aus dem Punkt, Beschreibung aus der Notiz, Gebäude oder Einheit, Priorität und Fotos), **Zu Ticket hinzufügen …** (ein offenes Ticket der Liegenschaft erhält einen Kommentar) oder **Kein Ticket**.
3. **Abschließen** legt die Tickets an, erstellt das Protokoll und erledigt eine geplante Objektbegehung der Liegenschaft.

Das Protokoll „Objektbegehung <Liegenschaft> <Datum>“ enthält jeden Punkt mit Ergebnis, Notizen, Orten, Ticketnummern und den Fotos der Mängel. Es wird bei der Liegenschaft als **Protokoll** abgelegt; mit den Eigentümern teilen Sie es wie jedes Dokument. Die Liste **Objektbegehungen** der Liegenschaft öffnet es mit **Protokoll**.

**Begehung abbrechen** im Menü (⋮) löscht eine laufende Begehung mit ihren Fotos.

<!-- decisions 496, 497, 498 -->

## Checklisten {#checklists}

![Checklisten](site-inspection-checklists.png)

**Einstellungen › Vorlagen › Checklisten** listet die Checklisten. Die mitgelieferte **Allgemeine Objektbegehung** umfasst Treppenhaus, Beleuchtung, Türen und Schlösser, Keller, Dach und Dachrinne, Außenanlagen, Spielplatz, Müllplatz sowie Brandschutz und Fluchtwege – auf Deutsch und Englisch. Administratoren ändern eine Checkliste (Abschnitte, Punkte und je Punkt ein Hinweis), legen mit **Kopieren** eine eigene an oder setzen eine mitgelieferte mit **Zurücksetzen** zurück.

<!-- decision 494 -->

## Gut zu wissen {#good-to-know}

- Je Liegenschaft kann nur eine Begehung gleichzeitig laufen.
- Ist der Speicher des Geräts voll, wird ein Foto mit einem Hinweis abgelehnt; die Ergebnisse bleiben erhalten.
- Lehnt der Server die Eingaben endgültig ab (z. B. weil die Liegenschaft inzwischen gelöscht wurde), sagt die Seite es; laden Sie die Eingaben herunter, bevor Sie sie vom Gerät entfernen.
- Fotos auf einem verlorenen Gerät sind personenbezogene Daten, bis sie gesendet sind. Schließen Sie Begehungen zeitnah ab. Beim Abmelden werden die Objektbegehungen vom Gerät entfernt; ist etwas noch nicht gesendet, werden Sie vorher gefragt. Eine automatische Abmeldung behält sie, damit nichts verloren geht.
- Die Desktop-App führt Begehungen nur mit Verbindung durch.
- Eine Hausmeister-Rolle gibt es nicht: Begehungen führen Administratoren, Verwalter oder Sachbearbeiter durch.

<!-- decisions 495, 499, requirement 179 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

Die Verkehrssicherungspflicht (§ 823 BGB) verlangt zumutbare Kontrollen des Gebäudes und der Außenanlagen; ein datiertes Protokoll mit Fotos belegt sie. Wie oft und wie gründlich, hängt vom Gebäude ab – üblich ist zweimal im Jahr. Keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Prüfplan](inspection-plan.md)
- [Tickets](tickets.md)
- [Dokumente](documents.md)
- [Telefon und Tablet](phone-and-tablet.md)
