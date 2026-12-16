# Übersicht

Die **Übersicht** ist die Startseite. Sie begrüßt Sie, zeigt die wichtigsten Kennzahlen in einem Band und listet unter **Zu erledigen**, was auf Sie wartet – nach Dringlichkeit sortiert. Darunter stehen die Fristen der nächsten 60 Tage nach Tagen, rechts die Diagramme und die leerstehenden Einheiten. Jede Zahl und jede Zeile führt zur Liste dahinter.

## Wer sieht das? {#permissions}

Alle Kolleginnen und Kollegen sehen die Kennzahlen, die Fristen und die Diagramme. **Zu erledigen** zeigt nur, was Sie bearbeiten dürfen: Tickets brauchen das Recht, Stammdaten zu ändern, Aufgaben das Recht, Aufgaben zu bearbeiten, Mahnentwürfe und Zahlungen das Recht zu buchen, Portal-Anfragen das Recht, über sie zu entscheiden, und der Paperless-Eingang sein eigenes Recht. Wer nur lesen darf, sieht kein **Zu erledigen**.

<!-- decisions 69, 461 -->

## Die Kennzahlen {#figures}

![Übersicht](dashboard-page.png)

| Kennzahl            | Zeigt                                                                                    |
| ------------------- | ---------------------------------------------------------------------------------------- |
| **Leerstand heute** | die Leerstandsquote nach Fläche und wie viele Wohnungen und Gewerbeeinheiten leer stehen |
| **Offene Posten**   | die überfällige Summe und die Mietverhältnisse im Rückstand; öffnet das Mahnwesen        |
| **Offene Tickets**  | alle nicht erledigten Tickets und wie viele davon dringend sind                          |
| **Aufgaben**        | die überfälligen Aufgaben aller Kolleginnen und Kollegen                                 |

## Zu erledigen {#todo}

**Zu erledigen** fasst zusammen, was zu tun ist, das Dringendste zuerst. Das Symbol vor jeder Zeile zeigt, wie bald:

| Symbol               | Bedeutet        | Zeilen                                                                                  |
| -------------------- | --------------- | --------------------------------------------------------------------------------------- |
| rotes Ausrufezeichen | **Dringend**    | Ihre heute fälligen oder überfälligen Aufgaben, dringende Tickets, überfällige Aufgaben |
| orange Uhr           | **Bald**        | Mahnentwürfe freigeben, Zahlungseingänge zuordnen, offene Anfragen aus dem Portal       |
| graues Auge          | **Zum Sichten** | neue Dokumente im Paperless-Eingang, neue Tickets, Aufgaben ohne Zuständige             |

Zeilen, bei denen nichts offen ist, entfallen. Die Zeile unter der Überschrift zählt die dringenden und die baldigen Zeilen. Ist nichts offen, steht dort **Alles erledigt**.

<!-- requirement 172, decisions 459, 460 -->

## Fristen der nächsten 60 Tage {#deadlines}

Aufgaben mit Fälligkeit, Abrechnungsfristen, Vertragsenden und Zustimmungsfristen von Mieterhöhungen, nach Tagen gruppiert. Mehrere Nebenkostenabrechnungen desselben Jahres am selben Tag erscheinen als eine Zeile, zum Beispiel **4 Nebenkostenabrechnungen 2025 fällig**; ein Klick zeigt die Liegenschaften. Dasselbe gilt für Mietverhältnisse, die am selben Tag enden.

<!-- decision 462 -->

## So werden die Zahlen gezählt {#rules}

- **Leer** ist eine Wohnung oder Gewerbeeinheit ohne aktiven Mietvertrag, der den heutigen Tag abdeckt; Entwürfe zählen nicht. Stellplätze, Garagen und Keller stehen getrennt unter **Leerstehende Einheiten**.
- Die **Leerstandsquote** ist die leerstehende Fläche geteilt durch die Fläche aller Wohnungen und Gewerbeeinheiten.
- Die **entgangene Nettokaltmiete** ist die Nettokaltmiete des letzten Mietvertrags jeder leeren Einheit; nie vermietete Einheiten zählen mit nichts.
- **Überfällig** sind Sollstellungen, die vor heute fällig und nicht vollständig bezahlt sind – dieselbe Regel wie beim Mahnwesen.

<!-- decision 68, requirement 021 -->

## Diagramme und leerstehende Einheiten {#charts}

Rechts zeigen zwei Diagramme die Entwicklung der letzten 12 Monate: den **Leerstand** und die **Einnahmen und Ausgaben** – oder, ohne Zugriff auf Finanzierungsdaten, **Soll und Ist der Mieten**. Der Titel öffnet die [Auswertung](reports.md). Darunter listet **Leerstehende Einheiten** die leeren Einheiten mit dem Leerstand nach Art, der leerstehenden Fläche und der entgangenen Nettokaltmiete pro Monat.

<!-- requirement 068 -->

## Nach Liegenschaft filtern {#filter}

Wählen Sie oben rechts eine **Liegenschaft**, um die Kennzahlen, **Zu erledigen** und die Fristen auf sie zu beschränken; Ihr Browser merkt sich die Wahl. Zuzuordnende Zahlungen, Portal-Anfragen und der Paperless-Eingang zählen immer für alle Liegenschaften, weil sie vor der Bearbeitung zu keiner Liegenschaft gehören.

## Gut zu wissen {#good-to-know}

- Administratoren sehen oben den Kasten **Technische Probleme**, wenn ein nächtlicher Lauf wiederholt fehlschlägt. Siehe [Nächtliche Läufe und technische Probleme](installation-and-operation.md#operating-problems). <!-- requirement 208 -->
- Auf dem Telefon stehen die Kennzahlen zwei nebeneinander, darunter folgen **Zu erledigen**, die Fristen und die Diagramme.
- Die Begrüßung nutzt den Vornamen Ihrer Anmeldung, die Tageszeit die von Berlin.

## Verwandte Kapitel {#related}

- [Aufgaben](tasks.md)
- [Tickets](tickets.md)
- [Offene Posten und Mahnwesen](dunning.md)
- [Anfragen aus dem Portal](requests.md)
