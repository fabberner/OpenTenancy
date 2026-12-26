# Paperless-ngx

[Paperless-ngx](https://docs.paperless-ngx.com/) ist ein freies Dokumentenmanagement, das viele Verwaltungen schon zum Scannen und Archivieren nutzen: Es liest Dokumente vom Scanner oder aus E-Mails ein und erkennt ihren Text. OpenTenancy lässt sich damit verbinden, sodass Dokumente, die Sie in Paperless-ngx markieren, beim richtigen Objekt, bei der Einheit, beim Kontakt oder beim Mietvertrag in OpenTenancy landen. Die Verbindung ist freiwillig – ohne sie arbeitet OpenTenancy wie bisher und zeigt nichts von Paperless-ngx.

## Wer darf das? {#permissions}

- **Administratoren** verbinden, prüfen, ändern und entfernen die Verbindung unter **Einstellungen** › **Organisation** › **Paperless-ngx**.
- Es gibt eine Verbindung pro Organisation; alle Benutzer der Organisation arbeiten damit.
- **Administratoren**, **Objektbetreuer** und **Sachbearbeiter** senden Dokumente an Paperless-ngx; alle Dokumente auf einmal senden nur **Administratoren**.

<!-- decisions 420, 421 -->

## Paperless-ngx verbinden {#connect}

![Die Verbindung in den Organisationseinstellungen](paperless-settings.png)

1. Öffnen Sie in Paperless-ngx Ihr Profil und erzeugen Sie ein **API Auth Token**. Nehmen Sie einen Paperless-Benutzer, der die Dokumente für OpenTenancy sieht – am besten einen eigenen.
2. Öffnen Sie in OpenTenancy **Einstellungen** › **Organisation** und wählen Sie im Abschnitt **Paperless-ngx** den Knopf **Paperless-ngx verbinden**.
3. Geben Sie die **Adresse von Paperless-ngx** so ein, wie Sie sie im Browser öffnen, zum Beispiel `https://paperless.example.org`, und das **API-Token**.
4. **Prüfen** meldet sich an und zeigt die Version von Paperless-ngx und wie viele Dokumente im Eingang warten. **Speichern** verbindet es.

![Das Fenster „Verbindung zu Paperless-ngx“ nach dem Prüfen](paperless-connect.png)

Unter **Tags und benutzerdefinierte Felder** ändern Sie die Namen, die OpenTenancy in Paperless-ngx verwendet:

- **Tag für den Dokumenteneingang** (Vorgabe `opentenancy`): Dokumente mit diesem Tag erscheinen im Dokumenteneingang von OpenTenancy.
- **Tag nach dem Ablegen** (Vorgabe `opentenancy-übernommen`) und **Tag nach dem Ignorieren** (Vorgabe `opentenancy-ignoriert`): OpenTenancy setzt sie, wenn ein Dokument abgelegt oder ignoriert wird, und entfernt das Eingangs-Tag. Fehlende Tags werden bei der ersten Verwendung angelegt.
- **Feld für die Rechnungsnummer** (Vorgabe „Rechnungsnummer“) und **Feld für den Betrag** (Vorgabe „Betrag“, ein Geldbetrag-Feld): füllen Rechnungen aus Belegen aus.

**Verbindung prüfen** im Abschnitt prüft die gespeicherte Verbindung erneut; **Ändern** öffnet das Fenster, in dem **Verbindung entfernen** Paperless-ngx trennt.

<!-- decisions 422–424, 427 -->

## Der Dokumenteneingang {#inbox}

![Der Dokumenteneingang mit Vorschau und Ablage](paperless-inbox.png)

Dokumente, an denen Sie in Paperless-ngx das Eingangs-Tag setzen (Vorgabe `opentenancy`), erscheinen im **Dokumenteneingang**: dem Reiter **Eingang** unter **Dokumente** in der Navigation. OpenTenancy liest sie direkt aus Paperless-ngx, die neuesten zuerst; die Zahl neben **Dokumente** im Menü und am Reiter zeigt, wie viele warten. Durchsuchen Sie den Eingang mit dem Suchfeld über der Liste, wie in den anderen Listen. **Jetzt abrufen** liest die Liste neu; außerdem sieht OpenTenancy alle fünf Minuten nach neuen Dokumenten.

- **Administratoren**, **Objektbetreuer**, **Sachbearbeiter** und **Buchhaltung** sehen den Dokumenteneingang, Benutzer mit **Nur lesen** nicht.
- Zum Ablegen braucht man das Recht, Stammdaten zu ändern (Administratoren, Objektbetreuer, Sachbearbeiter). Die Buchhaltung erfasst Rechnungen als Rechnung (siehe [Rechnungen erfassen](paperless.md#bills)).

<!-- decisions 424, 425, 429 -->

## Dokument ablegen {#file}

1. Wählen Sie ein Dokument in der Liste. Die Vorschau zeigt die Datei; **Datei öffnen** öffnet sie in einem neuen Tab, **In Paperless öffnen** öffnet sie in Paperless-ngx.
2. Wählen Sie unter **Ablegen bei** **Liegenschaft oder Einheit**, **Kontakt** oder **Mietvertrag** und den Datensatz.
3. Prüfen Sie **Kategorie** und **Beschreibung** (der Titel aus Paperless-ngx) und wählen Sie **Ablegen**.

OpenTenancy kopiert die Datei – die archivierte Fassung mit erkanntem Text, wenn Paperless-ngx eine erstellt hat – in den eigenen Speicher. In Paperless-ngx wird das Eingangs-Tag entfernt und das Tag „abgelegt“ gesetzt (Vorgabe `opentenancy-übernommen`). Das Dokument steht nun bei den Dokumenten des Datensatzes und zeigt dort **In Paperless öffnen**.

**Ignorieren** nimmt ein Dokument aus dem Eingang, ohne es abzulegen; Paperless-ngx bekommt das Tag „ignoriert“ (Vorgabe `opentenancy-ignoriert`).

<!-- decisions 426, 427 -->

## Vorschläge {#suggestions}

OpenTenancy füllt das Formular aus, wo es kann; solche Felder sind mit **Vorgeschlagen** markiert:

- **Liegenschaft:** ein Paperless-Tag mit dem Namen einer Liegenschaft oder ihrer Straße mit Hausnummer, zum Beispiel „Wohnanlage Lindenhof“.
- **Kontakt:** Haben Sie ein Dokument eines Paperless-Korrespondenten bei einem Kontakt abgelegt, schlagen die nächsten Dokumente dieses Korrespondenten denselben Kontakt vor.
- **Kategorie:** Haben Sie ein Dokument eines Paperless-Dokumenttyps abgelegt, schlagen die nächsten Dokumente dieses Typs dieselbe Kategorie vor.

Jeder Vorschlag lässt sich vor dem Ablegen ändern.

<!-- decision 428 -->

## Ticket anlegen {#ticket}

Eine Mängelanzeige oder ein Angebot im Eingang wird zum Ticket: Wählen Sie das Dokument und **Neues Ticket**. Das Ticket öffnet sich mit dem Titel des Dokuments, der vorgeschlagenen Liegenschaft und dem vorgeschlagenen Kontakt als Melder. Nach dem Speichern wird das Dokument beim Ticket abgelegt und seine Tags werden in Paperless-ngx umgestellt. Siehe [Tickets und Rechnungen aus Dokumenten](documents.md#actions).

**Kündigung erfassen** erfasst die Kündigung eines Mieters aus dem Eingang: Das Dokument wird beim Mietvertrag abgelegt, das Ende eingetragen und der Prozess gestartet. Siehe [Eine Kündigung aus dem Brief erfassen](leases.md#termination).

<!-- requirement 170, requirement 171 -->

## Rechnungen erfassen {#bills}

![Das Rechnungsfenster mit Werten aus Paperless-ngx](paperless-bill.png)

Administratoren, Objektbetreuer und Buchhaltung erfassen eine Rechnung aus dem Dokumenteneingang: Wählen Sie das Dokument und **Als Rechnung erfassen**. Das Fenster **Rechnung erfassen** öffnet sich mit der Datei als Anhang und diesen Werten:

- **Rechnungsnummer** und **Bruttobetrag** aus den benutzerdefinierten Feldern des Dokuments in Paperless-ngx (Vorgabe „Rechnungsnummer“ und „Betrag“),
- **Rechnungsdatum** aus dem Datum des Dokuments, **Eingegangen am** aus dem Tag, an dem es in Paperless-ngx aufgenommen wurde,
- **Lieferant**: der zum Paperless-Korrespondenten gemerkte Kontakt, sonst ein Kontakt mit ähnlichem Namen,
- **Liegenschaft** und **Kostenart** aus der letzten Rechnung des Lieferanten; ein Paperless-Tag mit dem Namen einer Liegenschaft hat Vorrang. **Umlagefähig** folgt wie gewohnt der Kostenart und ist 0, wenn die letzte Rechnung des Lieferanten nichts umgelegt hat.

Felder aus Paperless-ngx zeigen **Aus Paperless-ngx**, Vorschläge **Vorgeschlagen**. Prüfen Sie alles und wählen Sie **Speichern**: Die Rechnung wird mit der Datei erfasst, das Dokument verlässt den Eingang und erhält in Paperless-ngx das Tag „abgelegt“, und der Korrespondent wird als dieser Lieferant gemerkt. Gibt es schon eine Rechnung mit derselben Nummer vom selben Lieferanten, sagt OpenTenancy es – wie in der Rechnungsliste.

**Benutzerdefinierte Felder in Paperless-ngx einrichten:**

1. Öffnen Sie in Paperless-ngx **Benutzerdefinierte Felder** und legen Sie „Rechnungsnummer“ (Typ Text) und „Betrag“ (Typ Geldbetrag) an. Andere Namen sind möglich; tragen Sie sie in der Verbindung ein (siehe [Paperless-ngx verbinden](paperless.md#connect)).
2. Füllen Sie sie an Rechnungen aus – von Hand oder mit einem Arbeitsablauf von Paperless-ngx.

Hat ein Feld am Dokument keinen Wert oder kennt Paperless-ngx kein benutzerdefiniertes Feld dieses Namens, bleibt das Feld leer, und das Fenster nennt die einzurichtenden Felder, zum Beispiel „Richten Sie in Paperless-ngx das benutzerdefinierte Feld „Betrag“ ein, damit es automatisch ausgefüllt wird.“, mit einem Link auf diesen Abschnitt. Werte einer E-Rechnung füllen das Feld trotzdem.

Eine aus Paperless-ngx erfasste Rechnung bietet **In Paperless öffnen** in ihrem Fenster und im Menü ihrer Zeile in der Rechnungsliste, solange die Verbindung besteht. <!-- requirement 218 -->

Beträge in einer anderen Währung als Euro werden nicht übernommen; das Fenster nennt stattdessen den Betrag aus Paperless-ngx.

Ist das Dokument eine ZUGFeRD-Rechnung, wird auch die eingebettete E-Rechnung gelesen, und ihre Werte haben Vorrang vor den benutzerdefinierten Feldern: Positionen, Summen, Lieferant, Liegenschaft und Kostenart werden wie unter [E-Rechnungen](bills.md#e-invoices) beschrieben vorgeschlagen.

<!-- requirement 165, decisions 432–437, requirement 182 -->

## Dokumente an Paperless-ngx senden {#export}

Der umgekehrte Weg: In OpenTenancy gespeicherte Dokumente – Briefe, Abrechnungen, hochgeladene Verträge, E-Mail-Anhänge – lassen sich an Paperless-ngx senden, damit Paperless-ngx Ihr vollständiges Archiv bleibt.

![Ausgewählte Dokumente an Paperless-ngx senden](paperless-export.png)

1. **Ein Dokument:** In den Dokumenten einer Liegenschaft, Einheit, eines Kontakts, Mietvertrags oder Tickets klicken Sie in seiner Zeile auf **An Paperless-ngx senden** (Papierflieger).
2. **Mehrere Dokumente:** Unter **Dokumente** › **Alle Dokumente** haken Sie die Dokumente an und klicken auf **An Paperless-ngx senden (n)**.
3. Das Fenster zeigt, wie viele Dokumente gesendet werden und welche außen vor bleiben: Dokumente, die aus Paperless-ngx kamen oder schon gesendet wurden, Bilder der Galerie und Anhänge von Anfragen. Sind Dokumente mit personenbezogenen Daten von Mietern dabei, warnt es Sie – senden können Sie trotzdem.
4. **Senden** startet das Senden im Hintergrund, ein Dokument nach dem anderen. Die Seite zeigt den Fortschritt und am Ende, wie viele gesendet wurden; fehlgeschlagene Dokumente stehen mit **Erneut versuchen** in der Liste.

Was Paperless-ngx erhält: die Originaldatei, die Beschreibung (sonst den Dateinamen) als Titel, das Datum des Hochladens, die Tags `opentenancy-export`, den Tag für übernommene Dokumente und einen Tag mit dem Namen der Liegenschaft (wird bei Bedarf angelegt), den Korrespondenten, wenn es einen mit dem Namen des Kontakts gibt oder er im Eingang zugeordnet wurde, den Dokumenttyp, wenn einer im Eingang zugeordnet wurde, und bei Belegen von Rechnungen Rechnungsnummer und Betrag in den benutzerdefinierten Feldern. Den Text erkennt Paperless-ngx selbst. Gesendete Dokumente zeigen **In Paperless öffnen** und erscheinen nie im Eingang.

**Alle Dokumente auf einmal (Administratoren):** Unter **Einstellungen** › **Organisation** › **Paperless-ngx** sendet **Dokumente senden …** alle Dokumente zu Liegenschaft, Kategorie und Zeitraum des Hochladens, zum Beispiel einmalig, um das Archiv zu vervollständigen. Ein großer Export läuft stundenlang und setzt nach einem Neustart fort.

![Alle Dokumente einer Liegenschaft senden](paperless-bulk-export.png)

<!-- requirement 169, decisions 449–452 -->

## Benachrichtigungen {#notifications}

Kommen neue Dokumente an, erhalten die Benutzer des Dokumenteneingangs eine Benachrichtigung in der Glocke: „Neue Dokumente im Dokumenteneingang“. Wie alle Benachrichtigungen kann sie per E-Mail kommen oder im Profil abgeschaltet werden (siehe [Benachrichtigungen](notifications.md#emails)).

<!-- decision 430 -->

## Gut zu wissen {#good-to-know}

- OpenTenancy arbeitet mit **Paperless-ngx 3.x**. Eine ältere Version wird beim Prüfen abgelehnt.
- Das API-Token wird verschlüsselt gespeichert und nie wieder angezeigt. Wenn Sie die Verbindung ändern, behält ein leeres Token-Feld das gespeicherte Token; bei einer neuen Adresse geben Sie es erneut ein. Nur Dokumente im Posteingang lassen sich öffnen und ablegen, andere Dokumente von Paperless-ngx sind über OpenTenancy nicht erreichbar. Hat der Betreiber keinen geheimen Schlüssel gesetzt (`APP_SECRET_KEY`, siehe [Installation und Betrieb](installation-and-operation.md#email)), kann Paperless-ngx nicht verbunden werden.
- OpenTenancy liest Dokumente und ändert ihre Tags; Dokumente fügt es nur hinzu, wenn Sie sie senden, und benutzerdefinierte Felder setzt es nur bei Dokumenten, die es gesendet hat.
- Ist Paperless-ngx nicht erreichbar, sind nur die Paperless-Funktionen betroffen; alles andere arbeitet weiter. Nach einer Stunde sehen Administratoren das Problem auf der [Übersicht](installation-and-operation.md#operating-problems). <!-- requirement 211, decision 597 -->
- Ein schon abgelegtes Dokument zeigt in der Liste **Schon abgelegt**, wenn sein Eingangs-Tag erneut gesetzt wird; erneutes Ablegen fragt nach. Das gilt auch für eine Datei, die schon in OpenTenancy gespeichert ist.
- Hat Paperless-ngx die Tags nicht übernommen, bleibt das Dokument in OpenTenancy abgelegt und zeigt **Abgelegt, Tags in Paperless-ngx noch nicht aktualisiert**; **Tags erneut setzen** versucht es noch einmal.
- Entfernen Sie die Verbindung, bleiben alle aus Paperless-ngx abgelegten Dokumente in OpenTenancy.
- Bei einer Installation aus dem Selbsthosting-Paket darf die Adresse nicht in das Netz der Installation selbst zeigen (zum Beispiel `localhost` oder der Name eines ihrer Container); OpenTenancy lehnt sie mit einer Meldung ab. Paperless-ngx in Ihrem lokalen Netz oder im Internet ist kein Problem. Der Betreiber kann einen Host trotzdem erlauben, siehe [Installation und Betrieb](installation-and-operation.md#good-to-know). <!-- requirement 188, decision 548 -->

<!-- ADR-050 -->

## Rechtlicher Hintergrund {#legal}

_Keine Rechtsberatung._ Dokumente aus Paperless-ngx enthalten oft personenbezogene Daten von Mietern und Eigentümern. Paperless-ngx ist ein eigenes System Ihrer Verwaltung: Löschen Sie ein Dokument in OpenTenancy, bleibt es in Paperless-ngx erhalten und umgekehrt. Beschreiben Sie beide Systeme in Ihrem Verzeichnis von Verarbeitungstätigkeiten und Ihrem Löschkonzept.

## Verwandte Kapitel {#related}

- [Dokumente](documents.md)
- [Einstellungen der Organisation](organization-settings.md)
- [Rechnungen](bills.md)
