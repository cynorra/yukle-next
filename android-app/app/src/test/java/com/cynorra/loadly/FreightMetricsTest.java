package com.cynorra.loadly;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class FreightMetricsTest {
    @Test public void usesCountryNotDistanceUnitForCurrency() {
        assertEquals("₺", FreightMetrics.currencySymbol("Türkiye"));
        assertEquals("€", FreightMetrics.currencySymbol("Germany"));
        assertEquals("€", FreightMetrics.currencySymbol("DE"));
        assertEquals("£", FreightMetrics.currencySymbol("United Kingdom"));
        assertEquals("$", FreightMetrics.currencySymbol("US"));
        assertEquals("", FreightMetrics.currencySymbol(null));
    }

    @Test public void includesEmptyDistanceAndHandlesLosses() {
        FreightMetrics.ProfitResult result = FreightMetrics.calculateProfit(1500,100,20,3,50);
        assertEquals(120, result.totalDistance, 0.001);
        assertEquals(2000, result.fuelCost, 0.001);
        assertEquals(-500, result.netProfit, 0.001);
    }
}
