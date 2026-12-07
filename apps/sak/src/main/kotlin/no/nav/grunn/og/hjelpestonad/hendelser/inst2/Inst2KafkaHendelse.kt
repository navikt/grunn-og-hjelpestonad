package no.nav.grunn.og.hjelpestonad.hendelser.inst2

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

/**
 * Meldingen på `team-rocket.institusjon-opphold-hendelser`. Vi leser bare feltene vi bruker. Resten, som type og
 * institusjonstype, er helseopplysninger vi ikke trenger. Formatet står i README for
 * `institusjon-opphold-hendelser` i navikt/institusjon.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class Inst2KafkaHendelse(
    val hendelseId: Long,
    val norskident: String,
) {
    /** Uten fnr, så hendelsen kan havne i en logg eller en feilmelding uten å lekke. */
    override fun toString() = "Inst2KafkaHendelse(hendelseId=$hendelseId)"
}
