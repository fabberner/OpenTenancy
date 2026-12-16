# Einrichtung

Der Einrichtungsassistent führt eine neue Hausverwaltung in vier Schritten zum Start: Angaben der Hausverwaltung, Benutzer, Vorlagen und E-Mail. Danach legen Sie die erste Liegenschaft an oder importieren sie.

## Wer darf das? {#permissions}

Nur **Administratoren**. Andere Rollen sehen den Assistenten nicht.

<!-- requirement 154 -->

## Die Schritte {#steps}

Bei der ersten Anmeldung eines Administrators einer neuen Hausverwaltung öffnet sich der Assistent von selbst. Jeder Schritt zeigt die Formulare, die es auch unter **Einstellungen** gibt; was Sie dort speichern, gilt sofort.

1. **Hausverwaltung:** Name, Absender von Briefen und E-Mails, Sprache der Briefe, Farben. Speichern Sie die Angaben.

   ![Schritt Hausverwaltung](setup-management.png)

2. **Benutzer:** Laden Sie Kolleginnen und Kollegen mit ihrer Rolle ein; sie erhalten eine E-Mail mit einem Link.

   ![Schritt Benutzer](setup-users.png)

3. **Vorlagen:** Das Briefbild mit Logo, Absenderzeile und Fußzeile gilt für alle Briefe. Darunter listet **Standardvorlagen** die mitgelieferten Briefvorlagen in der Sprache Ihrer Briefe, nach Kategorie. Sie sind eingeschaltet; schalten Sie die aus, die Sie nicht brauchen. Eine ausgeschaltete Vorlage wird beim Briefschreiben nicht angeboten, in keiner Sprache; einschalten können Sie sie wieder unter **Korrespondenz** › **Vorlagen**. **Alle Vorlagen ansehen** führt zur Liste.

   ![Die Standardvorlagen im Schritt Vorlagen](setup-templates.png)

4. **E-Mail:** Absender und Server der Installation; **Test-E-Mail senden** schickt Ihnen eine E-Mail. Optional verbinden Sie ein gemeinsames Postfach, zum Beispiel info@…, damit seine E-Mails im Posteingang ankommen (siehe [E-Mail](email.md#connect)). Für den nächsten Schritt ist hier nichts Pflicht.

   ![Schritt E-Mail](setup-email.png)

5. **Fertig:** **Erste Liegenschaft anlegen** oder **Liegenschaft importieren** öffnet das passende Fenster, **Export einer anderen Installation importieren** führt zum [Import](organization-settings.md#data); **Einrichtung abschließen** führt zur Übersicht.

   ![Schritt Fertig](setup-done.png)

**Weiter** markiert einen Schritt als erledigt und öffnet den nächsten. Sie können die Schritte auch über ihre Titel in beliebiger Reihenfolge öffnen.

<!-- decisions 406, 407, 638 -->

## Später weitermachen {#later}

**Später** oben rechts schließt den Assistenten. Bis die Einrichtung abgeschlossen ist, zeigt die **Übersicht** eine Karte mit dem Fortschritt, zum Beispiel „Einrichtung: 2 von 4 Schritten erledigt“, und **Einrichtung fortsetzen**; der Assistent beginnt dann beim ersten offenen Schritt. **Ausblenden** auf der Karte fragt noch einmal nach und schließt die Einrichtung dann ab, wie **Einrichtung abschließen**. Unter **Einstellungen** › **Organisation** öffnet **Einrichtungsassistent öffnen** ihn jederzeit, auch nach dem Abschluss.

<!-- decision 639 -->

## Gut zu wissen {#good-to-know}

- Hausverwaltungen, die es vor dem Assistenten schon gab, gelten als eingerichtet; der Assistent öffnet sich dort nicht von selbst.
- Solange die Einrichtung offen ist, bietet die Anwendung die Tour noch nicht an.
- Den Versanddienst für E-Mails trägt der Betreiber der Installation ein (siehe [Installation und Betrieb](installation-and-operation.md#email)).

## Verwandte Kapitel {#related}

- [Einstellungen der Organisation](organization-settings.md)
- [Benutzer und Rollen](users-and-roles.md)
- [Vorlagen](templates.md)
- [Liegenschaften](properties.md)
