# Portalzugang für Mieter und Eigentümer

Mieter und Eigentümer können ein eigenes Portal nutzen: Mieter sehen Mietvertrag, Mietkonto, Dokumente und Abrechnungen und melden Schäden; Eigentümer sehen ihre Immobilien, Eigentümerabrechnungen und – in einer WEG – Hausgeld, Wirtschaftsplan, Abrechnungen, Versammlungen und Beschlüsse. Hier geben Sie ihnen Zugang und entscheiden, welche Dokumente sie sehen.

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer** und **Sachbearbeiter** laden ins Portal ein, erstellen Zugangscodes und geben Dokumente frei.
- **Administratoren** und **Objektbetreuer** deaktivieren Portalzugänge.

<!-- decision 90 -->

## Zugang geben {#invite}

Öffnen Sie den Kontakt und den Abschnitt **Portalzugang**:

![Portalzugang eines Kontakts](portals-staff-access.png)

- **Per E-Mail einladen:** Der Kontakt erhält eine E-Mail mit einem Link, der 30 Tage gültig ist. Er registriert sich (oder meldet sich an) und bestätigt den Zugang.
- **Per E-Mail einladen** schickt Mietern die Einladung in das Mieterportal und Eigentümern die Einladung in das Eigentümerportal – jeweils mit eigener Vorlage unter **Einstellungen** › **Vorlagen**. <!-- decision 398 -->
- **Zugangscode per Brief:** schreibt sofort den Brief **Zugang zum Online-Portal** mit einem neuen Code, der 90 Tage gültig ist, lädt ihn als PDF zum Drucken herunter und legt ihn beim Kontakt unter **Briefe** ab. Der Code steht nur im Brief. Der Kontakt öffnet die Adresse aus dem Brief und gibt den Code dort ein. Den Text des Briefs ändern Sie unter **Briefvorlagen**. <!-- decision 397 -->
- Der Brief mit Zugangscode braucht eine Postanschrift: die aktuelle Anschrift des Kontakts oder bei einem Mieter mit genau einem laufenden Mietverhältnis die Anschrift der gemieteten Wohnung. Fehlt beides, wird er mit einer Meldung abgelehnt, es entsteht kein Code und ein früherer Code bleibt gültig; tragen Sie zuerst eine Anschrift beim Kontakt ein. <!-- requirement 217, decision 617 -->

Eine Anmeldung kann Mieter und Eigentümer zugleich sein. Eine Anmeldung gehört zu einem Kontakt einer Organisation; Portalnutzer sehen den Bereich der Verwaltung nie.

<!-- decision 89, ADR-019 -->

## Dokumente freigeben {#sharing}

- Dokumente, die die Anwendung für einen Mieter erstellt – Briefe (auch Mahnungen), Nebenkostenabrechnungen, Übergabeprotokolle, Mieterhöhungserklärungen –, werden beim Versand automatisch freigegeben.
- Hochgeladene Dokumente werden nur freigegeben, wenn Sie sie im Abschnitt Dokumente freigeben (**Im Portal freigeben** bzw. **Für Eigentümer im Portal freigeben** bei Dokumenten für Eigentümer). **Zurückziehen** nimmt die Freigabe zurück.
- Eigentümer, die ihre Einheit verkauft haben, sehen nur, was bis zum Ende ihres Eigentums freigegeben war.

<!-- decisions 92, 116 -->

## Schadensmeldungen aus dem Portal {#tickets}

Mieter melden Schäden mit Fotos im Portal. Die Meldung wird ein Ticket mit dem Status **Neu**, gekennzeichnet als „Im Portal gemeldet“. Der Mieter sieht den Status und die Kommentare, die Sie als **Für die meldende Person im Portal sichtbar** markieren; interne Vorgänge (Handwerker, Kostenrahmen, Rechnungen) bleiben verborgen. Siehe [Tickets](tickets.md#detail).

<!-- decision 93 -->

## Änderungen durch Mieter {#requests}

Mieter ändern ihre Telefonnummern und ihre E-Mail-Adresse für Benachrichtigungen direkt im Portal (im Änderungsprotokoll festgehalten). Änderungen von Name, Adresse oder Bankverbindung und alle anderen Anliegen kommen als Anfragen: siehe [Anfragen aus dem Portal](requests.md).

<!-- decision 94 -->

## Zugang deaktivieren {#deactivate}

**Deaktivieren** beendet den Portalzugang eines Kontakts sofort. Automatisch deaktiviert wird ein Zugang sechs Monate nach dem Ende des letzten Mietvertrags oder Eigentums des Kontakts – späte Abrechnungen lassen sich bis dahin noch lesen.

<!-- decision 89 -->

## Gut zu wissen {#good-to-know}

- Benachrichtigungs-E-Mails enthalten nur einen Link, keinen Inhalt; Portalnutzer können sie abschalten.
- Ehemalige Mieter sehen, was bis zum Ende ihres Mietvertrags für die Liegenschaft oder Einheit freigegeben wurde; Dokumente des Mietvertrags selbst bleiben sichtbar. Eigentümer sehen Dokumente ihrer Einheit, die ab ihrem ersten Tag freigegeben wurden.
- Das Portal zeigt nie andere Mieter oder Eigentümer – außer wo das WEG-Recht es verlangt (Anwesenheit und Abstimmungen im Protokoll, Beschlusssammlung) für Eigentümer derselben Gemeinschaft.
- Mitglieder des Verwaltungsbeirats sehen zusätzlich die Rechnungen ihrer Gemeinschaft.
- Eigentümer vermieteter Einheiten sehen die Seite „Entwicklung“ mit Diagrammen ihrer Einheiten – die Beträge ihrer Eigentümerabrechnungen, Leerstand und Kosten, ohne Namen von Mietern. Abschalten lässt sie sich in den [Einstellungen der Organisation](organization-settings.md#settings).

<!-- decisions 95, 114, 116 -->

## Verwandte Kapitel {#related}

- [Kontakte](contacts.md)
- [Dokumente](documents.md#portal)
