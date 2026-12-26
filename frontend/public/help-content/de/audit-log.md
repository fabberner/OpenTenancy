# Änderungsprotokoll

Das Änderungsprotokoll hält jede Änderung an den Daten Ihrer Organisation fest: wer was wann geändert hat, mit altem und neuem Wert. Es beantwortet Fragen wie „Wer hat die Miete dieses Vertrags geändert?“.

## Wer darf das? {#permissions}

**Administratoren** und **Objektbetreuer** lesen das Änderungsprotokoll und die Historie von Datensätzen mit alten und neuen Werten. **Sachbearbeiter**, **Buchhaltung** und **Nur lesen** sehen auf den Seiten von Liegenschaften, Kontakten, Mietverträgen und Tickets nur, wer den Datensatz angelegt und zuletzt geändert hat und wann ([Angelegt und zuletzt geändert](audit-log.md#change-info)). Nur **Administratoren** machen eine Änderung rückgängig ([Eine Änderung rückgängig machen](audit-log.md#undo)). Mieter und Eigentümer sehen im Portal nie Änderungsinformationen.

<!-- decision 136 (replaces decision 84), decision 364 -->

## Das Änderungsprotokoll {#list}

**Einstellungen** › **Betrieb** › **Änderungsprotokoll** listet die Einträge, die neuesten zuerst: Zeit, Benutzer, Aktion (angelegt, geändert, gelöscht, Ereignis), Objekt und geänderte Felder. Filtern Sie nach Zeitraum, Objekt, Aktion und **Benutzer**; **Objekt-ID suchen** findet die Einträge eines Datensatzes über seine Nummer (etwa die 42 aus „Kontakt #42“). Jeder Eintrag zeigt das Profilbild oder die Initialen dessen, der geändert hat; Portalbenutzer zeigen ihres, Einträge des Systems keines. Ein geöffneter Eintrag zeigt jedes Feld mit altem und neuem Wert. <!-- requirement 221 -->

![Änderungsprotokoll](audit-log-page.png)

## Historie eines Datensatzes {#history}

Administratoren und Objektbetreuer öffnen die Historie einer Liegenschaft, Einheit, eines Kontakts, Mietvertrags oder Tickets mit **Historie** am Ende der Zeile „Angelegt von … · zuletzt geändert von …“ unter dem Titel. Sie öffnet sich als Leiste am rechten Rand mit den Einträgen des Datensatzes und seiner Teile, zum Beispiel den Mietänderungen eines Mietvertrags; × schließt sie.

Jeder Eintrag liest sich wie ein Satz: wann, wer, was („geändert“, „angelegt“, „gelöscht“, „rückgängig gemacht“) und welcher Datensatz. Darunter stehen die geänderten Felder mit den Namen der Formulare („Gültig ab“, „Miete“), der alte Wert durchgestrichen und der neue; Beträge, Daten und Ja/Nein sehen aus wie in den Formularen, Verweise zeigen den Namen des Datensatzes („Liegenschaft Ahornweg 5“), Kontakte ihre Nummer. Geschützte Werte wie die Ausweisnummer oder die IBAN bleiben verborgen.

## Eine Änderung rückgängig machen {#undo}

Administratoren können eine Änderung von Stammdaten zurücknehmen:

| Datensatz                                          | Was sich zurücksetzen lässt                                                                     |
| -------------------------------------------------- | ----------------------------------------------------------------------------------------------- |
| Liegenschaft, Gebäude, Einheit                     | alle Felder des Formulars                                                                       |
| Kontakt, Adresse eines Kontakts                    | alle Felder außer den geschützten persönlichen Angaben                                          |
| Bankkonto eines Kontakts, Bankkonto der Verwaltung | Name, Kontoinhaber, BIC – nicht die IBAN                                                        |
| Mietvertrag                                        | die Felder des Vertrags (Mietänderungen haben eigene Einträge)                                  |
| Zähler                                             | die Felder des Zählers – nicht die Zählerstände                                                 |
| Ticket                                             | Titel, Beschreibung, Priorität, Zuständige, Dienstleister, Kostenrahmen, Ort – nicht den Status |
| Eigentümergemeinschaft                             | Name, Miteigentumsanteile, Stimmprinzip, Verwaltungszeitraum                                    |
| Kostenart, Umlageregel                             | die Felder des Formulars                                                                        |

So gehen Sie vor:

1. Öffnen Sie die Historie und suchen Sie den Eintrag „geändert“.
2. Klicken Sie auf **Rückgängig**. Die Bestätigung nennt die Felder, die ihren alten Wert zurückerhalten, und die, die sich nicht zurücksetzen lassen.
3. Bestätigen Sie mit **Rückgängig machen**. Der Datensatz erhält die alten Werte; die Historie zeigt einen neuen Eintrag „rückgängig gemacht“.

Gut zu wissen:

- Zurückgesetzt werden nur die Felder dieser einen Änderung, nach den normalen Regeln des Formulars – ein Wert, der nicht mehr zulässig ist, wird mit der üblichen Meldung abgelehnt.
- Ein rückgängig gemachter Eintrag zeigt „Rückgängig gemacht von … am …“ und keinen Knopf **Rückgängig** mehr. Den Eintrag „rückgängig gemacht“ selbst können Sie zurücknehmen – dann gilt die ursprüngliche Änderung wieder.
- Wurde ein Feld seitdem erneut geändert, ist Rückgängig nicht möglich: Die Meldung nennt das Feld, und die Historie hebt die spätere Änderung hervor. Machen Sie zuerst diese rückgängig.
- Geschützte Werte (Geburtsdatum, Staatsangehörigkeit, Ausweisnummer, IBAN), Löschungen, Anlagen und Buchungen lassen sich nicht rückgängig machen – Buchungen werden mit ihren eigenen Funktionen storniert. Mietänderungen haben eigene Einträge im Mietvertrag.

<!-- requirement 124, decisions 355, 364; requirement 132, decision 373 -->

## Angelegt und zuletzt geändert {#change-info}

Unter dem Titel einer Liegenschaft, eines Kontakts, Mietvertrags oder Tickets sieht jede Kollegin und jeder Kollege eine Zeile wie „Angelegt von Mia Manager am 12.03.2027 · zuletzt geändert von Alice Admin am 18.11.2027, 14:05“ – ohne die geänderten Werte. Änderungen automatischer Abläufe erscheinen als **System**, Änderungen von Mietern oder Eigentümern im Portal als **Portal**. Datensätze, die vor dem Änderungsprotokoll entstanden, zeigen keine Zeile.

## Was festgehalten wird {#recorded}

- Jedes Anlegen, Ändern und Löschen von Fachdaten – auch Änderungen durch automatische Abläufe („System“) und durch Portalnutzer („Portal“).
- Ereignisse wie Einladungen, geänderte Rollen, deaktivierte Benutzer, DATEV-Exporte und abgeschlossene Abrechnungen.
- Nur geänderte Felder; technische Felder bleiben weg.

<!-- decision 84, requirement 025 -->

## Datenschutz {#privacy}

- Sensible Personendaten (Geburtsdatum und -ort, Staatsangehörigkeit, Ausweisnummer) erscheinen nur als „(geändert, verborgen)“.
- IBANs zeigen nur ihre letzten vier Zeichen.
- Lange Texte wie Briefe zeigen nur ihre Länge.
- Einträge werden 10 Jahre aufbewahrt und dann automatisch gelöscht. Wird ein Kontakt gelöscht, bleiben seine früheren Einträge bestehen.
- Niemand kann Einträge ändern oder löschen.

<!-- decisions 85, 86 -->

## Verwandte Kapitel {#related}

- [Benutzer und Rollen](users-and-roles.md)
