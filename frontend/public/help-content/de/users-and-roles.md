# Benutzer und Rollen

Administratoren laden Kolleginnen und Kollegen in die Organisation ein und geben ihnen Rollen. Die Rollen bestimmen, was jede und jeder darf; lesen dürfen alle, außer sensible Personendaten.

## Wer darf das? {#permissions}

Nur **Administratoren** laden ein, ändern Rollen und deaktivieren Benutzer.

<!-- decision 70, requirement 022 -->

## Die Liste der Benutzer {#list}

**Einstellungen** › **Benutzer und Zugänge** listet die Benutzer der Organisation mit Name, E-Mail, Rollen, Status, Sprache und letzter Anmeldung sowie die **Offenen Einladungen**. Die **Sprache** ist die Sprache, die der Benutzer für die Anwendung gewählt hat, oder „wie Organisation“; jeder Benutzer wählt sie selbst im Sprachknopf. Suchen Sie nach Name oder E-Mail, filtern Sie nach Rolle und Status, sortieren Sie nach Name, E-Mail, Status oder letzter Anmeldung.

![Benutzer und Rollen](users-and-roles-list.png)

## Kolleginnen und Kollegen einladen {#invite}

1. Klicken Sie auf **Kollegen einladen**, geben Sie die E-Mail-Adresse ein und wählen Sie die Rollen.
2. **Einladung senden**: Die Kollegin oder der Kollege erhält eine E-Mail mit einem Link, der 7 Tage gültig ist.
3. Sie oder er öffnet den Link, registriert sich (mit Bestätigung der E-Mail-Adresse) oder meldet sich an und klickt auf **Beitreten**. Die Anmeldung muss die eingeladene E-Mail-Adresse haben.

- Eine abgelaufene Einladung ist als „Abgelaufen – erneut senden“ gekennzeichnet; **Erneut senden** erzeugt einen neuen Link, **Zurückziehen** macht den Link ungültig. „Einladung nicht zugestellt“ bedeutet, dass die E-Mail nicht ankam: Prüfen Sie die Adresse, ziehen Sie die Einladung zurück und laden Sie neu ein.
- Eine Anmeldung gehört zu genau einer Organisation. Eine E-Mail-Adresse, die schon einem Benutzer einer anderen Organisation gehört, kann nicht eingeladen werden; die Meldung verrät nicht, welche Organisation.

<!-- decision 72 -->

## Rollen {#roles}

| Rolle              | Typischer Einsatz               | Darf                                                  |
| ------------------ | ------------------------------- | ----------------------------------------------------- |
| **Administrator**  | Inhaber des Kontos, IT          | alles, dazu Einstellungen und Benutzer                |
| **Objektbetreuer** | verantwortliche Verwalter       | alle Fachfunktionen einschließlich Freigaben          |
| **Sachbearbeiter** | Assistenz, Auszubildende        | bereitet alles vor, gibt nichts frei                  |
| **Buchhaltung**    | Buchhaltung                     | Zahlungen, Rechnungen, Mahnungen, Abrechnungen, DATEV |
| **Nur lesen**      | Prüfer, Beiräte von Eigentümern | liest alles außer sensiblen Personendaten             |

Eine Person kann mehrere Rollen haben; ihre Rechte ergänzen sich. **Rollen ändern** in der Zeile eines Benutzers ändert sie.

**Alle Rollen:** In einer kleinen Hausverwaltung ist oft eine Person Administrator, Objektbetreuer und Buchhaltung zugleich. Das Kästchen **Alle Rollen** über den Rollen – beim Einladen und unter **Rollen ändern** – setzt Administrator, Objektbetreuer, Sachbearbeiter und Buchhaltung auf einmal. **Nur lesen** gehört nicht dazu, weil es den anderen Rollen nichts hinzufügt. Nehmen Sie eine Rolle wieder heraus, ist **Alle Rollen** nicht mehr gesetzt. Die Liste zeigt solche Benutzer mit dem Chip **Alle Rollen**.

![Rollen beim Einladen](users-and-roles-dialog.png)

<!-- decisions 70, 246; requirement 077 -->

## Die Rechte im Einzelnen {#matrix}

Die Anwendung prüft Rechte, nicht Rollen. Knöpfe, die jemand nicht benutzen darf, werden nicht angezeigt.

<!-- permission-matrix: generated from RolePermissions, checked by HelpPermissionMatrixTest -->

