package net.donila.friend.module;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WarnedPlacesTest {
    @Test
    void remembersThePlaceForADay() {
        WarnedPlaces places = new WarnedPlaces();
        assertFalse(places.known(0, 64, 0, 100));
        places.remember(0, 64, 0, 100);
        assertTrue(places.known(5, 64, 0, 300));
        assertTrue(places.known(0, 64, 0, 100 + WarnedPlaces.REMEMBERED - 1));
        assertFalse(places.known(0, 64, 0, 100 + WarnedPlaces.REMEMBERED));
    }

    @Test
    void anotherPlaceIsNew() {
        WarnedPlaces places = new WarnedPlaces();
        places.remember(0, 64, 0, 100);
        assertFalse(places.known(20, 64, 0, 300));
        assertFalse(places.known(0, 80, 0, 300));
    }
}
