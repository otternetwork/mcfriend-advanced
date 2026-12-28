package net.donila.friend.module;

import java.util.ArrayList;
import java.util.List;

/** Places he has already warned about, so that a trap he lives next to does not make him repeat himself. */
final class WarnedPlaces {
    /** Traps this close to a warned place belong to it. */
    static final double NEAR = 8.0;
    /** A Minecraft day: after that a reminder is fine. */
    static final long REMEMBERED = 24000;

    private final List<Place> places = new ArrayList<>();

    boolean known(double x, double y, double z, long now) {
        this.places.removeIf(place -> now < place.warned || now - place.warned >= REMEMBERED);
        for (Place place : this.places) {
            double alongX = place.x - x;
            double alongY = place.y - y;
            double alongZ = place.z - z;
            if (alongX * alongX + alongY * alongY + alongZ * alongZ <= NEAR * NEAR) return true;
        }
        return false;
    }

    void remember(double x, double y, double z, long now) {
        this.places.add(new Place(x, y, z, now));
    }

    private static final class Place {
        final double x;
        final double y;
        final double z;
        final long warned;

        Place(double x, double y, double z, long warned) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.warned = warned;
        }
    }
}
