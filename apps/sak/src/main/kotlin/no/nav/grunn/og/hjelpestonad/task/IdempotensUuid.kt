package no.nav.grunn.og.hjelpestonad.task

import efterlatte.prosessering.TaskKontekst
import java.util.UUID

/** Samme task gir samme uuid ved hvert nytt forsøk */
fun TaskKontekst<*>.idempotensUuid(): UUID = UUID.nameUUIDFromBytes("grunn-og-hjelpestonad:${task.type}:${task.id}".toByteArray())
