package com.omnihealth.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

fun localDayWindow(date: LocalDate, zone: ZoneId): Pair<Instant, Instant> =
    date.atStartOfDay(zone).toInstant() to date.plusDays(1).atStartOfDay(zone).toInstant()
