package tech.hookin.challengor.ui.screens.contact

/** One block of a legal text: a heading and its paragraphs. */
data class LegalSection(val title: String, val paragraphs: List<String>)

/**
 * Contact details, Impressum and Datenschutzerklärung shown on the Contact page (German).
 *
 * Fill in the operator details below once; every text uses them.
 */
object LegalTexts {
    // ---- Operator details: fill these in. ----
    const val OPERATOR_NAME = "Anna Höök"
    const val OPERATOR_STREET = "Burtscheider Str. 17e"
    const val OPERATOR_CITY = "52064 Aachen"
    const val CONTACT_EMAIL = "challengor.app@gmail.com"

    const val WEBSITE_URL = "https://challengor.app/"
    const val SUPPORT_URL = "https://challengor.app/support.html"
    const val LAST_UPDATED = "04.12.2026"

    val operatorAddress: List<String> get() = listOf(OPERATOR_NAME, OPERATOR_STREET, OPERATOR_CITY)

    val impressum: List<LegalSection> = listOf(
        LegalSection(
            "Angaben gemäß § 5 DDG",
            listOf("$OPERATOR_NAME\n$OPERATOR_STREET\n$OPERATOR_CITY"),
        ),
        LegalSection("Kontakt", listOf("E-Mail: $CONTACT_EMAIL")),
        LegalSection(
            "Verantwortlich für den Inhalt nach § 18 Abs. 2 MStV",
            listOf("$OPERATOR_NAME\n$OPERATOR_STREET\n$OPERATOR_CITY"),
        ),
        LegalSection(
            "Haftung für Links",
            listOf(
                "Die App und die Website enthalten Links zu externen Websites Dritter (zum Beispiel zu den " +
                    "Nutzungsbedingungen von Google Play und Apple). Auf deren Inhalte habe ich keinen Einfluss " +
                    "und übernehme dafür keine Gewähr. Für die Inhalte der verlinkten Seiten ist stets der " +
                    "jeweilige Anbieter oder Betreiber verantwortlich. Zum Zeitpunkt der Verlinkung waren keine " +
                    "Rechtsverstöße erkennbar. Sollten mir Rechtsverletzungen bekannt werden, entferne ich " +
                    "derartige Links umgehend.",
            ),
        ),
    )

