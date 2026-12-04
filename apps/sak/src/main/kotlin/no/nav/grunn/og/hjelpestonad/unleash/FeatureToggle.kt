package no.nav.grunn.og.hjelpestonad.unleash

enum class FeatureToggle(
    val toggleName: String,
) {
    TEST_SETUP("grunn-og-hjelp_frontend__test_setup"),
    DISTRIBUER_VEDTAKSBREV("sak-distribuer"),
    LAG_PDF("sak-lagpdf"),
    JOURNALFØR("sak-journalfoer"),
    ;

    companion object {
        fun hentAlleFeatureToggleNavn(): List<String> = entries.map { it.toggleName }
    }
}
