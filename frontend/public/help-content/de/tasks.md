# Aufgaben

Nichts mit einer Frist soll vergessen werden. Ihre eigenen To-dos führen Sie als Aufgaben, und die Anwendung legt Aufgaben für die Fristen an, die sie kennt: Nebenkostenabrechnungen, Eichfristen, Wartungen, Vertragsenden, Zustimmungsfristen und das Ende von Sozialbindungen.

## Wer darf das? {#permissions}

Alle außer **Nur lesen** legen Aufgaben an, bearbeiten, verteilen und erledigen sie.

<!-- decision 52 -->

## Die Liste der Aufgaben {#list}

**Aufgaben** im Menü zeigt die offenen Aufgaben nach Fälligkeit; der Reiter **Prozesse** daneben listet die laufenden Prozesse. Die Zahl neben dem Menüeintrag zählt Ihre heute fälligen oder überfälligen Aufgaben.

![Aufgaben](tasks-list.png)

- **Anzeigen:** meine Aufgaben, nicht zugewiesene oder alle Aufgaben.
- Filtern Sie nach Zuständigkeit (**Meine Aufgaben**, **Nicht zugewiesen**), Fälligkeit (**Überfällig**, **Fällig in 14 Tagen**) und Art; suchen Sie nach Titel, Gegenstand oder Beschreibung; sortieren Sie nach Fälligkeit oder Titel.
- Der Reiter **Erledigt und verworfen** listet die abgeschlossenen Aufgaben.

## Das Board {#board}

**Board** oben rechts zeigt die Aufgaben in vier Spalten: **Offen**, **In Bearbeitung**, **Wartet** und **Erledigt (30 Tage)** – die in den letzten 30 Tagen erledigten Aufgaben. **Liste** schaltet zurück; Ihr Browser merkt sich die Wahl.

- Ziehen Sie eine Karte in eine andere Spalte oder nutzen Sie das Menü **⋮** › **Verschieben nach …** der Karte (auf dem Handy und mit der Tastatur).
- **In Bearbeitung** und **Wartet** sind weiterhin offene Aufgaben: Sie behalten ihre Fälligkeit, stehen unter **Offen** und zählen für die Zahl neben dem Menüeintrag.
- Das Verschieben nach **Erledigt (30 Tage)** erledigt die Aufgabe; eine Prüfaufgabe fragt vorher nach dem Datum der Prüfung. Eine erledigte Aufgabe in eine andere Spalte zu ziehen, öffnet sie wieder.
- Die Filter darüber gelten auch für das Board. Jede Spalte zeigt höchstens 100 Karten; für mehr nutzen Sie die Liste.
- Ein Klick auf den Titel öffnet die Aufgabe. Nur-Lese-Benutzer sehen das Board, ohne Karten zu verschieben.

![Das Aufgaben-Board](tasks-board.png)

<!-- requirement 094, decisions 269, 280 -->

## Eine Aufgabe anlegen {#create}

**Neue Aufgabe**: Titel, Art (Anruf, Erinnerung, Rechnung senden, Wartung, Frist), Fälligkeit, Beschreibung und wer **Zuständig** ist. Auf Wunsch wählen Sie, was die Aufgabe **Betrifft** – eine Liegenschaft, Einheit, einen Mietvertrag, Kontakt oder ein Ticket; die Aufgabe erscheint dann auch auf dessen Seite.

Eine Aufgabe hat höchstens eine zuständige Person. Benachrichtigt wird nur in der Anwendung, nicht per E-Mail.

<!-- decision 53 -->

## Aufgaben erledigen {#complete}

- **Erledigt** schließt eine Aufgabe; **Aufgabe verwerfen** verwirft sie; **Wieder öffnen** holt sie zurück.
- Abgeschlossene Aufgaben lassen sich erst nach dem Wiederöffnen ändern.
- Eine Prüfaufgabe fragt nach dem Datum der Prüfung (vorbelegt heute) und erfasst sie als „In Ordnung“; die nächste Prüfung wird ab diesem Datum geplant. Mängel und Nachweise erfassen Sie im [Prüfplan](inspection-plan.md#complete).

## Aufgaben, die die Anwendung anlegt {#generated}

Jede Nacht prüft die Anwendung die Fristen, die sie kennt, und legt Aufgaben ohne zuständige Person an – oder für die zuständige Person der Liegenschaft:

| Aufgabe                                          | Fällig                                                                                                         |
| ------------------------------------------------ | -------------------------------------------------------------------------------------------------------------- |
| Nebenkostenabrechnungen versenden                | drei Monate vor der Abrechnungsfrist                                                                           |
| Zähler tauschen oder eichen                      | drei Monate vor Ablauf der Eichung                                                                             |
| [Prüfung](inspection-plan.md) oder Wartung       | am Fälligkeitstag, angezeigt ab dem Vorlauf der Prüfung (Standard 30 Tage), für die zuständige Person          |
| Auszug vorbereiten                               | einen Monat vor dem Ende eines Mietvertrags                                                                    |
| Zustimmungsfrist einer Mieterhöhung              | am Ende der Frist                                                                                              |
| Sozialbindung endet                              | sechs Monate vor dem Ende                                                                                      |
| Energieausweis oder Versicherungspolice läuft ab | 60 Tage vor Ablauf der Gültigkeit                                                                              |
| Ende der Mietpreisbindung bestätigen             | am Tag nach dem Ende der Bindung                                                                               |
| WBS eines Mietvertrags prüfen                    | zum Vertragsdatum                                                                                              |
| Wirtschaftsplan für das nächste Jahr fehlt       | 31. Dezember, angezeigt ab 1. Dezember, wenn der [Wirtschaftsplan](weg-house-money.md#activate) nicht fortgilt |

Angelegte Aufgaben sind als **automatisch** gekennzeichnet. Sie erledigen sich selbst, wenn der Grund entfällt – die Abrechnungen sind versandt, der Zähler ist getauscht, der Vertrag verlängert, der Mieter hat zugestimmt –, und sie verschieben sich, wenn sich das Datum ändert.

<!-- decisions 51, 54, 74 -->

## Prozessschritte {#process-steps}

Jeder offene Schritt eines [Prozesses](processes.md) ist eine Aufgabe mit dem Titel des Schritts, seiner Frist und der zuständigen Person. Wer die Aufgabe erledigt, erledigt den Schritt; die Aufgabe verlinkt auf ihren Prozess. Wird ein Schritt übersprungen oder der Prozess abgebrochen, wird die Aufgabe abgebrochen, und verschiebt sich eine Frist, wandert die Aufgabe mit.

<!-- requirement 062 -->

## Gut zu wissen {#good-to-know}

- **Folgeaufgaben von Anfragen:** Beim Genehmigen einer Anfrage angelegte Aufgaben sind gewöhnliche Aufgaben; die Anfrage bleibt **In Bearbeitung**, bis sie erledigt sind. Siehe [Folgeaufgaben](requests.md#follow-up). <!-- requirement 151 -->
- **Benachrichtigungen:** Der Bearbeiter wird am Tag vor der Fälligkeit einer Aufgabe benachrichtigt und einmal, wenn sie überfällig wird; Aufgaben ohne Bearbeiter benachrichtigen den Verantwortlichen ihrer Liegenschaft. Siehe [Benachrichtigungen](notifications.md#occasions).

## Verwandte Kapitel {#related}

- [Einheiten und Bauteile](units.md#components)
- [Übersicht](dashboard.md)
- [Prozesse](processes.md)
