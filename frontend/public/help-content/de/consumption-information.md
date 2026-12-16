# Verbrauchsinformation

Wo fernablesbare Zähler eingebaut sind, müssen Mieter jeden Monat ihren Verbrauch erhalten. OpenTenancy holt den monatlichen Verbrauch von den Messdiensten – über deren Webservice oder als Datei – und schickt jedem Mieter die monatliche Information ins Portal, per E-Mail oder als Brief.

## Wer darf das? {#permissions}

**Administratoren** legen den Zugang zu einem Messdienst an, ändern und löschen ihn (er enthält Passwörter). **Administratoren** und **Verwalter** testen die Verbindung, rufen ab, importieren Dateien, ordnen die Einheiten zu und erstellen die Information; für die Briefe zum Drucken braucht es das Recht, Briefe zu schreiben. Alle sehen den Verbrauch auf der Seite der Einheit. Mieter sehen im Portal nur ihren eigenen Verbrauch.

<!-- decision 522 -->

## Messdienste {#metering-services}

**Einstellungen** › **Organisation** › **Messdienste** zeigt die Messdienste mit ihren Abrechnungseinheiten, dem letzten Abruf und Problemen.

![Messdienste](consumption-information-services.png)

1. Klicken Sie auf **Messdienst hinzufügen** und geben Sie den **Name** ein.
2. Wählen Sie, wie die **Daten kommen als**:
   - **Webservice mit Benutzer und Passwort** oder **Webservice mit OAuth-2.0-Client**: Geben Sie die **Adresse des Webservices** und die Zugangsdaten aus Ihrem Vertrag mit dem Messdienst ein.
   - **Dateien (CSV oder Excel)**: Der Messdienst schickt Dateien, die Sie importieren.
3. **Speichern**. **Verbindung testen** meldet sich an und zählt die Abrechnungseinheiten.

<!-- requirement 183, decision 522 -->

## Abruf über den Webservice {#web-service}

Viele Messdienste bieten den in ihrem Verband (bved/ARGE HeiWaKo) vereinbarten Webservice „consumption-data“ an. OpenTenancy ruft jede Nacht ab: die Abrechnungseinheiten, dann jeden neuen oder geänderten Monat der letzten zwei Jahre. **Jetzt abrufen** tut das sofort. Schlägt der Abruf drei Nächte in Folge fehl, erhalten die Administratoren eine Benachrichtigung; die Karte nennt das Problem, z. B. **Anmeldung abgelehnt**.

## Datei importieren {#file-import}

1. Klicken Sie auf der Karte des Messdienstes auf **Datei importieren** und **Datei wählen** (CSV oder Excel, eine Zeile je Nutzeinheit, Monat und Dienst).
2. Benennen Sie die Spalten: **Abrechnungseinheit**, **Nutzeinheit**, **Monat**, **Dienst**, **Verbrauch**, **Einheit** und optional **Durchschnittsnutzer (optional)**. Sie werden für die nächste Datei dieses Messdienstes gespeichert.
3. **Importieren**. Nicht lesbare Zeilen werden mit ihrer Nummer genannt; alle anderen werden gespeichert.

Monate dürfen als 2026-11, 11/2026 oder 30.11.2026 geschrieben sein, Dienste als Heizung, Warmwasser, Kaltwasser (auch englisch), Einheiten als kWh, m³ oder Einheiten (der Heizkostenverteiler).

<!-- decision 522 -->

## Abrechnungs- und Nutzeinheiten zuordnen {#mapping}

Der Messdienst zählt in **Abrechnungseinheiten** (meist eine Liegenschaft) und **Nutzeinheiten** (meist eine Einheit). Wählen Sie unter den Karten die **Liegenschaft** jeder Abrechnungseinheit und die **Einheit** jeder Nutzeinheit. OpenTenancy schlägt sie vor, wenn die Daten unsere Nummern tragen: den Namen der Liegenschaft und den Namen der Einheit (z. B. „WE 01“). Bemerkungen des Messdienstes, z. B. **Keine Funkausstattung**, stehen neben den Einheiten.

<!-- decision 523 -->

## Die monatliche Information {#information}

