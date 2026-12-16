# Einheiten und Bauteile

Einheiten (Mietobjekte) sind das, was Sie vermieten oder was Eigentümern gehört: Wohnungen, Gewerbeeinheiten, Stellplätze, Garagen und Keller. Mietverträge, Eigentümer, Zähler und Nebenkostenabrechnungen beziehen sich auf sie. Bauteile sind die Teile eines Gebäudes oder einer Einheit, die gewartet werden müssen, etwa Rauchwarnmelder oder die Heizungsanlage.

## Wer darf das? {#permissions}

**Administratoren**, **Objektbetreuer** und **Sachbearbeiter** legen Einheiten und Bauteile an, ändern und löschen sie; **Buchhaltung** und **Nur lesen** sehen sie. Einheiten und Bauteile einer archivierten Liegenschaft können nicht geändert werden.

<!-- decisions 16, 52; requirement 002 -->

## Eine Einheit anlegen {#create}

1. Öffnen Sie die Liegenschaft und klicken Sie im Abschnitt **Einheiten** auf **Einheit hinzufügen**.
2. Wählen Sie die **Art** und geben Sie die **Bezeichnung** ein, zum Beispiel „WE 01“ oder „1. OG links“.
3. Wählen Sie das **Gebäude** (vorausgewählt, wenn die Liegenschaft nur eines hat) und geben Sie das **Geschoss** ein (freier Text, zum Beispiel „EG“, „1. OG“, „DG“).
4. Geben Sie die **Fläche** und die übrigen Angaben ein und klicken Sie auf **Speichern**.

![Neue Einheit](units-form.png)

Das Formular passt sich der Art an: Zimmer, Bäder, Balkone, Ebenen, Garten, Küche und die letzte Sanierung werden nur bei Wohnungen und Gewerbeeinheiten abgefragt; Stellplätze, Garagen, Keller und sonstige Einheiten brauchen nur Bezeichnung, Gebäude, Geschoss, Fläche und Beschreibung.

## Arten von Einheiten und Flächen {#types}

| Art                                                   | Fläche     | Zählt als                                           |
| ----------------------------------------------------- | ---------- | --------------------------------------------------- |
| **Wohnung**                                           | Pflicht    | Wohnen; zählt für den Leerstand                     |
| **Gewerbeeinheit**                                    | Pflicht    | Gewerbe; zählt für den Leerstand                    |
| **Stellplatz**, **Garage**, **Keller**, **Sonstiges** | freiwillig | wird getrennt gezählt, nicht in der Leerstandsquote |

- Die **Fläche** ist die Grundlage der Umlage nach Fläche in der Nebenkostenabrechnung.
- Die **Beheizte Fläche** brauchen Sie nur, wenn sie von der Fläche abweicht, zum Beispiel ohne unbeheizten Wintergarten; die Heizkostenabrechnung verwendet sie.
- **Zimmer** von 0,5 bis 99,5 in halben Schritten.

<!-- requirement 002, decision 97, requirement 021 -->

## Sozialbindung {#subsidized}

Für öffentlich geförderte Wohnungen kreuzen Sie **Sozialbindung (öffentlich gefördert)** an und geben das Ende der Bindung ein (**Sozialbindung bis**). Die Liste der Einheiten kennzeichnet sie, und die Anwendung legt sechs Monate vor dem Ende der Bindung eine Aufgabe an.

Nach dem Ende der Bindung zeigt die Einheit **Bindung abgelaufen – Bestätigung offen**, und die Anwendung legt die Aufgabe „Ende der Mietpreisbindung bestätigen" an. Die Bindung endet nicht von selbst: Ein Administrator oder Objektbetreuer klickt in der Liste der Einheiten auf **Ende bestätigen**, oder ein Eigentümer der Einheit bestätigt im Eigentümerportal – eine Bestätigung genügt. Wählen Sie

- **Die Bindung ist beendet – die Wohnung ist nicht mehr öffentlich gefördert**: Die Einheit verliert die Kennzeichnung; die Liste zeigt „Mietpreisbindung beendet am …, bestätigt von …".
- **Die Bindung wurde verlängert**: Geben Sie das neue Ende ein (**Verlängert bis**); die Einheit bleibt gefördert.

