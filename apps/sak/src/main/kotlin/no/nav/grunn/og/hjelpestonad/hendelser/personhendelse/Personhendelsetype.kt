package no.nav.grunn.og.hjelpestonad.hendelser.personhendelse

/** Personhendelsene fra `pdl.leesah-v1` vi reagerer på, med opplysningstypen PDL bruker for dem. Alle andre hoppes over. */
enum class Personhendelsetype(
    val opplysningstype: String,
) {
    DØDSFALL(opplysningstype = "DOEDSFALL_V1"),
    ;

    companion object {
        fun fraOpplysningstype(opplysningstype: String): Personhendelsetype? = entries.find { personhendelsetype -> personhendelsetype.opplysningstype == opplysningstype }
    }
}
