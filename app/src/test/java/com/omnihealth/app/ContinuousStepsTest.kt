package com.omnihealth.app

import com.omnihealth.app.domain.localStepSnapshot
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Test

class ContinuousStepsTest {
    private val start=Instant.parse("2026-12-13T10:00:00Z")
    private fun entry(n:Long)=localStepSnapshot(n,start,ZoneOffset.UTC)
    private fun batches(fg:Boolean,expected:Int) {
        val window=StepWindow("A")
        val writes=mutableListOf<StepWrite>()
        repeat(1200) { i ->
            window.offer(entry(1),null,i*500L,fg)?.let { writes.add(it) }
        }
        window.drain()?.let { writes.add(it) }
        check(window.drain()==null)
        check(writes.sumOf { it.entry.steps }==1200L)
        check(writes.size==expected)
        println("foreground=$fg durationSec=600 events=1200 batches="+writes.size)
    }
    @Test fun foregroundWrites()=batches(true,200)
    @Test fun backgroundWrites()=batches(false,20)
    @Test fun restartUsesOnlyUncommittedSteps() {
        val old=entry(430).copy(sourceRecordId="A:800")
        val w=StepWindow("A")
        w.offer(entry(0),812,0,false)
        w.offer(entry(3),815,1,false)
        check(w.drain()!!.merge(old)!!.steps==445L)
        w.offer(entry(2),817,2,false)
        check(w.drain()!!.merge(entry(445).copy(sourceRecordId="A:815"))!!.steps==447L)
    }
    @Test fun stopOrRebootDoesNotReplaySteps() {
        val old=entry(430).copy(sourceRecordId="A:800")
        val w=StepWindow("B")
        w.offer(entry(0),10000,0,false)
        check(w.drain()!!.merge(old)!!.steps==430L)
    }
    @Test fun newDaySeparatesPendingSteps() {
        val w=StepWindow("A")
        w.offer(entry(5),null,0,false)
        val next=localStepSnapshot(3,start.plusSeconds(86400),ZoneOffset.UTC)
        check(w.offer(next,null,1000,false)!!.entry.steps==5L)
        check(w.drain()!!.entry==next)
    }
    @Test fun noPhantomRecordAtFirstReading() {
        val w=StepWindow("A")
        w.offer(entry(0),45822,0,false)
        check(w.drain()!!.merge(null)==null)
    }
    @Test fun returnToForegroundShortensPendingDelay() {
        val w=StepWindow("A")
        w.offer(entry(2),null,0,false)
        w.offer(entry(1),null,1000,true)
        check(w.deadline==4000L)
        check(w.drain()!!.entry.steps==3L)
    }
}
