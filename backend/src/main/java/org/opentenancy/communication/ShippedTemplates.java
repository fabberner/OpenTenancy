package org.opentenancy.communication;

import java.util.List;
import java.util.Optional;

/**
 * The templates every organization gets (decision 60), in German and English (requirement 057, decision 165: the
 * English texts are not legally reviewed). They are created when an organization first lists its templates and can be
 * changed; "reset" restores the text below. Key German legal terms are given in brackets in English (decision 164).
 */
final class ShippedTemplates {

    record Shipped(String code, String name, TemplateCategory category, String subject, String body, String language) {

        Shipped(String code, String name, TemplateCategory category, String subject, String body) {
            this(code, name, category, subject, body, "de");
        }
    }

    /** The access code letter of the portal (requirement 150). */
    static final String PORTAL_ACCESS = "PORTAL_ACCESS";

    private static final String CLOSING = """
            Mit freundlichen Grüßen

            {{organization.name}}""";

    static final List<Shipped> GERMAN = List.of(
            new Shipped("TENANT_LETTER", "Schreiben an Mieter", TemplateCategory.TENANT,
                    "Ihr Mietverhältnis {{lease.reference}}", """
                    {{recipient.salutation}}

                    [Ihr Text]

                    """ + CLOSING),
            new Shipped("CONTACT_LETTER", "Schreiben an Kontakt", TemplateCategory.CONTACT, "[Betreff]", """
                    {{recipient.salutation}}

                    [Ihr Text]

                    """ + CLOSING),
            new Shipped("APPOINTMENT", "Terminankündigung", TemplateCategory.TENANT,
                    "Terminankündigung für {{unit.names}}", """
                    {{recipient.salutation}}

                    für Ihre Wohnung in der {{property.address}} ({{unit.names}}) ist folgender Termin geplant:

                    **[Anlass, z. B. Ablesung der Zähler oder Wartung der Rauchwarnmelder]**
                    **Datum und Uhrzeit:** [Datum], [Uhrzeit]

                    Bitte ermöglichen Sie den Zugang zur Wohnung. Falls Sie den Termin nicht wahrnehmen können, \
                    melden Sie sich bitte rechtzeitig bei uns, damit wir einen anderen Termin vereinbaren können.

                    """ + CLOSING),
            new Shipped("CONTRACTOR_ORDER", "Handwerkerauftrag", TemplateCategory.CONTRACTOR,
                    "Auftrag {{ticket.reference}}: {{ticket.title}}", """
                    {{recipient.salutation}}

                    hiermit beauftragen wir Sie mit folgenden Arbeiten:

                    **{{ticket.title}}**
                    {{ticket.description}}

                    **Objekt:** {{property.name}}, {{property.address}}
                    **Ort:** {{ticket.place}}
                    **Kostenrahmen:** {{ticket.costLimit}}

                    Bitte stimmen Sie einen Termin direkt mit den Bewohnern ab und informieren Sie uns vorab, falls \
                    der Kostenrahmen nicht ausreicht. Bitte geben Sie auf Ihrer Rechnung die Auftragsnummer \
                    {{ticket.reference}} an.

                    """ + CLOSING),
            new Shipped("CO_RESIDENT_PERMISSION", "Erlaubnis zur Aufnahme einer Person", TemplateCategory.PERMISSION,
                    "Aufnahme einer Person in Ihre Wohnung – {{lease.reference}}", """
                    {{recipient.salutation}}

                    Sie haben uns mitgeteilt, dass {{permission.period}} folgende Person in Ihre Wohnung \
                    {{property.address}}, {{unit.names}} einzieht: {{permission.persons}}.

                    Hiermit erteilen wir die Erlaubnis, diese Person in die Wohnung aufzunehmen (§ 540 BGB). Die \
                    übrigen Bestimmungen Ihres Mietvertrags bleiben unberührt. Die Zahl der Personen für die \
                    Umlage der Betriebskosten ändert sich ab diesem Tag.

                    {{permission.conditions}}

                    """ + CLOSING),
            new Shipped("SUBLEASE_PERMISSION", "Erlaubnis zur Untervermietung", TemplateCategory.PERMISSION,
                    "Erlaubnis zur Untervermietung – {{lease.reference}}", """
                    {{recipient.salutation}}

                    Sie haben die Erlaubnis zur Untervermietung ({{permission.scope}}) Ihrer Wohnung \
                    {{property.address}}, {{unit.names}} an {{permission.persons}} beantragt.

                    Hiermit erteilen wir die Erlaubnis zur Untervermietung für den Zeitraum {{permission.period}} \
                    (§§ 540, 553 BGB).

                    {{permission.conditions}}

                    Sie bleiben uns gegenüber für die Einhaltung des Mietvertrags verantwortlich, auch für das \
                    Verhalten der Untermieter. Die Erlaubnis gilt nur für die genannten Personen und den genannten \
                    Zeitraum.

                    """ + CLOSING),
            new Shipped("SUBLEASE_REFUSAL", "Ablehnung der Untervermietung", TemplateCategory.PERMISSION,
                    "Ihr Antrag auf Untervermietung – {{lease.reference}}", """
                    {{recipient.salutation}}

                    Sie haben die Erlaubnis zur Untervermietung ({{permission.scope}}) Ihrer Wohnung \
                    {{property.address}}, {{unit.names}} an {{permission.persons}} für den Zeitraum \
                    {{permission.period}} beantragt.

                    Diese Erlaubnis können wir leider nicht erteilen. Grund: {{permission.reason}}

                    """ + CLOSING),
            new Shipped("CHANGE_OF_LANDLORD", "Vermieterwechsel", TemplateCategory.SALE,
                    "Wechsel des Vermieters – {{lease.reference}}", """
                    {{recipient.salutation}}

                    die Wohnung {{unit.names}}, {{property.address}}, wurde verkauft. Seit der Eintragung im \
                    Grundbuch am {{sale.landRegisterDate}} ist {{sale.buyers}} Eigentümer und damit Ihr Vermieter \
                    (§ 566 BGB). Bisheriger Eigentümer: {{sale.sellers}}.

                    Ihr Mietvertrag {{lease.reference}} besteht unverändert fort. Die Verwaltung, die Bankverbindung \
                    für Ihre Miete und der Verwendungszweck bleiben gleich; bitte zahlen Sie wie bisher. Ihre \
                    Mietsicherheit geht auf den neuen Eigentümer über (§ 566a BGB).

                    Bei Fragen erreichen Sie uns wie gewohnt.

                    """ + CLOSING),
            new Shipped("WEG_SALE_CONSENT", "Zustimmung des Verwalters zur Veräußerung (§ 12 WEG)",
                    TemplateCategory.SALE_CONSENT, "Zustimmung zur Veräußerung – {{sale.units}}", """
                    {{recipient.salutation}}

                    als Verwalter der Wohnungseigentümergemeinschaft {{property.name}}, {{property.address}}, \
                    stimmen wir gemäß § 12 WEG und der Teilungserklärung der Veräußerung von {{sale.units}} durch \
                    {{sale.sellers}} an {{sale.buyers}} zu.

                    Der Übergang von Nutzen und Lasten ist für den {{sale.transferDate}} vorgesehen. Hausgeld bis zu \
                    diesem Tag schuldet der Verkäufer, Rückstände bleiben auf seinem Konto.

                    """ + CLOSING),
            new Shipped("MOVE_IN_CONFIRMATION", "Einzugsbestätigung", TemplateCategory.TENANT,
                    "Bestätigung Ihres Einzugs", """
                    {{recipient.salutation}}

                    wir bestätigen Ihren Einzug in die Wohnung {{unit.names}}, {{property.address}}, zum \
                    {{lease.moveInDate}}. Ihr Mietverhältnis hat die Nummer {{lease.reference}}; bitte geben Sie \
                    diese bei allen Zahlungen und Schreiben an.

                    Wir wünschen Ihnen ein schönes Wohnen.

                    """ + CLOSING),
            new Shipped("RENT_INCREASE_INDEX", "Mieterhöhung Indexmiete (§ 557b BGB)",
                    TemplateCategory.RENT_INCREASE, "Anpassung der Indexmiete – {{lease.reference}}", """
                    {{recipient.salutation}}

                    nach der im Mietvertrag vereinbarten Indexmiete (§ 557b BGB) passen wir die Nettokaltmiete an \
                    die Entwicklung des vom Statistischen Bundesamt ermittelten Verbraucherpreisindex für \
                    Deutschland an.

                    **Index bisher:** {{increase.indexOldValue}} ({{increase.indexOldMonth}})
                    **Index aktuell:** {{increase.indexNewValue}} ({{increase.indexNewMonth}})
                    **Veränderung:** {{increase.indexChange}}

                    **Bisherige Nettokaltmiete:** {{increase.currentRent}}
                    **Neue Nettokaltmiete:** {{increase.newRent}}
                    **Erhöhung:** {{increase.difference}}

                    Die neue Nettokaltmiete ist ab dem {{increase.effectiveDate}} zu zahlen. Die Vorauszahlungen \
                    auf die Betriebskosten bleiben unverändert.

                    """ + CLOSING),
            new Shipped("DEPOSIT_SETTLEMENT", "Kautionsabrechnung", TemplateCategory.DEPOSIT,
                    "Abrechnung Ihrer Mietsicherheit – {{lease.reference}}", """
                    {{recipient.salutation}}

                    Ihr Mietverhältnis {{lease.reference}} ({{property.address}}, {{unit.names}}) ist beendet. \
                    Wir rechnen Ihre Mietsicherheit wie folgt ab{{deposit.legal}}:

                    **Kaution einschließlich Zinsen:** {{deposit.balance}}
                    **Abzüge:**
                    {{deposit.deductions}}
                    **Einbehalt:** {{deposit.retention}} {{deposit.retentionReason}}
                    **Auszahlung:** {{deposit.payout}}

                    Den Auszahlungsbetrag überweisen wir auf das Konto {{deposit.iban}}. {{deposit.retentionNote}}

                    """ + CLOSING),
            new Shipped("DEPOSIT_RELEASE", "Freigabe des Kautionseinbehalts", TemplateCategory.DEPOSIT,
                    "Freigabe des Einbehalts Ihrer Mietsicherheit – {{lease.reference}}", """
                    {{recipient.salutation}}

                    die Nebenkostenabrechnung liegt vor. Den Einbehalt aus Ihrer Mietsicherheit rechnen wir wie \
                    folgt ab:

                    **Einbehalt:** {{deposit.retention}}
                    **Verrechnete Nachzahlung:** {{deposit.backPayment}}
                    **Auszahlung:** {{deposit.payout}}

                    Den Auszahlungsbetrag überweisen wir auf das Konto {{deposit.iban}}. Damit ist Ihre \
                    Mietsicherheit vollständig abgerechnet.

                    """ + CLOSING),
            new Shipped(PORTAL_ACCESS, "Zugang zum Online-Portal", TemplateCategory.CONTACT,
                    "Ihr Zugang zum Online-Portal von {{organization.name}}", """
                    {{recipient.salutation}}

                    ab sofort können Sie unser Online-Portal nutzen. Dort finden Sie Ihre Dokumente und \
                    Abrechnungen, melden Schäden, stellen Anfragen und teilen uns Zählerstände mit – jederzeit, \
                    auch vom Smartphone.

                    **So melden Sie sich an:**
                    1. Öffnen Sie {{portal.url}}
                    2. Melden Sie sich an oder registrieren Sie sich mit Ihrer E-Mail-Adresse und einem Passwort.
                    3. Geben Sie diesen Zugangscode ein: **{{portal.accessCode}}**

                    Der Zugangscode gilt 90 Tage und nur einmal; bitte geben Sie ihn nicht weiter. Ist er \
                    abgelaufen, senden wir Ihnen gern einen neuen.

                    """ + CLOSING),
            new Shipped("RENT_INCREASE_COMPARATIVE", "Mieterhöhung Vergleichsmiete (§ 558 BGB)",
                    TemplateCategory.RENT_INCREASE, "Mieterhöhungsverlangen – {{lease.reference}}", """
                    {{recipient.salutation}}

                    hiermit bitten wir Sie, einer Erhöhung der Nettokaltmiete bis zur ortsüblichen Vergleichsmiete \
                    (§ 558 BGB) zuzustimmen.

                    **Bisherige Nettokaltmiete:** {{increase.currentRent}}
                    **Neue Nettokaltmiete:** {{increase.newRent}}
                    **Erhöhung:** {{increase.difference}}
                    **Wirksam ab:** {{increase.effectiveDate}}

                    **Begründung:** {{increase.justification}}

                    Die Kappungsgrenze und die Jahressperrfrist sind eingehalten. Bitte erklären Sie Ihre \
                    Zustimmung bis zum {{increase.consentDeadline}}. Die Vorauszahlungen auf die Betriebskosten \
                    bleiben unverändert.

                    """ + CLOSING));


