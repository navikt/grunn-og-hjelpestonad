package no.nav.grunn.og.hjelpestonad.migrering

import java.util.UUID

enum class MigreringStatus {
    AVVIST,
    STARTET,
}

data class Migrering(
    val id: UUID = UUID.randomUUID(),
    val personident: String,
    val status: MigreringStatus,
    val blokkeringer: Set<MigreringBlokkering>,
    val opprettetAv: String,
)

data class MigreringResponse(
    val id: UUID,
    val status: MigreringStatus,
    val blokkeringer: List<MigreringBlokkering>,
) {
    constructor(migrering: Migrering) : this(migrering.id, migrering.status, migrering.blokkeringer.toList())
}

data class OpprettMigreringResultat(
    val migrering: Migrering,
    val opprettet: Boolean,
)
