package no.nav.grunn.og.hjelpestonad.migrering

import io.swagger.v3.oas.annotations.media.Schema

enum class MigreringBlokkering {
    DØD,
    FALSK_IDENTITET,
    INGEN_GRUNNSTØNAD,
    FLERE_VEDTAK,
    IKKE_FØRSTEGANGSVEDTAK,
    IKKE_LØPENDE,
    HAR_LØPENDE_HJELPESTØNAD,
    MANGLENDE_GODKJENT_HJEMMEL,
    MANGLENDE_GODKJENT_SATS,
    MANGLENDE_TRYGDETID,
    MANGLENDE_GODKJENT_DIAGNOSE,
}

data class MigreringValideringResponse(
    val blokkeringer: List<MigreringBlokkering>,
) {
    @get:Schema(description = "Ingen blokkeringer funnet av de implementerte kontrollene. Ikke en garanti for at migrering kan gjennomføres.")
    val kanMigreres: Boolean
        get() = blokkeringer.isEmpty()
}