    private static final String NOTICE_CLOSING = """
            Vielen Dank für Ihr Verständnis.

            {{organization.name}}""";

    /** Circulars to all tenants of a property and stairwell notices (requirement 178, decision 492). */
    static final List<Shipped> CIRCULARS_GERMAN = List.of(
            new Shipped("CIRCULAR_WATER", "Rundschreiben: Wasserabsperrung", TemplateCategory.CIRCULAR,
                    "Wasserabsperrung am {{circular.date}}", """
                    Liebe Bewohnerinnen und Bewohner,

                    wegen Arbeiten an der Wasserleitung ist das Wasser im Haus {{property.address}} abgestellt:

                    **Datum:** {{circular.date}}
                    **Zeit:** {{circular.from}} bis {{circular.to}} Uhr

                    Bitte stellen Sie sich in dieser Zeit Wasser bereit und lassen Sie die Wasserhähne geschlossen. \
                    Nach dem Wiederaufdrehen kann das Wasser kurz trüb sein; lassen Sie es dann einige Zeit laufen.

                    """ + NOTICE_CLOSING, "de"),
            new Shipped("CIRCULAR_HEATING", "Rundschreiben: Heizung", TemplateCategory.CIRCULAR,
                    "Arbeiten an der Heizung am {{circular.date}}", """
                    Liebe Bewohnerinnen und Bewohner,

                    an der Heizungsanlage im Haus {{property.address}} wird gearbeitet. Heizung und Warmwasser \
                    können in dieser Zeit ausfallen:

                    **Datum:** {{circular.date}}
                    **Zeit:** {{circular.from}} bis {{circular.to}} Uhr

                    Wir bemühen uns, die Arbeiten so schnell wie möglich abzuschließen.

                    """ + NOTICE_CLOSING, "de"),
            new Shipped("CIRCULAR_READING", "Rundschreiben: Ablesetermin", TemplateCategory.CIRCULAR,
                    "Ablesung der Zähler am {{circular.date}}", """
                    Liebe Bewohnerinnen und Bewohner,

                    im Haus {{property.address}} werden die Zähler und Heizkostenverteiler abgelesen:

                    **Datum:** {{circular.date}}
                    **Zeit:** {{circular.from}} bis {{circular.to}} Uhr
                    **Treffpunkt:** {{circular.place}}

                    Bitte ermöglichen Sie den Zugang zu Ihrer Wohnung oder beauftragen Sie eine Person Ihres \
                    Vertrauens. Wenn Sie verhindert sind, melden Sie sich bitte rechtzeitig bei uns.

                    """ + NOTICE_CLOSING, "de"),
            new Shipped("CIRCULAR_CONSTRUCTION", "Rundschreiben: Bauarbeiten", TemplateCategory.CIRCULAR,
                    "Bauarbeiten ab dem {{circular.date}}", """
                    Liebe Bewohnerinnen und Bewohner,

                    ab dem {{circular.date}} finden im Haus {{property.address}} Bauarbeiten statt:

                    **Ort:** {{circular.place}}
                    **Arbeitszeiten:** {{circular.from}} bis {{circular.to}} Uhr

                    [Art und Dauer der Arbeiten]

                    Es kann zu Lärm und Einschränkungen kommen. Wir bitten um Ihr Verständnis.

                    """ + NOTICE_CLOSING, "de"),
            new Shipped("CIRCULAR_CHIMNEY", "Rundschreiben: Schornsteinfeger", TemplateCategory.CIRCULAR,
                    "Schornsteinfeger am {{circular.date}}", """
                    Liebe Bewohnerinnen und Bewohner,

                    der Schornsteinfeger kommt in das Haus {{property.address}}:

                    **Datum:** {{circular.date}}
                    **Zeit:** {{circular.from}} bis {{circular.to}} Uhr

                    Die Prüfung ist gesetzlich vorgeschrieben. Bitte ermöglichen Sie den Zugang zu Ihrer Wohnung, \
                    soweit dort Feuerstätten oder Abgasleitungen vorhanden sind.

                    """ + NOTICE_CLOSING, "de"),
            new Shipped("CIRCULAR_CLEANING", "Rundschreiben: Treppenhausreinigung", TemplateCategory.CIRCULAR,
                    "Reinigung des Treppenhauses", """
                    Liebe Bewohnerinnen und Bewohner,

                    ab dem {{circular.date}} wird das Treppenhaus im Haus {{property.address}} neu geregelt gereinigt:

                    [Reinigungsplan, z. B. wöchentlich dienstags durch eine Reinigungsfirma]

                    Bitte halten Sie das Treppenhaus frei von Schuhen und anderen Gegenständen.

                    """ + NOTICE_CLOSING, "de"),
            new Shipped("CIRCULAR_GENERAL", "Rundschreiben: Allgemein", TemplateCategory.CIRCULAR,
                    "Mitteilung an alle Bewohner", """
                    Liebe Bewohnerinnen und Bewohner,

                    [Ihr Text]

                    **Datum:** {{circular.date}}

                    """ + NOTICE_CLOSING, "de"));

