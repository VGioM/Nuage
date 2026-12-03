package app.nuage

import app.nuage.data.Place
import org.junit.Assert.assertEquals
import org.junit.Test

/** Réglage « Nom de la ville » : la ville de « Ma position » peut être cachée (captures d'écran). */
class PlaceNameTest {
    private val here = Place(Place.CURRENT_ID, "Saint-Étienne", "Loire, France", 45.4, 4.4, isCurrent = true)
    private val city = Place("nice", "Nice", "France", 43.7, 7.3)

    @Test fun afficher() {
        assertEquals("Saint-Étienne", here.shownName(0))
        assertEquals("Saint-Étienne", here.shownName(0, widget = true))
    }

    @Test fun maPosition() {
        assertEquals("Ma position", here.shownName(1))
        assertEquals("Ma position", here.shownName(1, widget = true))
    }

    @Test fun masquer() {
        assertEquals("", here.shownName(2, widget = true))
        assertEquals("Ma position", here.shownName(2))
    }

    @Test fun villesEnregistreesInchangees() {
        for (m in 0..2) {
            assertEquals("Nice", city.shownName(m))
            assertEquals("Nice", city.shownName(m, widget = true))
        }
    }
}
