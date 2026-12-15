package no.nav.grunn.og.hjelpestonad.iverksett.brev.metadata

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonValue
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.Dokumentkategori
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.Dokumenttype
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.Fagsystem
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.JournalpostType

sealed interface Dokumentmetadata {
    val journalpostType: JournalpostType
    val fagsakSystem: Fagsystem?
    val tema: String
    val behandlingstema: Behandlingstema?
    val kanal: String?
    val dokumenttype: Dokumenttype
    val tittel: String?
    val brevkode: String? // NB: Maks lengde som er støttet i joark er 50 tegn
    val dokumentKategori: Dokumentkategori
}

enum class Behandlingstema(
    @JsonValue val value: String,
) {
    Grunnstønad("ab0132"),
    Hjelpestønad("ab0138"),
    ;

    companion object {
        private val behandlingstemaMap = entries.associateBy(Behandlingstema::value) + entries.associateBy { it.name }

        @JvmStatic
        @JsonCreator
        fun fromValue(value: String): Behandlingstema = behandlingstemaMap[value] ?: throw error("Fant ikke Behandlingstema for value=$value")
    }
}

fun Dokumenttype.tilMetadata(): Dokumentmetadata =
    when (this) {
        Dokumenttype.VEDTAKSBREV_GRUNNSTØNAD -> GrunnstønadVedtaksbrevMetadata
        Dokumenttype.VEDTAKSBREV_HJELPESTØNAD -> HjelpestønadVedtaksbrevMetadata
    }
