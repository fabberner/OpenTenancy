# Kontakte

Kontakte sind alle Personen und Firmen, mit denen Sie arbeiten: Mieter, Eigentümer, Bürgen, Handwerker, Versorger, der Hausmeister. Jede Person und jede Firma wird einmal erfasst und dann in jeder Rolle verwendet – derselbe Kontakt kann Mieter einer Wohnung und Eigentümer einer anderen sein.

## Wer darf das? {#permissions}

**Administratoren**, **Objektbetreuer** und **Sachbearbeiter** legen Kontakte an, ändern und löschen sie und sehen ihre persönlichen Angaben. **Buchhaltung** und **Nur lesen** sehen die Kontakte ohne die sensiblen persönlichen Angaben.

**Importieren** dürfen Administratoren, Objektbetreuer und Sachbearbeiter; **Exportieren** Administratoren und Objektbetreuer.

<!-- decisions 10, 16, 71, 134, 135 -->

## Die Liste der Kontakte {#list}

**Kontakte** im Menü listet alle Kontakte mit Art, E-Mail, Telefon und Ort. Suchen Sie nach Name, Firma, E-Mail oder Ort; filtern Sie nach **Typ**, **Art** (Person oder Firma) und **Gewerk** der Dienstleister; sortieren Sie nach Name, E-Mail oder Ort. Ein Pin-Symbol markiert Kontakte mit angehefteten Notizen, siehe [Notizen auf der Übersicht](communication.md#notes-card). <!-- requirement 221 -->

![Liste der Kontakte](contacts-list.png)

Die Seite eines Kontakts hat die Bereiche **Übersicht** (Daten, persönliche Angaben, Adressen, Bankverbindungen), **Mietverträge und Eigentum** (mit den Reitern **Mietverträge und Eigentum** und **Portal**), **Betrieb** (**Aufgaben**) und **Akte** (**Dokumente** mit Zugriff auf sensible Daten, **Kommunikation**). Administratoren und Objektbetreuer öffnen die Historie mit **Historie** unter dem Namen.

### Typen von Kontakten {#types}

Die Spalte **Typ** zeigt, was ein Kontakt für Sie ist; Sie pflegen sie nicht, die Anwendung leitet sie aus den Daten ab:

| Typ                   | Wann                                                                                      |
| --------------------- | ----------------------------------------------------------------------------------------- |
| **Mieter**            | Mieter eines aktivierten Mietvertrags, der nicht beendet ist (auch künftige Verträge)     |
| **Ehemaliger Mieter** | nur Mieter beendeter Mietverträge                                                         |
| **Eigentümer**        | aktueller Eigentümer einer Liegenschaft oder Einheit, auch in einer WEG                   |
| **Dienstleister**     | als Dienstleister markiert oder Lieferant einer Rechnung bzw. Auftragnehmer eines Tickets |
| **Portalnutzer**      | hat einen aktiven Zugang zum Mieter- oder Eigentümerportal                                |

Der Filter **Typ** kann mehrere Typen kombinieren, zum Beispiel „Mieter“ und „Eigentümer“.

<!-- decision 133 -->

## Einen Kontakt anlegen {#create}

1. Klicken Sie auf **Neuer Kontakt** und wählen Sie die **Art**: **Person** oder **Firma**.
2. Bei einer Person wählen Sie Anrede und Titel und geben Vor- und Nachnamen ein, bei einer Firma den Firmennamen. Welche Anreden, Titel und häufigen Länder das Formular anbietet, legen Sie unter [Auswahllisten](organization-settings.md#selection-lists) fest.
3. Geben Sie E-Mail und Telefonnummern ein, soweit Sie sie brauchen, und klicken Sie auf **Speichern**. Telefonnummern ohne Ländervorwahl gelten als deutsche Nummern; die Anwendung speichert sie im internationalen Format, zum Beispiel `030 1234567` als `+49 30 1234567`.

Auf der Seite des Kontakts ergänzen Sie dann:

- **Adressen:** die **Aktuelle** Adresse, **Frühere** Adressen und eine **Nachsendeadresse** nach dem Auszug, jeweils mit einem freiwilligen Gültigkeitszeitraum.
- **Bankverbindungen:** IBAN (wird automatisch geprüft), auf Wunsch BIC und Kontoinhaber (leer: der Kontakt selbst). Anhand der IBAN erkennt die Anwendung eingehende Zahlungen des Kontakts.

![Seite eines Kontakts](contacts-detail.png)

Die Seite des Kontakts zeigt außerdem sein Eigentum, seine Mietverträge, den Portalzugang, Aufgaben, Dokumente und – für Administratoren – das Änderungsprotokoll.

### Dienstleister {#service-providers}

Haken Sie im Kontaktformular **Dienstleister** für Handwerker und andere Dienstleister an und wählen Sie ihre **Gewerke**, zum Beispiel „Hausmeister“ und „Reinigung“ – ein Dienstleister kann mehrere haben. Die **Notfallnummer** erscheint auf der Seite des Kontakts zum direkten Anrufen; an der **USt-IdNr.** wird der Dienstleister in [E-Rechnungen](bills.md#e-invoices) erkannt. Die Gewerke sind eine Auswahlliste der Einstellungen ([Auswahllisten](organization-settings.md#selection-lists)). Ein neuer Dienstleister erscheint sofort im Filter **Typ** › **Dienstleister** – schon vor der ersten Rechnung oder dem ersten Ticket. Seine laufenden Verträge erfassen Sie unter [Verträge](service-contracts.md).

<!-- decision 473 -->

Das Feld **Korrespondenzsprache** bestimmt die Sprache von Briefen und E-Mails an den Kontakt: „Sprache der Organisation“ (Voreinstellung), Deutsch oder Englisch. Siehe [Sprachen](templates.md#languages).

## Kontakte importieren {#import}

**Importieren** in der Kontaktliste liest Kontakte aus einer CSV-Datei (getrennt mit `;` oder `,`, UTF-8 oder Windows-Zeichensatz) oder einer Excel-Datei (.xlsx) – zum Beispiel beim Umstieg von einem anderen Programm. Die Datei braucht Spaltentitel in der ersten Zeile und darf höchstens 5.000 Zeilen und 10 MB haben.

1. Wählen Sie die Datei. Sie wird nur gelesen, nie gespeichert.
2. **Ordnen Sie die Spalten** den Feldern zu. Titel auf Deutsch oder Englisch (zum Beispiel „Nachname“, „PLZ“, „E-Mail“) werden automatisch zugeordnet; korrigieren Sie die Zuordnung bei Bedarf. Eine Spalte für **Nachname** oder **Firma** ist nötig.
3. **Prüfen** zeigt jede Zeile: **wird importiert**, **wird nicht importiert** mit Grund (zum Beispiel „E-Mail: keine gültige E-Mail-Adresse“) oder **Duplikat**. Duplikate sind Kontakte mit derselben E-Mail-Adresse, demselben Vor- und Nachnamen und Geburtsdatum oder demselben Firmennamen – verglichen mit Ihren Kontakten und mit den Zeilen darüber. Haken Sie **trotzdem importieren** an, wenn ein Duplikat wirklich ein anderer Kontakt ist. **Ungültige Zeilen** lädt die ungültigen Zeilen mit ihrem Grund herunter, damit Sie sie korrigieren und erneut importieren können.
4. **Importieren** legt die Kontakte mit ihrer aktuellen Adresse in einem Schritt an.

Es gelten die Regeln des Kontaktformulars: Telefonnummern werden ins internationale Format gebracht, Anreden und Länder dürfen als Text stehen („Frau“, „Deutschland“), Daten als 17.05.1980 oder 1980-05-17. Bankverbindungen werden nicht importiert.

![Vorschau des Imports](contacts-import.png)

<!-- decision 134 -->

## Kontakte exportieren {#export}

**Exportieren** speichert die Kontakte der aktuellen Liste – mit Suche und Filtern, auch dem Gewerk – als CSV (für Excel, getrennt mit `;`) oder Excel-Datei. Die Spalten entsprechen denen des Imports, die Datei lässt sich also anderswo importieren. **Geburtsdatum und Staatsangehörigkeit einschließen** erscheint nur für Benutzer, die persönliche Angaben sehen dürfen; Bankverbindungen werden nie exportiert. Jeder Export wird mit der Anzahl der Kontakte im Änderungsprotokoll festgehalten.

<!-- decision 135 -->

## Persönliche Angaben {#personal-details}

Der Abschnitt **Persönliche Angaben** enthält Geburtsdatum und -ort, Staatsangehörigkeit und Ausweisnummer. Das sind sensible Daten im Sinne der DSGVO:

- Sie sind nur für Administratoren, Objektbetreuer und Sachbearbeiter sichtbar und erscheinen nie in Listen.
- Erfassen Sie nur, was Sie wirklich brauchen, zum Beispiel für die Selbstauskunft eines Mieters.
- Im Änderungsprotokoll erscheinen Änderungen dieser Felder nur als „geändert“, ohne die Werte.

<!-- decisions 10, 71, 85; requirement 003 -->

## Gut zu wissen {#good-to-know}

- Ein Kontakt hat höchstens eine aktuelle Adresse. Zieht ein Mieter um, ändern Sie die alte Adresse auf **Früher** und ergänzen die neue.
- Dieselbe IBAN kann bei einem Kontakt nicht zweimal gespeichert werden.
- Briefe begrüßen eine Person mit **Herr** oder **Frau** mit „Sehr geehrter Herr …“ / „Sehr geehrte Frau …“, eine Person mit **Divers** oder **Keine Angabe** mit „Guten Tag“ und dem vollen Namen, zum Beispiel „Guten Tag Kim Beispiel,“. Geht ein Brief an eine Firma, lautet die Anrede „Sehr geehrte Damen und Herren,“.
- Eingaben werden auf ihr Format geprüft: Namen bestehen aus Buchstaben (auch Bindestrich, Apostroph und Punkt, zum Beispiel „Jean-Luc“ oder „O'Brien“), E-Mail-Adressen brauchen eine Domain wie `example.com`, Telefonnummern müssen existieren, Hausnummern beginnen mit einer Ziffer („12a“, „12-14“), Ausweisnummern haben 5 bis 20 Buchstaben und Ziffern, und ein Geburtsdatum liegt nicht vor 1900. Ältere Eingaben, die diese Regeln nicht erfüllen, bleiben erhalten; Sie korrigieren sie, wenn Sie den Kontakt das nächste Mal bearbeiten.
- Ein Kontakt kann nur gelöscht werden, solange er nicht verwendet wird – als Eigentümer, Mieter, Handwerker, in einem Ticket oder mit Dokumenten. Andernfalls sagt die Meldung, warum.
- Eine automatische Löschung oder Anonymisierung gibt es nicht: Prüfen Sie regelmäßig, welche Kontakte Sie nicht mehr brauchen. Wird ein Kontakt noch verwendet und lässt sich nicht löschen, entfernen Sie die Angaben, die Sie nicht mehr aufbewahren dürfen, etwa Telefonnummer, Geburtsdatum oder Ausweisnummer.

<!-- decisions 11, 129, 130; requirement 003 -->

## Rechtlicher Hintergrund {#legal}

Ein Export von Kontakten ist eine Verarbeitung personenbezogener Daten: Exportieren Sie nur, was Sie für einen bestimmten Zweck brauchen, und geben Sie die Datei nur an Empfänger weiter, die sie erhalten dürfen (Art. 5 und 6 DSGVO); löschen Sie sie, wenn der Zweck erfüllt ist. Diese Hilfe ist keine Rechtsberatung.

Personenbezogene Daten dürfen nur verarbeitet werden, soweit es nötig ist (Art. 5 DSGVO). Erfassen Sie sensible Angaben nur, wenn Sie sie für ein Mietverhältnis brauchen, und löschen Sie Dokumente wie Ausweiskopien, sobald sie nicht mehr benötigt werden. Diese Hilfe ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Kommunikation: Notizen und Verlauf](communication.md)
- [Eigentümer](ownership.md)
- [Dokumente](documents.md)