![Ende einer Mietpreisbindung bestätigen](units-subsidy-end.png)

Hat ein Eigentümer im Portal bestätigt, erhält die zuständige Person der Liegenschaft eine Aufgabe zur Prüfung. Hat die Verwaltung bestätigt, werden die Eigentümer mit Portalzugang per E-Mail informiert. Mietverträge geförderter Wohnungen werden auf einen Wohnberechtigungsschein geprüft, siehe [WBS-Prüfung](leases.md#wbs-check).

<!-- decision 51, open question 1 of the domain model; requirement 048, decisions 143, 144 -->

## Die Einheitenseite {#unit-page}

Jede Einheit hat eine eigene Seite mit allem, was zu ihr gehört, auch über Mieterwechsel hinweg und während sie leer steht. Sie öffnen sie mit dem Namen der Einheit in der Einheitentabelle der Liegenschaft, über die Einheiten eines Mietvertrags, über eine Aufgabe der Einheit oder aus der Leerstandsliste der Übersicht.

Die Seite hat die Bereiche **Übersicht**, **Vermietung** (**Mietverträge**), **Betrieb** (**Zähler und Komponenten**, **Tickets und Aufgaben**, **Prozesse**) und **Akte** (**Bilder**, **Dokumente**, **Kommunikation**); Administratoren und Objektbetreuer öffnen die Historie mit **Historie** unter dem Titel.

![Einheitenseite](units-unit-page.png)

- **Kopf:** Liegenschaft und Gebäude als Links, Art, Titelbild und der Status – **Vermietet**, **Leer seit …** (der Tag nach dem Ende des letzten Mietvertrags) oder **Kein Mietvertrag**, wenn nie ein Mietvertrag erfasst wurde (leer oder vom Eigentümer genutzt, zum Beispiel in einer WEG); bei einem künftigen Mietvertrag zusätzlich **Vermietet ab …**. Eine ausstehende Bestätigung der Sozialbindung und eine archivierte Liegenschaft sind ebenfalls markiert. **Bearbeiten** öffnet das Formular der Einheit.
- **Übersicht:** Stammdaten und Ausstattung, die Sozialbindung, die heute gültigen Umlagewerte (zum Beispiel der Miteigentumsanteil), die aktuellen Eigentümer mit Anteil – die Eigentümer der Einheit oder die der ganzen Liegenschaft mit dem Hinweis „über die Liegenschaft“ – und der aktuelle Mietvertrag mit Mietern, Zeitraum, Miete, Nettokaltmiete pro m² und Kaution. Bei einer WEG-Einheit führt ein Link zum Hausgeldkonto. „Für diese Einheit ist kein Eigentümer erfasst“ weist auf ein fehlendes Eigentum hin.
- **Mietverträge:** siehe [Mietverträge und Leerstand](units.md#unit-leases).
- **Zähler und Komponenten:** die Zähler und Bauteile der Einheit und ihres Gebäudes, mit Ablesungen, Zählerwechsel und Wartung wie auf der Liegenschaftsseite.
- **Bilder:** die Galerie der Einheit, einschließlich der Fotos aus Übergabeprotokollen und Tickets. Bilder der Einheit lassen sich in Gruppen mit Vorher und Nachher ablegen; siehe [Bildergruppen](properties.md#picture-groups).
- **Tickets und Aufgaben:** die offenen Tickets der Einheit und die Aufgaben der Einheit und ihrer Mietverträge; neue Tickets und Aufgaben werden für die Einheit angelegt.
- **Dokumente:** die Dokumente der Einheit (neue Uploads gehören zu ihr) und darunter die Dokumente jedes ihrer Mietverträge.
- **Prozesse:** an der Einheit gestartete Checklisten, siehe [Prozesse](processes.md).
- **Historie:** die Änderungen der Einheit, für Administratoren und Objektbetreuer; die anderen Rollen sehen unter dem Titel, wer die Einheit angelegt und zuletzt geändert hat.

**Weitere Aktionen** › **Termin planen** öffnet einen neuen Termin zur Einheit mit der Anschrift der Liegenschaft, siehe [Einen Termin anlegen](calendar.md#create).

<!-- requirement 058, decision 166; requirement 216 -->

## Mietverträge und Leerstand {#unit-leases}

Der Reiter **Mietverträge** listet alle Mietverträge der Einheit, die neuesten zuerst, mit Mietern, Zeitraum, Status und Miete, und dazwischen die Leerstandszeiten mit ihren Tagen, zum Beispiel „Leerstand – 59 Tage“ für 01.01.2027 – 28.02.2027. Ein Leerstand, der noch andauert, zeigt die bisherigen Tage.

![Mietverträge und Leerstand einer Einheit](units-unit-leases.png)

- Nur aktivierte Mietverträge belegen die Einheit; Entwürfe werden aufgeführt, die Einheit gilt aber als leer.
- Vor dem ersten erfassten Mietvertrag wird nichts angezeigt, weil die Zeit davor dem Programm unbekannt ist.
- Ein Mietvertrag über mehrere Einheiten (zum Beispiel Wohnung mit Garage) erscheint bei jeder von ihnen; die Einheiten stehen unter den Mietern, und Miete und Miete pro m² gelten für den ganzen Vertrag.

<!-- requirement 058 -->

## Einheiten ändern, verschieben und löschen {#edit}

- Mit dem Stift (**Bearbeiten**) in der Zeile der Einheit ändern Sie sie; der Papierkorb (**Löschen**) löscht sie. Sie können eine Einheit in ein anderes Gebäude derselben Liegenschaft verschieben, aber nicht in eine andere Liegenschaft.
- Die Bezeichnung einer Einheit ist innerhalb ihres Gebäudes eindeutig.
- Eine Einheit kann nur gelöscht werden, solange sie keine Eigentümer, keine Mietverträge und keine Dokumente hat. Eine Einheit, die nicht mehr vermietet ist, steht einfach leer.

## Bauteile und Wartung {#components}

Der Abschnitt **Bauteile und Wartung** der Liegenschaft listet die Bauteile ihrer Gebäude und Einheiten mit der Zahl ihrer Prüfungen und der **Nächsten Prüfung**.

![Bauteile und Wartung](units-components.png)

1. Klicken Sie auf **Bauteil hinzufügen** und wählen Sie die **Art** (Rauchwarnmelder, Heizungsanlage, Aufzug …), einen Namen und das **Gebäude oder die Einheit**, zu der es gehört.
2. Auf Wunsch geben Sie das Einbaujahr, das Ende der Gewährleistung und eine Beschreibung ein.

Wartungen und Prüfungen eines Bauteils planen Sie im [Prüfplan](inspection-plan.md#create) – ein Bauteil kann mehrere haben, zum Beispiel ein Aufzug Wartung, Haupt- und Zwischenprüfung.

<!-- decisions 51, 55, 467; requirements 017, 175 -->

## Wiedervermietung {#reletting}

**Inserat vorbereiten** an einer freien Einheit oder einer mit befristetem bzw. gekündigtem Vertrag startet das Inserat mit Exposé, Anzeigentext und einer öffentlichen Seite für Bewerber. Siehe [Wiedervermietung](reletting.md#listing). <!-- requirement 180 -->

## Gut zu wissen {#good-to-know}

- Eine überfällige nächste Prüfung wird rot angezeigt.
- Wird ein Bauteil gelöscht, werden auch seine Prüfungen und deren offene Aufgaben gelöscht.
- Die Wartung von Rauchwarnmeldern kann auf Mieter umgelegt werden, die Miete von Rauchwarnmeldern standardmäßig nicht (siehe die Kostenarten der Nebenkostenabrechnung).

<!-- decision 7, requirement 017 -->

## Verwandte Kapitel {#related}

- [Liegenschaften und Gebäude](properties.md)
- [Bilder von Liegenschaften und Einheiten](properties.md#pictures)
- [Eigentümer](ownership.md)