| Recht                                                                                                           | Administrator | Objektbetreuer | Sachbearbeiter | Buchhaltung | Nur lesen |
| --------------------------------------------------------------------------------------------------------------- | :-----------: | :------------: | :------------: | :---------: | :-------: |
| Liegenschaften, Einheiten, Eigentümer, Kontakte, Zähler, Bauteile, Mietverträge, Tickets, Protokolle, Dokumente |       ✓       |       ✓        |       ✓        |      –      |     –     |
| Mieterhöhungen erklären, Zustimmung oder Ablehnung erfassen                                                     |       ✓       |       ✓        |       –        |      –      |     –     |
| Sollstellungen, Zahlungen, Kontoauszugsimport, Rechnungen, Mahnvorschläge                                       |       ✓       |       ✓        |       –        |      ✓      |     –     |
| Mahnungen freigeben, Abrechnungen abschließen, versenden und korrigieren, Vorauszahlungen übernehmen            |       ✓       |       ✓        |       –        |      ✓      |     –     |
| Abrechnungsläufe anlegen und berechnen, Heizung einrichten, Abrechnungsschreiben                                |       ✓       |       ✓        |       ✓        |      ✓      |     –     |
| Zählerstände                                                                                                    |       ✓       |       ✓        |       ✓        |      ✓      |     –     |
| Aufgaben                                                                                                        |       ✓       |       ✓        |       ✓        |      ✓      |     –     |
| Briefe und E-Mails schreiben und senden                                                                         |       ✓       |       ✓        |       ✓        |      ✓      |     –     |
| Briefvorlagen                                                                                                   |       ✓       |       ✓        |       –        |      –      |     –     |
| Briefbild, Bilderbibliothek und Dokumentvorlagen                                                                |       ✓       |       –        |       –        |      –      |     –     |
| Eigene Bankkonten und Mahneinstellungen                                                                         |       ✓       |       –        |       –        |      ✓      |     –     |
| Sensible Personendaten und Dokumente von Kontakten                                                              |       ✓       |       ✓        |       ✓        |      –      |     –     |
| DATEV-Mandanten, Konten und Export                                                                              |       ✓       |       –        |       –        |      ✓      |     –     |
| Änderungsprotokoll und Historie von Datensätzen                                                                 |       ✓       |       ✓        |       –        |      –      |     –     |
| Eine Änderung von Stammdaten aus der Historie rückgängig machen                                                 |       ✓       |       –        |       –        |      –      |     –     |
| Massenläufe starten, anhalten und wiederholen                                                                   |       ✓       |       ✓        |       –        |      ✓      |     –     |
| Ins Portal einladen, Zugangscodes, Dokumente freigeben                                                          |       ✓       |       ✓        |       ✓        |      –      |     –     |
| Portalzugänge deaktivieren                                                                                      |       ✓       |       ✓        |       –        |      –      |     –     |
| WEG-Gemeinschaft, Anteile, Wirtschaftspläne, Versammlungen, Beschlüsse                                          |       ✓       |       ✓        |       ✓        |      –      |     –     |
| Einstellungen der Organisation                                                                                  |       ✓       |       –        |       –        |      –      |     –     |
| Benutzer, Rollen und Einladungen                                                                                |       ✓       |       –        |       –        |      –      |     –     |
| Sicherungsstatus einer eigenen Installation                                                                     |       ✓       |       –        |       –        |      –      |     –     |
| Auswahllisten für Kontakte (Anreden, Titel, häufige Länder)                                                     |       ✓       |       ✓        |       –        |      –      |     –     |
| Kontakte aus CSV oder Excel importieren                                                                         |       ✓       |       ✓        |       ✓        |      –      |     –     |
| Kontaktliste exportieren (sensible Daten nur mit Zugriff auf persönliche Daten)                                 |       ✓       |       ✓        |       –        |      –      |     –     |
| Ende einer Mietpreisbindung bestätigen                                                                          |       ✓       |       ✓        |       –        |      –      |     –     |
| Anfragen aus dem Portal entscheiden, Zählerstände von Mietern freigeben                                         |       ✓       |       ✓        |       ✓        |      –      |     –     |
| Anfragen mit rechtlichen Erklärungen entscheiden (z. B. Untervermietung)                                        |       ✓       |       ✓        |       –        |      –      |     –     |
| Prozesse starten, erledigen und abbrechen                                                                       |       ✓       |       ✓        |       ✓        |      ✓      |     –     |
| Prozessvorlagen und Zeitpläne                                                                                   |       ✓       |       ✓        |       –        |      –      |     –     |
| Verkäufe erfassen und rückgängig machen (Eigentümerwechsel)                                                     |       ✓       |       ✓        |       –        |      –      |     –     |
| Finanzierungsdaten: Kredite, Steuerübersicht, Finanzauswertung                                                  |       ✓       |       ✓        |       –        |      ✓      |     ✓     |
| Auswertungen und Listen exportieren (Excel, CSV)                                                                |       ✓       |       ✓        |       –        |      ✓      |     –     |
| Dokumenteneingang aus Paperless-ngx sehen und Dokumente ignorieren                                              |       ✓       |       ✓        |       ✓        |      ✓      |     –     |
| Bitte um eine Spende an das Projekt sehen (wenn sie eingeschaltet ist)                                          |       ✓       |       ✓        |       –        |      –      |     –     |

<!-- /permission-matrix -->

Lesen – Listen, Seiten, Dokumente von Liegenschaften und Mietverträgen, Abrechnungen – darf jede Rolle.

<!-- decision 71 -->

## Benutzer deaktivieren {#deactivate}

Wer die Organisation verlässt, wird **deaktiviert**, nie gelöscht: Der Name bleibt in Verläufen und im Änderungsprotokoll erhalten. Ein deaktivierter Benutzer kann die Anwendung spätestens nach einer Minute nicht mehr nutzen. **Wieder aktivieren** holt ihn zurück.

- Sich selbst kann man nicht deaktivieren.
- Der letzte aktive Administrator kann weder deaktiviert werden noch die Rolle Administrator verlieren.
- Beim Deaktivieren wird das Profilbild des Benutzers gelöscht. Ein unpassendes Bild entfernt ein Administrator mit **Bild entfernen** in der Zeile des Benutzers, ohne zu deaktivieren (siehe [Profilbild](getting-started.md#profile-picture)).

<!-- decision 73 -->

## Zuständiger Benutzer einer Liegenschaft {#responsible}

Für jede Liegenschaft können Sie eine zuständige Person benennen. Das schränkt den Zugriff nicht ein; es dient dem Filter **Meine Liegenschaften** und den Aufgaben, die die Anwendung anlegt (siehe [Liegenschaften und Gebäude](properties.md#responsible)).

<!-- decision 74 -->

## Verwandte Kapitel {#related}

- [Erste Schritte](getting-started.md#roles)
- [Änderungsprotokoll](audit-log.md)
