package no.nav.grunn.og.hjelpestonad.iverksett.iverksettingsflyt

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskType
import no.nav.grunn.og.hjelpestonad.behandling.FerdigstillBehandlingTask
import no.nav.grunn.og.hjelpestonad.oppdrag.Iverksettingsresultat
import java.time.Clock
import java.time.Duration
import java.util.UUID

/** Felles payload for taskene i iverksettingsflyten. */
data class IverksettingTaskData(
    val behandlingId: UUID,
)

/** Neste task i flyten, og hvor lenge den skal vente før første forsøk. */
data class NesteIverksettingstask(
    val type: TaskType<IverksettingTaskData>,
    val ventetid: Duration = Duration.ZERO,
)

fun hentFørsteIverksettingstask(): TaskType<IverksettingTaskData> = LagPdfTask.TYPE

/** OS kvitterer asynkront, så første statusforespørsel venter litt for å slippe et forsøk som nesten alltid feiler. */
private val VENTETID_FØR_OPPDRAGSTATUS: Duration = Duration.ofSeconds(30)

private val iverksettOppdragTask = NesteIverksettingstask(IverksettOppdragTask.TYPE)
private val hentOppdragStatusTaskOm30Sekunder = NesteIverksettingstask(HentOppdragStatusTask.TYPE, ventetid = VENTETID_FØR_OPPDRAGSTATUS)
private val journalførVedtaksbrevTask = NesteIverksettingstask(JournalførVedtaksbrevTask.TYPE)
private val distribuerVedtaksbrevTask = NesteIverksettingstask(DistribuerVedtaksbrevTask.TYPE)
private val ferdigstillBehandlingTask = NesteIverksettingstask(FerdigstillBehandlingTask.TYPE)

/**
 * En migrering har ikke vedtaksbrev. Den går derfor rett fra kvittert oppdrag til ferdigstilling, og den må alltid
 * sende et oppdrag.
 */
fun hentNesteIverksettingstask(
    fullførtTasktype: String,
    iverksettingsresultat: Iverksettingsresultat? = null,
    erMigrering: Boolean = false,
): NesteIverksettingstask =
    when (fullførtTasktype) {
        LagPdfTask.TYPE.navn -> {
            iverksettOppdragTask
        }

        IverksettOppdragTask.TYPE.navn -> {
            val påkrevdIverksettingsresultat =
                checkNotNull(iverksettingsresultat) { "Iverksettingsresultat mangler for tasktype=$fullførtTasktype" }
            when (påkrevdIverksettingsresultat.erResultatIverksatt()) {
                true -> {
                    hentOppdragStatusTaskOm30Sekunder
                }

                false -> {
                    check(!erMigrering) {
                        "Migrering fikk iverksettingsresultat=${påkrevdIverksettingsresultat::class.simpleName}, men skal alltid sende oppdrag"
                    }
                    journalførVedtaksbrevTask
                }
            }
        }

        HentOppdragStatusTask.TYPE.navn -> {
            if (erMigrering) ferdigstillBehandlingTask else journalførVedtaksbrevTask
        }

        JournalførVedtaksbrevTask.TYPE.navn -> {
            distribuerVedtaksbrevTask
        }

        DistribuerVedtaksbrevTask.TYPE.navn -> {
            ferdigstillBehandlingTask
        }

        else -> {
            error("Tasktype=$fullførtTasktype har ingen neste task i iverksettingsflyten")
        }
    }

fun TaskKontekst<IverksettingTaskData>.opprettNesteIverksettingstask(
    iverksettingsresultat: Iverksettingsresultat? = null,
    erMigrering: Boolean = false,
) {
    val nesteIverksettingstask =
        hentNesteIverksettingstask(
            fullførtTasktype = task.type,
            iverksettingsresultat = iverksettingsresultat,
            erMigrering = erMigrering,
        )

    opprettNesteTask(
        type = nesteIverksettingstask.type,
        payload = payload,
        triggerTid = Clock.systemDefaultZone().instant().plus(nesteIverksettingstask.ventetid),
    )
}
