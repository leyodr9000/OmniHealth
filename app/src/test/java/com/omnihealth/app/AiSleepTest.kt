package com.omnihealth.app

import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class AiSleepTest {
    private val now=ZonedDateTime.parse("2026-12-13T10:30+08:00[Asia/Shanghai]")
    private fun verify(text:String,clock:String="23:00",minutes:Int=480,offset:Int=-1,
                       start:String=clock,end:String="07:00") {
        val json="""{"kind":"sleep","start":"$start","end":"$end","dayOffset":$offset}"""
        val draft=AiApi.decode(json,"早餐",now.toLocalDate(),text,now)
        assertTrue(draft.valid)
        assertEquals(now.toLocalDate().plusDays(offset.toLong()).toString(),draft.startDay)
        assertEquals(clock,draft.startClock)
        assertEquals(minutes.toString(),draft.minutes)
    }
    @Test fun overnight()=verify("昨晚十一点睡到今早七点")
    @Test fun noteAfterWake()=verify("昨晚十一点睡到今早七点，现在补记")
    @Test fun twentyThree()=verify("昨晚二十三点半睡到现在","23:30",660,start="23:00")
    @Test fun earlyMorning()=verify("昨天晚上三点半睡到现在","03:30",420,0,start="15:30")
    @Test fun moodAfterWake()=verify("昨晚十一点睡到今天早上七点，现在很困")
    @Test fun leadingZero()=verify("昨晚十一点零五分睡到现在","23:05",685,start="23:00")
    @Test fun fiveMinutes()=verify("昨晚十一点五分睡到现在","23:05",685)
    @Test fun wakeOnly()=verify("今早七点起床，睡了八小时")
    @Test fun explicitEnd()=verify("十一点睡到今早七点")
    @Test fun punctuation()=verify("昨晚十一点入睡，一直睡到了现在",minutes=690)
    @Test fun invalidClock() {
        assertFalse(AiApi.decode("""{"kind":"sleep","start":"26:42","end":"07:00"}""","早餐").valid)
    }
}