Jede Nacht erstellt OpenTenancy nach dem Abruf die Information des Vormonats für jede Einheit, deren Daten angekommen sind, für den Mieter, dessen Mietvertrag am letzten Tag dieses Monats läuft:

- Verbrauch je Dienst in kWh (Wasser in m³), verglichen mit dem **Vormonat**, dem **Vorjahresmonat** und dem **Durchschnittsnutzer** des Messdienstes,
- ein Hinweis bei geschätzten oder fehlerhaften Werten und bei nicht in kWh umgerechneten Einheiten der Heizkostenverteiler,
- der rechtliche Hintergrund und dass die Verwaltung Fragen beantwortet.

Wer sie wie erhält:

- Mieter mit Portalzugang: im Portal unter **Verbrauch** – das PDF wird für den Mietvertrag freigegeben, und sie erhalten eine Benachrichtigung,
- andere Mieter mit E-Mail-Adresse: per E-Mail mit dem PDF,
- alle übrigen: **Briefe zum Drucken** unter **Verbrauchsinformation** lädt alle Briefe des Monats als ein PDF. Entstehen nachts neue Briefe, erhalten Sie eine [Benachrichtigung](notifications.md#occasions). <!-- requirement 211, decision 599 -->

**Information jetzt erstellen** erstellt die Information des gewählten Monats sofort, z. B. nach einem Import. Jede Einheit erhält jeden Monat nur einmal.

<!-- decisions 524–525 -->

## Verbrauch an Einheit und Liegenschaft {#staff}

Der Reiter **Zähler** einer Einheit zeigt **Verbrauch vom Messdienst**: je Dienst ein Diagramm mit dem Durchschnittsnutzer, die Bemerkungen des neuesten Monats und die zuletzt versandte Information. An der Liegenschaft zeigt **Verbrauchsdaten der Einheiten** jede Einheit mit ihrem neuesten Monat – nicht zugeordnete Einheiten oder Einheiten ohne Daten fallen auf.

![Verbrauch einer Einheit](consumption-information-unit.png)

## Gut zu wissen {#good-to-know}

- Passwörter und Client-Secrets werden verschlüsselt gespeichert und nie wieder angezeigt; lassen Sie das Feld leer, um sie zu behalten. Wenn Sie die Adresse des Webservice oder die Token-Adresse ändern, geben Sie Passwort oder Client-Secret erneut ein: Ein gespeichertes Secret geht nie an eine Adresse, für die es nicht eingegeben wurde. <!-- open-source audit, finding 5.4 -->
- Die Information betrifft den Vormonat; Daten, die bis zu zwei Monate später ankommen, werden in der Nacht ihres Eintreffens versandt.
- Wechselt der Mietvertrag im Monat, erhält der Mieter des letzten Monatstags die Information.
- Einheiten ohne fernablesbare Zähler erhalten keine Information.
- Die jährliche Heizkostenabrechnung bleibt wie bisher; die Monatswerte dienen nur der Information.
- Zählerstände für die Heizkostenabrechnung aus dem Webservice und der jährliche Datenaustausch (bved-Standard 3.10) gehören nicht dazu.
- Bei einer Installation aus dem Selbsthosting-Paket darf die Adresse des Webservice nicht in das Netz der Installation selbst zeigen; OpenTenancy lehnt sie mit einer Meldung ab. <!-- requirement 188, decision 548 -->

<!-- requirement 183, decision 526 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

Seit 2022 verlangt die Heizkostenverordnung, dass der Vermieter die Nutzer monatlich über ihren Verbrauch informiert, wo fernablesbare Zähler eingebaut sind (§ 6a HeizkostenV): Verbrauch des Vormonats, verglichen mit dem Vormonat, dem Vorjahresmonat und einem Durchschnittsnutzer. Die Information darf im Portal oder per E-Mail erfolgen. Fehlt sie, dürfen Mieter die Heizkosten um 3 % kürzen (§ 12 HeizkostenV). Keine Rechtsberatung.

<!-- requirement 183 -->

## Verwandte Kapitel {#related}

- [Zähler und Zählerstände](meters.md)
- [Heizkosten](heating-costs.md)
- [Portalzugang für Mieter und Eigentümer](portals-staff.md)
