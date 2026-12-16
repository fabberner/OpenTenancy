# Anfragen aus dem Portal

Mieter und Eigentümer senden Anfragen aus dem Portal statt E-Mails und Anrufen: heute eine Anfrage mit freiem Text, und weitere Arten von Anfragen (Kontaktdaten, Mitbewohner, Untervermietung, Wohnungsgeberbestätigung, Zählerstände), sobald sie hinzukommen. Die Verwaltung prüft jede Anfrage, stellt bei Bedarf Rückfragen und entscheidet; der Antragsteller sieht den Stand und die Antwort im Portal.

## Wer darf das? {#permissions}

- **Alle Rollen** der Verwaltung lesen Anfragen.
- **Administratoren**, **Objektbetreuer** und **Sachbearbeiter** schreiben Nachrichten, stellen Rückfragen und entscheiden.
- Anfragen, die Erklärungen des Vermieters mit rechtlicher Wirkung sind – etwa eine Untervermietungserlaubnis –, entscheiden nur **Administratoren** und **Objektbetreuer**; Sachbearbeiter können trotzdem Nachrichten schreiben.
- Die Prüfaufgabe einer neuen Anfrage geht an die **zuständige Person** der Liegenschaft oder bleibt ohne Zuständigkeit offen.

<!-- decisions 171, 74 -->

## Die Liste der Anfragen {#list}

**Anliegen** › **Anfragen** im Menü listet die Anfragen aus dem Portal, offene zuerst; die Zahl neben dem Menüeintrag **Anliegen** zählt die offenen Anfragen. Filtern Sie nach Status, Art und Liegenschaft oder suchen Sie nach Antragsteller, Liegenschaft oder Vertragsnummer. Die Seiten von Mietverträgen und Kontakten zeigen ihre Anfragen im Reiter mit den Aufgaben.

Bei **Sonstigen Anfragen** steht unter der Art der Anfang der Nachricht. Eine genehmigte Anfrage mit offenen Folgeaufgaben steht auf **In Bearbeitung**, bis die Aufgaben erledigt sind. <!-- requirement 151 -->

![Liste der Anfragen](requests-list.png)

<!-- requirement 059 -->

## Eine Anfrage prüfen {#review}