    val privacy: List<LegalSection> = listOf(
        LegalSection(
            "1. Verantwortlicher",
            listOf(
                "Verantwortlich für die Datenverarbeitung in der App Challengor und auf der zugehörigen Website ist:\n" +
                    "$OPERATOR_NAME\n$OPERATOR_STREET\n$OPERATOR_CITY\nE-Mail: $CONTACT_EMAIL",
            ),
        ),
        LegalSection(
            "2. Das Wichtigste in Kürze",
            listOf(
                "Challengor funktioniert ohne eigenen Server. Alles, was Sie in der App eingeben, wird nur auf " +
                    "Ihrem Gerät gespeichert. Es gibt kein Nutzerkonto bei mir und keine Synchronisierung mit einem " +
                    "Server; ich erhalte Ihre Challenges, Tagebucheinträge, Fotos oder Videos nicht.",
                "Daten verlassen Ihr Gerät nur in diesen Fällen: wenn Sie selbst eine Datei exportieren oder " +
                    "teilen, durch die Werbung von Google AdMob, bei In-App-Käufen über Google Play bzw. den Apple " +
                    "App Store, beim Aufruf der Website über GitHub Pages und – nur mit Ihrer Einwilligung – durch " +
                    "Google Analytics auf der Website und in der Webversion. Diese Fälle sind unten beschrieben.",
                "In den Apps für Android und iOS setze ich keine Analyse- oder Tracking-Werkzeuge ein.",
            ),
        ),
        LegalSection(
            "3. Lokal gespeicherte Daten",
            listOf(
                "Die App speichert auf Ihrem Gerät: Ihr lokales Profil (Name, optional ein Passwort, das nur als " +
                    "Hash-Wert gespeichert wird, und ein Profilbild), Ihre Challenges, Aufgaben und Fortschritte, " +
                    "Tagebuchnotizen und -fotos, erfasste Zeiten, Abzeichen, Streaks und Ihre Einstellungen. " +
                    "Profile sind rein lokal; mehrere Profile auf einem Gerät werden ebenfalls nur dort verwaltet.",
                "In der Webversion werden diese Daten im lokalen Speicher Ihres Browsers abgelegt.",
                "Wenn Sie die Gerätesicherung Ihres Betriebssystems aktiviert haben (z. B. die Android-Sicherung " +
                    "bei Google oder die iCloud-Sicherung), können App-Daten Teil dieser Sicherung werden. Unter " +
                    "Android sind Fotos davon ausgenommen. Diese Sicherungen steuern Sie in den Einstellungen Ihres " +
                    "Geräts; sie erfolgen über Google bzw. Apple, nicht über mich.",
                "Rechtsgrundlage ist Art. 6 Abs. 1 lit. b DSGVO (Bereitstellung der von Ihnen genutzten Funktionen).",
            ),
        ),
        LegalSection(
            "4. Export, Sicherung und Teilen",
            listOf(
                "Eine Sicherungsdatei (Backup) oder eine Exportdatei wird nur erstellt, wenn Sie das ausdrücklich " +
                    "auslösen. Sie wählen selbst, wo die Datei gespeichert wird oder mit wem Sie sie teilen. Dasselbe " +
                    "gilt für Bilder und Videos, die Sie über die Teilen-Funktion weitergeben oder in Ihrer Galerie " +
                    "speichern. Was danach mit der Datei geschieht, richtet sich nach dem Ort bzw. Dienst, den Sie " +
                    "gewählt haben.",
            ),
        ),
        LegalSection(
            "5. Kamera und Fotos",
            listOf(
                "Mit Ihrer Erlaubnis nutzt die App die Kamera, um Fotos für Ihr Challenge-Tagebuch und Ihr " +
                    "Profilbild aufzunehmen und um Arbeits-Zeitraffer (Work Timelapse) aufzuzeichnen, während Sie an " +
                    "einer zeitgesteuerten Aufgabe arbeiten. Unter Android kann die Aufzeichnung auch weiterlaufen, " +
                    "während andere Apps geöffnet sind; das zeigt eine dauerhafte Benachrichtigung an. Ton wird " +
                    "dabei nicht aufgenommen.",
                "Fotos können Sie außerdem aus Ihrer Galerie auswählen. Die App erhält dabei nur die Bilder, die Sie " +
                    "auswählen. Auf Wunsch speichert die App Videos und Bilder in Ihrer Galerie bzw. der " +
                    "Fotos-App.",
                "Alle Fotos und Videos bleiben auf Ihrem Gerät und werden nicht an mich übertragen. Die " +
                    "Berechtigungen können Sie jederzeit in den Einstellungen Ihres Geräts widerrufen.",
            ),
        ),
        LegalSection(
            "6. Benachrichtigungen und Erinnerungen",
            listOf(
                "Erinnerungen, die Tagesübersicht und den Countdown zum Tagesende plant die App lokal auf Ihrem " +
                    "Gerät. Dafür werden keine Daten an einen Server gesendet. Für den Fokusmodus kann die App unter " +
                    "Android, wenn Sie das erlauben, den Modus „Nicht stören“ ein- und ausschalten. Benachrichtigungen " +
                    "können Sie in der App und in den Einstellungen Ihres Geräts abschalten.",
            ),
        ),
        LegalSection(
            "7. Werbung mit Google AdMob",
            listOf(
                "Die Android- und iOS-App finanziert sich unter anderem durch Werbung (Banner und freiwillige " +
                    "Belohnungsvideos). Anbieter ist Google Ireland Limited, Gordon House, Barrow Street, Dublin 4, " +
                    "Irland („Google“). Dabei können insbesondere Ihre IP-Adresse, die Werbe-ID Ihres Geräts, " +
                    "Geräte- und App-Informationen sowie Informationen über angezeigte und angetippte Anzeigen " +
                    "verarbeitet werden. Die Webversion und die Desktop-Version zeigen keine Werbung von AdMob.",
                "Bevor Werbung geladen wird, fragt die App über die Einwilligungsplattform von Google (User " +
                    "Messaging Platform, UMP) Ihre Einwilligung ab, sofern das in Ihrer Region erforderlich ist, " +
                    "zum Beispiel im Europäischen Wirtschaftsraum. Dort entscheiden Sie, ob personalisierte Werbung " +
                    "gezeigt werden darf oder nur nicht personalisierte Werbung, die sich z. B. am Kontext und am " +
                    "ungefähren Standort orientiert. Unter iOS fragt die App zusätzlich, ob sie Ihre Aktivitäten " +
                    "app-übergreifend verfolgen darf (App Tracking Transparency).",
                "Ihre Auswahl können Sie jederzeit unter Profil > Settings > „Privacy options“ ändern oder " +
                    "widerrufen; der Eintrag wird angezeigt, wo Google ihn verlangt. Mit dem werbefreien Abo " +
                    "erscheinen keine Anzeigen mehr.",
                "Rechtsgrundlage ist Ihre Einwilligung nach Art. 6 Abs. 1 lit. a DSGVO und § 25 Abs. 1 TDDDG, " +
                    "soweit Informationen auf Ihrem Gerät gespeichert oder ausgelesen werden oder Werbung " +
                    "personalisiert wird; im Übrigen mein berechtigtes Interesse an der Finanzierung der kostenlosen " +
                    "App (Art. 6 Abs. 1 lit. f DSGVO). Google kann Daten auch in die USA übermitteln; Google LLC ist " +
                    "nach dem EU-US Data Privacy Framework zertifiziert. Weitere Informationen: " +
                    "https://policies.google.com/privacy und " +
                    "https://policies.google.com/technologies/partner-sites",
            ),
        ),
        LegalSection(
            "8. In-App-Käufe",
            listOf(
                "Trinkgelder und das werbefreie Abo kaufen Sie über Google Play (Google Play Billing) bzw. den " +
                    "Apple App Store. Die Zahlung und Ihre Zahlungsdaten verarbeiten ausschließlich Google bzw. " +
                    "Apple nach deren eigenen Datenschutzbestimmungen; ich erhalte keine Zahlungsdaten, keinen " +
                    "Namen und keine E-Mail-Adresse.",
                "Ob das werbefreie Abo aktiv ist, prüft die App direkt bei Google Play bzw. dem App Store auf " +
                    "Ihrem Gerät. Dafür wird kein weiterer Dienst eingesetzt, und Kaufinformationen werden nicht " +
                    "an mich oder Dritte übermittelt.",
                "Rechtsgrundlage ist Art. 6 Abs. 1 lit. b DSGVO (Abwicklung des Kaufs).",
            ),
        ),
        LegalSection(
            "9. Website und Webversion (GitHub Pages)",
            listOf(
                "Die Website und die Webversion von Challengor werden über GitHub Pages bereitgestellt. Anbieter " +
                    "ist GitHub, Inc., 88 Colin P. Kelly Jr. Street, San Francisco, CA 94107, USA. Beim Aufruf " +
                    "verarbeitet GitHub technisch notwendige Daten in Server-Logdateien, insbesondere IP-Adresse, " +
                    "Datum und Uhrzeit, aufgerufene Seite, Browser und Betriebssystem sowie die zuvor besuchte " +
                    "Seite. Das ist nötig, um die Seiten auszuliefern und die Sicherheit zu gewährleisten. Auf " +
                    "diese Logdaten habe ich keinen Zugriff.",
                "Rechtsgrundlage ist mein berechtigtes Interesse an einer sicheren und zuverlässigen Bereitstellung " +
                    "(Art. 6 Abs. 1 lit. f DSGVO). GitHub kann Daten in die USA übermitteln; GitHub ist nach dem " +
                    "EU-US Data Privacy Framework zertifiziert. Weitere Informationen: " +
                    "https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement",
                "Google Analytics: Im EWR, im Vereinigten Königreich und in der Schweiz wird Google Analytics 4 " +
                    "nur geladen, wenn Sie im Einwilligungshinweis von Google (siehe Google AdSense) zustimmen; " +
                    "außerhalb dieser Länder ohne Nachfrage. Anbieter ist die Google Ireland Limited, Gordon House, Barrow Street, " +
                    "Dublin 4, Irland. Es setzt Cookies (Namen beginnen mit _ga, bis zu 2 Jahre) und " +
                    "verarbeitet gekürzte IP-Adresse, Geräte- und Browserdaten sowie aufgerufene Seiten, damit ich " +
                    "sehe, wie viele Menschen die Seiten nutzen. Ihre Eingaben in der Webversion erhält Google " +
                    "Analytics nicht. Rechtsgrundlage ist Ihre Einwilligung (Art. 6 Abs. 1 lit. a DSGVO, " +
                    "§ 25 Abs. 1 TDDDG). Sie können sie jederzeit über \"Cookie settings\" unten auf jeder Seite " +
                    "widerrufen; die Analytics-Cookies werden dann gelöscht. Google ist nach dem EU-US Data " +
                    "Privacy Framework zertifiziert.",
                "Google AdSense: Die Website und die Webversion laden den Werbedienst Google AdSense der Google " +
                    "Ireland Limited; Anzeigen erscheinen nur in der Webversion. Im EWR, im Vereinigten Königreich und in der Schweiz fragt Google zuerst mit " +
                    "einem eigenen Hinweis nach Ihrer Einwilligung, bevor Cookies oder personenbezogene Daten für " +
                    "Werbung genutzt werden; ohne Einwilligung zeigt Google nur nicht personalisierte oder " +
                    "eingeschränkte Anzeigen. Rechtsgrundlage ist Ihre Einwilligung (Art. 6 Abs. 1 lit. a DSGVO, " +
                    "§ 25 Abs. 1 TDDDG), für nicht personalisierte Anzeigen mein berechtigtes Interesse an der " +
                    "Finanzierung von Challengor (Art. 6 Abs. 1 lit. f DSGVO).",
            ),
        ),
        LegalSection(
            "10. Kontakt per E-Mail",
            listOf(
                "Wenn Sie mir eine E-Mail schreiben, verarbeite ich Ihre E-Mail-Adresse und den Inhalt Ihrer " +
                    "Nachricht, um Ihre Anfrage zu beantworten (Art. 6 Abs. 1 lit. b bzw. lit. f DSGVO). Ich lösche " +
                    "die Nachricht, wenn sie erledigt ist und keine gesetzlichen Aufbewahrungspflichten bestehen.",
            ),
        ),
        LegalSection(
            "11. Keine Analyse-Werkzeuge in den Apps",
            listOf(
                "Die Apps für Android und iOS verwenden keine Analyse-, Statistik- oder Absturzberichts-Dienste. " +
                    "Datenverarbeitung durch Dritte findet nur wie oben beschrieben statt (AdMob, In-App-Käufe, " +
                    "Hosting der Website, Google Analytics auf der Website nur mit Einwilligung).",
            ),
        ),
        LegalSection(
            "12. Speicherdauer und Löschung",
            listOf(
                "Ihre Daten in der App bleiben gespeichert, bis Sie sie löschen. Mit „Delete all my data“ im Profil " +
                    "löschen Sie alle Profile, Challenges, Tagebucheinträge, Fotos und Zeitraffer der App auf diesem " +
                    "Gerät. Auch durch das Deinstallieren der App (bzw. das Löschen der Website-Daten im Browser) " +
                    "werden die lokalen Daten entfernt. Dateien, die Sie exportiert, geteilt oder in Ihrer Galerie " +
                    "gespeichert haben, sowie Gerätesicherungen bleiben davon unberührt und müssen dort gelöscht " +
                    "werden.",
                "Für Daten, die Google, Apple oder GitHub verarbeiten, gelten deren Speicherfristen.",
            ),
        ),
        LegalSection(
            "13. Ihre Rechte",
            listOf(
                "Sie haben nach der DSGVO das Recht auf Auskunft (Art. 15), Berichtigung (Art. 16), Löschung " +
                    "(Art. 17), Einschränkung der Verarbeitung (Art. 18), Datenübertragbarkeit (Art. 20) und " +
                    "Widerspruch gegen eine Verarbeitung auf Grundlage berechtigter Interessen (Art. 21).",
                "Eine erteilte Einwilligung können Sie jederzeit mit Wirkung für die Zukunft widerrufen " +
                    "(Art. 7 Abs. 3 DSGVO), für die Werbung zum Beispiel über „Privacy options“ im Profil.",
                "Sie haben außerdem das Recht, sich bei einer Datenschutz-Aufsichtsbehörde zu beschweren " +
                    "(Art. 77 DSGVO), insbesondere in dem Mitgliedstaat Ihres Aufenthaltsorts, Ihres Arbeitsplatzes " +
                    "oder des mutmaßlichen Verstoßes.",
                "Da ich die in der App gespeicherten Daten nicht erhalte, können Sie diese selbst in der App " +
                    "einsehen, exportieren und löschen. Für alle Anfragen erreichen Sie mich unter $CONTACT_EMAIL.",
            ),
        ),
        LegalSection(
            "14. Änderungen",
            listOf(
                "Ich passe diese Datenschutzerklärung an, wenn sich die App oder die Rechtslage ändert. " +
                    "Stand: $LAST_UPDATED",
            ),
        ),
    )
}
