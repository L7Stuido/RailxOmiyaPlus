package com.omiyaplus.railx.board.client;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class StopTickerTest {
    @Test void shortStopsStayStillAndLongStopsHoldBothEndsBeforeRepeating() {
        for(int tick=0;tick<500;tick++)assertEquals(0,StopTicker.offset(tick,0,false));
        assertEquals(0,StopTicker.offset(30,501,false));
        assertEquals(2,StopTicker.offset(31,501,false));
        assertEquals(500,StopTicker.offset(280,501,false));
        assertEquals(501,StopTicker.offset(281,501,false));
        assertEquals(501,StopTicker.offset(310,501,false));
        assertEquals(0,StopTicker.offset(311,501,false));
    }
    @Test void secondDepartureWaitsForLastStopEvenAcrossLanguageCycles() {
        assertEquals(-1,StopTicker.offset(159,701,true));
        assertEquals(0,StopTicker.offset(160,701,true));
        assertEquals(20,StopTicker.offset(200,701,true));
        assertEquals(420,StopTicker.offset(400,701,true));
        assertEquals(701,StopTicker.offset(570,701,true));
        assertEquals(-1,StopTicker.offset(571,701,true));
    }
}
