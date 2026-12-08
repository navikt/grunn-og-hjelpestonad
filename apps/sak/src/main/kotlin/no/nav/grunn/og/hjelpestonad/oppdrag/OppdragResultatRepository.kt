package no.nav.grunn.og.hjelpestonad.oppdrag

import no.nav.familie.felles.utbetalingsgenerator.domain.Utbetalingsoppdrag
import no.nav.grunn.og.hjelpestonad.felles.InsertUpdateRepository
import no.nav.grunn.og.hjelpestonad.felles.RepositoryInterface
import org.springframework.data.annotation.Id
import org.springframework.data.jdbc.repository.query.Modifying
import org.springframework.data.jdbc.repository.query.Query
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.MappedCollection
import org.springframework.data.relational.core.mapping.Table
import org.springframework.stereotype.Repository
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

/** Status på oppdraget. Verdiene fra OS er navnene på `OppdragStatus` i familie-kontrakter. */
object OppdragStatus {
    /** Lagret, men ikke bekreftet sendt. Et nytt forsøk sender det lagrede oppdraget. */
    const val OPPRETTET = "OPPRETTET"
    const val LAGT_PÅ_KØ = "LAGT_PÅ_KØ"
    const val KVITTERT_OK = "KVITTERT_OK"

    /** Generatoren fant ingen endring mot forrige behandling. Oppdraget sendes ikke, men andelene lagres. */
    const val INGEN_ENDRING = "INGEN_ENDRING"

    /** Statuser der OS har det samme som `utbetalingsandel`, slik at neste behandling kan kjedes mot andelene. */
    val FERDIG = setOf(KVITTERT_OK, INGEN_ENDRING)
}

@Table("oppdrag_resultat")
data class OppdragResultat(
    @Id
    val behandlingId: UUID,
    val fagsakId: UUID,
    val utbetalingsoppdrag: Utbetalingsoppdrag,
    val status: String,
    val kvitteringsmelding: String? = null,
    @MappedCollection(idColumn = "behandling_id")
    val andeler: Set<Utbetalingsandel>,
)

/** En løpende andel etter en behandling, slik den er sendt til OS. Se ADR-0011. */
@Table("utbetalingsandel")
data class Utbetalingsandel(
    @Id
    val id: UUID = UUID.randomUUID(),
    val fom: LocalDate,
    val tom: LocalDate?,
    @Column("belop")
    val beløp: Int,
    val ytelsestype: GrunnOgHjelpYtelsestype,
    val periodeId: Long,
    val forrigePeriodeId: Long?,
    val kildeBehandlingId: UUID,
)

