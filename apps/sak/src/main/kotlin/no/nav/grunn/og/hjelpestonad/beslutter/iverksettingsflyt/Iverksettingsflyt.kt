package no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskType
import no.nav.grunn.og.hjelpestonad.behandling.FerdigstillBehandlingTask
import no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt.Iverksettingssteg.DistribuerVedtaksbrev
import no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt.Iverksettingssteg.HentOppdragStatus
import no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt.Iverksettingssteg.IverksettOppdrag
import no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt.Iverksettingssteg.JournalførVedtaksbrev
import no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt.Iverksettingssteg.LagPdf
import java.time.Clock
import java.time.Duration
import java.util.UUID

/**
 * Flyten for iverksetting av et godkjent vedtak.
 * [hentNesteIverksettingstask] velger neste task.
 * [FerdigstillBehandlingTask] er siste task og oppretter ingen ny task.
 */
sealed interface Iverksettingssteg {
    data object LagPdf : Iverksettingssteg

    data class IverksettOppdrag(
        val harIverksattMotOppdrag: Boolean,
    ) : Iverksettingssteg

    data object HentOppdragStatus : Iverksettingssteg

    data object JournalførVedtaksbrev : Iverksettingssteg

    data object DistribuerVedtaksbrev : Iverksettingssteg
}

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

fun Iverksettingssteg.hentNesteIverksettingstask(): NesteIverksettingstask =
    when (this) {
        LagPdf -> {
            iverksettOppdragTask
        }

        is IverksettOppdrag -> {
            when (harIverksattMotOppdrag) {
                true -> hentOppdragStatusTaskOm30Sekunder
                false -> journalførVedtaksbrevTask
            }
        }

        HentOppdragStatus -> {
            journalførVedtaksbrevTask
        }

        JournalførVedtaksbrev -> {
            distribuerVedtaksbrevTask
        }

        DistribuerVedtaksbrev -> {
            ferdigstillBehandlingTask
        }
    }

fun TaskKontekst<IverksettingTaskData>.opprettNesteIverksettingstask(
    fullførtIverksettingssteg: Iverksettingssteg,
    klokke: Clock = Clock.systemDefaultZone(),
) {
    val nesteIverksettingstask = fullførtIverksettingssteg.hentNesteIverksettingstask()
    opprettNesteTask(
        type = nesteIverksettingstask.type,
        payload = payload,
        triggerTid = klokke.instant().plus(nesteIverksettingstask.ventetid),
    )
}