    private static final String REGARDS = """
            Kind regards

            {{organization.name}}""";

    static final List<Shipped> ENGLISH = List.of(
            new Shipped("TENANT_LETTER", "Letter to tenants", TemplateCategory.TENANT,
                    "Your lease {{lease.reference}}", """
                    {{recipient.salutation}}

                    [Your text]

                    """ + REGARDS, "en"),
            new Shipped("CONTACT_LETTER", "Letter to a contact", TemplateCategory.CONTACT, "[Subject]", """
                    {{recipient.salutation}}

                    [Your text]

                    """ + REGARDS, "en"),
            new Shipped("APPOINTMENT", "Appointment notice", TemplateCategory.TENANT,
                    "Appointment for {{unit.names}}", """
                    {{recipient.salutation}}

                    the following appointment is planned for your apartment at {{property.address}} \
                    ({{unit.names}}):

                    **[Occasion, e.g. meter reading or maintenance of the smoke detectors]**
                    **Date and time:** [date], [time]

                    Please make sure we can access the apartment. If you cannot keep the appointment, please let us \
                    know in good time so that we can arrange another one.

                    """ + REGARDS, "en"),
            new Shipped("CONTRACTOR_ORDER", "Contractor order", TemplateCategory.CONTRACTOR,
                    "Order {{ticket.reference}}: {{ticket.title}}", """
                    {{recipient.salutation}}

                    we hereby order the following work:

                    **{{ticket.title}}**
                    {{ticket.description}}

                    **Property:** {{property.name}}, {{property.address}}
                    **Place:** {{ticket.place}}
                    **Cost limit:** {{ticket.costLimit}}

                    Please arrange an appointment directly with the residents and let us know in advance if the \
                    cost limit is not sufficient. Please quote the order number {{ticket.reference}} on your invoice.

                    """ + REGARDS, "en"),
            new Shipped("CO_RESIDENT_PERMISSION", "Permission to take in a person", TemplateCategory.PERMISSION,
                    "A person moving into your apartment – {{lease.reference}}", """
                    {{recipient.salutation}}

                    you have told us that {{permission.period}} the following person will move into your \
                    apartment at {{property.address}} ({{unit.names}}): {{permission.persons}}.

                    We hereby give our permission to take this person into the apartment (§ 540 BGB). All other \
                    terms of your lease remain unchanged. The number of persons for the allocation of the service \
                    charges changes from that day.

                    {{permission.conditions}}

                    """ + REGARDS, "en"),
            new Shipped("SUBLEASE_PERMISSION", "Permission to sublet", TemplateCategory.PERMISSION,
                    "Permission to sublet (Untervermietung) – {{lease.reference}}", """
                    {{recipient.salutation}}

                    you have asked for permission to sublet ({{permission.scope}}) your apartment at \
                    {{property.address}} ({{unit.names}}) to {{permission.persons}}.

                    We hereby give our permission to sublet for the period {{permission.period}} \
                    (§§ 540, 553 BGB).

                    {{permission.conditions}}

                    You remain responsible to us for compliance with the lease, including the conduct of the \
                    subtenants. The permission applies only to the persons and the period named.

                    """ + REGARDS, "en"),
            new Shipped("SUBLEASE_REFUSAL", "Refusal to sublet", TemplateCategory.PERMISSION,
                    "Your request to sublet – {{lease.reference}}", """
                    {{recipient.salutation}}

                    you have asked for permission to sublet ({{permission.scope}}) your apartment at \
                    {{property.address}} ({{unit.names}}) to {{permission.persons}} for the period \
                    {{permission.period}}.

                    Unfortunately we cannot give this permission. Reason: {{permission.reason}}

                    """ + REGARDS, "en"),
            new Shipped("CHANGE_OF_LANDLORD", "Change of landlord", TemplateCategory.SALE,
                    "Change of landlord – {{lease.reference}}", """
                    {{recipient.salutation}}

                    the apartment {{unit.names}}, {{property.address}}, has been sold. Since the entry in the land \
                    register on {{sale.landRegisterDate}}, {{sale.buyers}} is the owner and therefore your landlord \
                    (§ 566 BGB). Previous owner: {{sale.sellers}}.

                    Your lease {{lease.reference}} continues unchanged. The management, the bank account for your \
                    rent and the payment reference stay the same; please pay as before. Your deposit passes to the \
                    new owner (§ 566a BGB).

                    If you have questions, you can reach us as usual.

                    """ + REGARDS, "en"),
            new Shipped("WEG_SALE_CONSENT", "Administrator consent to a sale (§ 12 WEG)",
                    TemplateCategory.SALE_CONSENT, "Consent to the sale – {{sale.units}}", """
                    {{recipient.salutation}}

                    as administrator of the condominium owners' association {{property.name}}, \
                    {{property.address}}, we consent under § 12 WEG and the declaration of division to the sale of \
                    {{sale.units}} by {{sale.sellers}} to {{sale.buyers}}.

                    The transfer of benefits and burdens is planned for {{sale.transferDate}}. The seller owes the \
                    house money up to that day; arrears stay on the seller's account.

                    """ + REGARDS, "en"),
            new Shipped("MOVE_IN_CONFIRMATION", "Move-in confirmation", TemplateCategory.TENANT,
                    "Confirmation of your move-in", """
                    {{recipient.salutation}}

                    we confirm your move into the apartment {{unit.names}}, {{property.address}}, on \
                    {{lease.moveInDate}}. Your lease has the number {{lease.reference}}; please quote it in all \
                    payments and letters.

                    We wish you a pleasant time in your new home.

                    """ + REGARDS, "en"),
            new Shipped("RENT_INCREASE_INDEX", "Rent increase, index rent (§ 557b BGB)",
                    TemplateCategory.RENT_INCREASE, "Adjustment of the index rent – {{lease.reference}}", """
                    {{recipient.salutation}}

                    in accordance with the index rent (Indexmiete, § 557b BGB) agreed in the lease, we adjust the \
                    base rent (Nettokaltmiete) to the development of the consumer price index for Germany \
                    published by the Federal Statistical Office.

                    **Previous index:** {{increase.indexOldValue}} ({{increase.indexOldMonth}})
                    **Current index:** {{increase.indexNewValue}} ({{increase.indexNewMonth}})
                    **Change:** {{increase.indexChange}}

                    **Previous base rent:** {{increase.currentRent}}
                    **New base rent:** {{increase.newRent}}
                    **Increase:** {{increase.difference}}

                    The new base rent is payable from {{increase.effectiveDate}}. The prepayments for operating \
                    costs remain unchanged.

                    """ + REGARDS, "en"),
            new Shipped("DEPOSIT_SETTLEMENT", "Deposit settlement", TemplateCategory.DEPOSIT,
                    "Settlement of your deposit – {{lease.reference}}", """
                    {{recipient.salutation}}

                    your lease {{lease.reference}} ({{property.address}}, {{unit.names}}) has ended. We settle your \
                    deposit (Mietsicherheit) as follows{{deposit.legal}}:

                    **Deposit including interest:** {{deposit.balance}}
                    **Deductions:**
                    {{deposit.deductions}}
                    **Retention:** {{deposit.retention}} {{deposit.retentionReason}}
                    **Payout:** {{deposit.payout}}

                    We transfer the payout to the account {{deposit.iban}}. {{deposit.retentionNote}}

                    """ + REGARDS, "en"),
            new Shipped("DEPOSIT_RELEASE", "Release of the deposit retention", TemplateCategory.DEPOSIT,
                    "Release of the retention of your deposit – {{lease.reference}}", """
                    {{recipient.salutation}}

                    the utility statement is now available. We settle the retention of your deposit as follows:

                    **Retention:** {{deposit.retention}}
                    **Back payment offset:** {{deposit.backPayment}}
                    **Payout:** {{deposit.payout}}

                    We transfer the payout to the account {{deposit.iban}}. Your deposit is now fully settled.

                    """ + REGARDS, "en"),
            new Shipped(PORTAL_ACCESS, "Access to the online portal", TemplateCategory.CONTACT,
                    "Your access to the online portal of {{organization.name}}", """
                    {{recipient.salutation}}

                    from now on you can use our online portal. There you find your documents and statements, \
                    report damage, send requests and tell us meter readings – at any time, also from your phone.

                    **How to sign in:**
                    1. Open {{portal.url}}
                    2. Sign in or register with your email address and a password.
                    3. Enter this access code: **{{portal.accessCode}}**

                    The access code is valid for 90 days and only once; please do not pass it on. If it has \
                    expired, we will gladly send you a new one.

                    """ + REGARDS, "en"),
            new Shipped("RENT_INCREASE_COMPARATIVE", "Rent increase, comparative rent (§ 558 BGB)",
                    TemplateCategory.RENT_INCREASE, "Request for a rent increase – {{lease.reference}}", """
                    {{recipient.salutation}}

                    we hereby ask you to agree to an increase of the base rent (Nettokaltmiete) up to the local \
                    comparative rent (ortsübliche Vergleichsmiete, § 558 BGB).

                    **Previous base rent:** {{increase.currentRent}}
                    **New base rent:** {{increase.newRent}}
                    **Increase:** {{increase.difference}}
                    **Effective from:** {{increase.effectiveDate}}

                    **Justification:** {{increase.justification}}

                    The capping limit (Kappungsgrenze) and the one-year waiting period are observed. Please declare \
                    your consent by {{increase.consentDeadline}}. The prepayments for operating costs remain \
                    unchanged.

                    """ + REGARDS, "en"));

