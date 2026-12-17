package no.nav.grunn.og.hjelpestonad.hendelser.personhendelse

import org.apache.avro.generic.GenericRecord

/**
 * En hendelse fra `pdl.leesah-v1` med en [Personhendelsetype] vi reagerer på. Vi leser bare feltene vi bruker.
 * Endringstype og opplysningene i hendelsen, som dødsdato, leses ikke. Tasken henter gjeldende opplysninger fra PDL.
 */
data class Personhendelse(
    val hendelseId: String,
    val personidenter: Set<String>,
    val personhendelsetype: Personhendelsetype,
) {
    /** Uten personidenter, så hendelsen kan havne i en logg eller en feilmelding uten å lekke. */
    override fun toString() = "Personhendelse(hendelseId=$hendelseId, personhendelsetype=$personhendelsetype)"

    companion object {
        /** Returnerer `null` når opplysningstypen ikke er en [Personhendelsetype] vi reagerer på. */
        fun finnPersonhendelsetype(personhendelseRecord: GenericRecord): Personhendelsetype? {
            val opplysningstype = personhendelseRecord.get("opplysningstype")?.toString() ?: return null
            return Personhendelsetype.fraOpplysningstype(opplysningstype)
        }

        fun fraGenericRecord(
            personhendelseRecord: GenericRecord,
            personhendelsetype: Personhendelsetype,
        ): Personhendelse {
            val hendelseId = requireNotNull(personhendelseRecord.get("hendelseId")) { "Personhendelsen mangler hendelseId" }.toString()
            val personidenter = (personhendelseRecord.get("personidenter") as? Collection<*>).orEmpty().mapNotNull { personident -> personident?.toString() }.toSet()
            check(personidenter.isNotEmpty()) { "Personhendelsen mangler personidenter: hendelseId=$hendelseId" }
            return Personhendelse(hendelseId = hendelseId, personidenter = personidenter, personhendelsetype = personhendelsetype)
        }
    }
}
