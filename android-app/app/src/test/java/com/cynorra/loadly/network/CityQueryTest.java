package com.cynorra.loadly.network;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class CityQueryTest {
    @Test public void matchesFeedSpelling() {
        assertEquals("istanbul", SupabaseClient.cityQuery(" İstanbul "));
        assertEquals("izmir", SupabaseClient.cityQuery("İZMİR"));
        assertEquals("Balıkesir", SupabaseClient.cityQuery("BALIKESIR"));
        assertEquals("balıkesir", SupabaseClient.cityQuery("Balıkesir"));
        assertEquals("berlin", SupabaseClient.cityQuery("Berlin"));
    }
}