    private static final String NOTICE_THANKS = """
            Thank you for your understanding.

            {{organization.name}}""";

    static final List<Shipped> CIRCULARS_ENGLISH = List.of(
            new Shipped("CIRCULAR_WATER", "Circular: water shut-off", TemplateCategory.CIRCULAR,
                    "Water shut-off on {{circular.date}}", """
                    Dear residents,

                    because of work on the water pipes, the water at {{property.address}} is shut off:

                    **Date:** {{circular.date}}
                    **Time:** {{circular.from}} to {{circular.to}}

                    Please keep some water ready and leave the taps closed. When the water is turned on again it may \
                    be cloudy for a short time; let it run for a while.

                    """ + NOTICE_THANKS, "en"),
            new Shipped("CIRCULAR_HEATING", "Circular: heating", TemplateCategory.CIRCULAR,
                    "Work on the heating on {{circular.date}}", """
                    Dear residents,

                    the heating system at {{property.address}} is being worked on. Heating and hot water may fail \
                    during this time:

                    **Date:** {{circular.date}}
                    **Time:** {{circular.from}} to {{circular.to}}

                    We will finish the work as fast as possible.

                    """ + NOTICE_THANKS, "en"),
            new Shipped("CIRCULAR_READING", "Circular: meter reading", TemplateCategory.CIRCULAR,
                    "Meter reading on {{circular.date}}", """
                    Dear residents,

                    the meters and heat cost allocators at {{property.address}} will be read:

                    **Date:** {{circular.date}}
                    **Time:** {{circular.from}} to {{circular.to}}
                    **Meeting point:** {{circular.place}}

                    Please give access to your flat or ask a person you trust to do so. If you cannot be there, \
                    please contact us in good time.

                    """ + NOTICE_THANKS, "en"),
            new Shipped("CIRCULAR_CONSTRUCTION", "Circular: construction work", TemplateCategory.CIRCULAR,
                    "Construction work from {{circular.date}}", """
                    Dear residents,

                    from {{circular.date}} there will be construction work at {{property.address}}:

                    **Place:** {{circular.place}}
                    **Working hours:** {{circular.from}} to {{circular.to}}

                    [Kind and duration of the work]

                    There may be noise and restrictions. We ask for your understanding.

                    """ + NOTICE_THANKS, "en"),
            new Shipped("CIRCULAR_CHIMNEY", "Circular: chimney sweep", TemplateCategory.CIRCULAR,
                    "Chimney sweep on {{circular.date}}", """
                    Dear residents,

                    the chimney sweep (Schornsteinfeger) will visit {{property.address}}:

                    **Date:** {{circular.date}}
                    **Time:** {{circular.from}} to {{circular.to}}

                    The inspection is required by law. Please give access to your flat if it has a fireplace or a \
                    flue.

                    """ + NOTICE_THANKS, "en"),
            new Shipped("CIRCULAR_CLEANING", "Circular: stairwell cleaning", TemplateCategory.CIRCULAR,
                    "Cleaning of the stairwell", """
                    Dear residents,

                    from {{circular.date}} the stairwell at {{property.address}} is cleaned as follows:

                    [Cleaning plan, e.g. weekly on Tuesdays by a cleaning company]

                    Please keep the stairwell free of shoes and other things.

                    """ + NOTICE_THANKS, "en"),
            new Shipped("CIRCULAR_GENERAL", "Circular: general", TemplateCategory.CIRCULAR,
                    "Notice to all residents", """
                    Dear residents,

                    [Your text]

                    **Date:** {{circular.date}}

                    """ + NOTICE_THANKS, "en"));

    static final List<Shipped> ALL = java.util.stream.Stream.of(GERMAN, ENGLISH, CIRCULARS_GERMAN, CIRCULARS_ENGLISH)
            .flatMap(List::stream).toList();

    private ShippedTemplates() {
    }

    static Optional<Shipped> byCode(String code, String language) {
        return ALL.stream().filter(t -> t.code().equals(code) && t.language().equals(language)).findFirst();
    }
}