@Repository
interface OppdragResultatRepository :
    RepositoryInterface<OppdragResultat, UUID>,
    InsertUpdateRepository<OppdragResultat> {
    @Query("SELECT LOCALTIMESTAMP")
    fun hentAvstemmingstidspunktIDatabasen(): LocalDateTime

    /** Velger siste oppdrag før andelene filtreres, slik at et fullt opphør ikke gir treff på et eldre oppdrag. */
    @Query(
        """
        SELECT siste.fagsak_id, siste.behandling_id FROM (
            SELECT DISTINCT ON (fagsak_id) fagsak_id, behandling_id FROM oppdrag_resultat
            WHERE opprettet_tid <= :oppdragOpprettetTilOgMed
            ORDER BY fagsak_id, opprettet_tid DESC, behandling_id DESC
        ) siste
        WHERE EXISTS (
            SELECT 1 FROM utbetalingsandel
            WHERE behandling_id = siste.behandling_id
              AND belop <> 0
              AND (tom IS NULL OR tom >= :avstemmingsdato)
        )
        ORDER BY siste.fagsak_id
        """,
    )
    fun finnSisteOppdragTilAvstemming(
        oppdragOpprettetTilOgMed: LocalDateTime,
        avstemmingsdato: LocalDate,
    ): List<AvstemmingsoppdragReferanse>

    @Query(
        """
        SELECT EXISTS (
            SELECT 1 FROM (
                SELECT DISTINCT ON (fagsak_id) status FROM oppdrag_resultat
                WHERE opprettet_tid <= :avstemmingstidspunkt
                ORDER BY fagsak_id, opprettet_tid DESC, behandling_id DESC
            ) siste WHERE status NOT IN (:ferdigeStatuser)
        )
        """,
    )
    fun harUavklarteOppdragTilAvstemming(
        avstemmingstidspunkt: LocalDateTime,
        ferdigeStatuser: Set<String>,
    ): Boolean

    /**
     * Status på siste oppdrag på fagsaken, eller `null` når fagsaken ikke har noe oppdrag. Brukes til å stoppe et nytt
     * oppdrag til det forrige er kvittert. Fjernes når behandlingen først blir `FERDIGSTILT` ved `KVITTERT_OK`.
     */
    @Query(
        """
        SELECT status FROM oppdrag_resultat
        WHERE fagsak_id = :fagsakId AND behandling_id <> :unntattBehandlingId
        ORDER BY opprettet_tid DESC
        LIMIT 1
        """,
    )
    fun finnStatusPåSisteOppdrag(
        fagsakId: UUID,
        unntattBehandlingId: UUID,
    ): String?

    /** Andelene til siste behandling på fagsaken som har et oppdrag, også når den ikke endret noe. */
    @Query(
        """
        SELECT ua.* FROM utbetalingsandel ua
        WHERE ua.behandling_id = (
            SELECT o.behandling_id FROM oppdrag_resultat o
            WHERE o.fagsak_id = :fagsakId AND o.behandling_id <> :unntattBehandlingId
            ORDER BY o.opprettet_tid DESC
            LIMIT 1
        )
        ORDER BY ua.fom
        """,
    )
    fun finnAndelerFraForrigeBehandling(
        fagsakId: UUID,
        unntattBehandlingId: UUID,
    ): List<Utbetalingsandel>

    /**
     * Siste andel i hver kjede: høyeste `periode_id` per ytelsestype på fagsaken. Finnes samme `periode_id` i flere
     * behandlinger, er det den første lagrede som gjelder, fordi en senere behandling kan ha avkortet `tom`.
     * Virker også når siste behandling opphørte alle andelene.
     */
    @Query(
        """
         SELECT id, behandling_id, fom, tom, belop, ytelsestype, periode_id, forrige_periode_id, kilde_behandling_id
        FROM (
            SELECT ua.*, ROW_NUMBER() OVER (
                 PARTITION BY ua.ytelsestype ORDER BY ua.periode_id DESC, o.opprettet_tid ASC
            ) AS rn
            FROM oppdrag_resultat o
            JOIN utbetalingsandel ua ON o.behandling_id = ua.behandling_id
            WHERE o.fagsak_id = :fagsakId AND o.behandling_id <> :unntattBehandlingId
        ) siste WHERE rn = 1
        """,
    )
    fun finnSisteAndelPerKjede(
        fagsakId: UUID,
        unntattBehandlingId: UUID,
    ): List<Utbetalingsandel>

    /**
     * Endrer bare status, kvittering og endret_tid. Ikke bruk update() på aggregatet: det sletter og setter inn
     * andelene på nytt, og andelene er kjedegrunnlaget for neste behandling (ADR-0011), så de skal ikke skrives
     * på nytt ved en statusendring. update() setter heller ikke endret_tid, fordi entiteten ikke har feltet.
     */
    @Modifying
    @Query("UPDATE oppdrag_resultat SET status = :status, kvitteringsmelding = :kvitteringsmelding, endret_tid = LOCALTIMESTAMP WHERE behandling_id = :behandlingId")
    fun oppdaterStatus(
        behandlingId: UUID,
        status: String,
        kvitteringsmelding: String?,
    )
}

data class AvstemmingsoppdragReferanse(
    val fagsakId: UUID,
    val behandlingId: UUID,
)