1. Öffnen Sie die Anfrage in der Liste oder über ihre Aufgabe. Wenn Sie Anfragen entscheiden dürfen, wechselt der Status von **Eingegangen** zu **In Prüfung**.
2. Prüfen Sie den Antragsteller, worauf sich die Anfrage bezieht (Liegenschaft, Einheit, Mietvertrag), die Anfrage selbst und ihre Anhänge. Bei Mitbewohnern, Untervermietungen, Wohnungsgeberbestätigungen und Kontaktdaten zeigt die Seite außerdem, was Sie für die Entscheidung brauchen, solange die Anfrage offen ist:
   - **Mitbewohner:** die Mitbewohner jetzt, die Personen jetzt und die Personenzahl danach, siehe [Mitbewohner](leases.md#occupants).
   - **Untervermietung:** Miete, Fläche und Personen des Mietvertrags, frühere Untervermietungen und ein Hinweis, wenn sich eine erteilte überschneidet, siehe [Untervermietungserlaubnis](leases.md#sublease).
   - **Wohnungsgeberbestätigung:** bei einem Einzug, bis wann sie bei der Meldebehörde fällig ist, mit den verbleibenden Tagen, siehe [Wohnungsgeberbestätigung](leases.md#landlord-confirmation).
   - **Kontaktdaten:** bei einer neuen Bankverbindung, ob der Kontakt sie schon hat; eine bekannte wird nicht ein zweites Mal angelegt.
3. Schreiben Sie eine **Nachricht an den Antragsteller** oder setzen Sie das Häkchen **Rückfrage – der Antragsteller muss antworten**: Der Status wird **Wartet auf Antragsteller**, bis der Antragsteller im Portal antwortet. Eine **Interne Notiz** ist nur für Kollegen und wird im Portal nie angezeigt.
4. Entscheiden Sie mit **Genehmigen** (siehe [Folgeaufgaben](requests.md#follow-up)) oder **Ablehnen**. Eine Ablehnung braucht eine Antwort; bei einer Genehmigung ist sie freiwillig. Der Antragsteller sieht die Entscheidung und die Antwort im Portal, und die Prüfaufgabe wird erledigt.

![Eine Anfrage prüfen](requests-detail.png)

Braucht das Anliegen einen Termin vor Ort – etwa eine Reparatur oder eine Ablesung –, bietet **Termine anbieten** oben den Mietern des Mietvertrags Zeitfenster im Portal an, solange die Anfrage offen ist, siehe [Termine anbieten](calendar.md#offer). Anfragen von Eigentümern haben keinen Mietvertrag und diese Schaltfläche nicht.

<!-- decisions 169, 170; requirement 216; requirement 220 -->

## Folgeaufgaben beim Genehmigen {#follow-up}

Damit nach einer Genehmigung nichts liegen bleibt, öffnet **Genehmigen** ein Fenster **Anfrage genehmigen – was ist zu tun?**:

1. Die Anwendung schlägt Aufgaben passend zur Art der Anfrage vor, zum Beispiel **Handwerker beauftragen** oder **Unterlagen prüfen**. Haken Sie an, was ansteht, und ändern Sie bei Bedarf Text, **Zuständig** und **Fällig am**.
2. **Aufgabe hinzufügen** ergänzt eine weitere Zeile.
3. **Genehmigen und … Aufgaben anlegen** entscheidet die Anfrage und legt die Aufgaben an; **Ohne Aufgaben genehmigen** genehmigt nur. **Abbrechen** lässt die Anfrage offen.

Ohne Angabe ist der Zuständige der Liegenschaft verantwortlich, und die Aufgabe ist in sieben Tagen fällig. Die Aufgaben stehen unter **Aufgaben** und auf der Anfrage unter **Folgeaufgaben**. Bis alle erledigt sind, zeigt die Anfrage **In Bearbeitung**; der Antragsteller sieht im Portal **Genehmigt** und nie die Aufgaben. Zählerstände werden ohne dieses Fenster übernommen.

![Folgeaufgaben beim Genehmigen](requests-follow-up.png)

<!-- decision 400 -->

## Arten von Anfragen {#types}

| Art                           | Was der Antragsteller sendet                                                                                         | Was eine Genehmigung bewirkt                                                                                                                      |
| ----------------------------- | -------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Sonstige Anfrage**          | freien Text und bis zu fünf Anhänge                                                                                  | nichts außer der Antwort: sie bedeutet „erledigt“                                                                                                 |
| **Änderung der Kontaktdaten** | neuer Name, Postanschrift (Eigentümer) oder Anschrift nach dem Auszug (Mieter), Bankverbindung; Anhänge als Nachweis | der Kontakt wird geändert; der alte Name bleibt in der Änderungshistorie, die bisherige Anschrift wird „vorherige“, Nachweise wandern zum Kontakt |
| **Mitbewohner**               | Einzug (Name, Beziehung, Datum) oder Auszug einer Person                                                             | siehe [Mitbewohner](leases.md#occupants)                                                                                                          |
| **Untervermietungserlaubnis** | Umfang, Untermieter, Zeitraum, Grund                                                                                 | Erlaubnis- oder Ablehnungsschreiben, siehe [Untervermietungserlaubnis](leases.md#sublease); nur Administratoren und Objektbetreuer                |
| **Wohnungsgeberbestätigung**  | Ein- oder Auszug, Datum, Personen                                                                                    | die Bestätigung wird erstellt, siehe [Wohnungsgeberbestätigung](leases.md#landlord-confirmation)                                                  |
| **Zählerstände**              | je Zähler Wert, Datum und Foto                                                                                       | je freigegebenem Zähler eine Ablesung, siehe [Zählerstände von Mietern](meters.md#tenant-readings)                                                |

Die Nachricht „Name, Adresse oder Bankverbindung ändern“ aus dem Portalprofil kommt ebenfalls als **Sonstige Anfrage** an.

<!-- requirement 059 -->

## Gut zu wissen {#good-to-know}

- Ein Mieter oder Eigentümer kann höchstens 10 Anfragen am Tag senden, jede mit höchstens 5 Anhängen (PDF oder Bilder bis 20 MB; Bilder werden ohne Standortdaten gespeichert).
- Der Antragsteller kann eine offene Anfrage **zurückziehen**; ihre Aufgabe wird dann erledigt. Entschiedene und zurückgezogene Anfragen lassen sich nicht wieder öffnen – der Antragsteller sendet eine neue.
- Entscheiden zwei Kollegen gleichzeitig, erhält der zweite den Hinweis, dass die Anfrage inzwischen geändert wurde.
- Der Antragsteller erhält eine E-Mail mit einem Link – nie den Inhalt –, wenn Sie eine Rückfrage stellen, eine Nachricht schreiben oder entscheiden. Er kann sie im Portal abschalten.
- Anhänge von Anfragen stehen nicht in der Dokumentenliste der Organisation; sie werden bei ihrer Anfrage angezeigt.
- Anfragen enthalten personenbezogene Daten; die Änderungshistorie zeigt, dass sich die Daten einer Anfrage geändert haben, nicht die Werte.

<!-- decisions 172, 95 -->

- **Benachrichtigungen:** Neue Anfragen und Antworten erreichen den Verantwortlichen der Liegenschaft, sonst alle, die über Anfragen entscheiden; wer eine Nachricht schreibt, wird nie benachrichtigt. Siehe [Benachrichtigungen](notifications.md#occasions).

## Verwandte Kapitel {#related}

- [Portalzugang](portals-staff.md)
- [Aufgaben](tasks.md)
- [Kontakte](contacts.md)
