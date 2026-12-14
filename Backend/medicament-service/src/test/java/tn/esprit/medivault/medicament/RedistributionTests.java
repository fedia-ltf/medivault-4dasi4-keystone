package tn.esprit.medivault.medicament;

import org.junit.jupiter.api.Test;
import tn.esprit.medivault.medicament.simulation.Redistribution;
import tn.esprit.medivault.medicament.simulation.Redistribution.Entree;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

// Le calcul du simulateur de crise, seul (fonctions pures : pas de base, pas de Spring).
class RedistributionTests {

    private static int somme(int[] t) {
        return IntStream.of(t).sum();
    }

    @Test
    void demandePrevue_auRythmeDesVentes() {
        // 30 boîtes vendues en 10 jours (3 par jour), 20 jours restants : 30 + 60 = 90
        assertEquals(90, Redistribution.demandePrevue(100, 30, 10, 30, 0));
        // même chose avec +50 % sur la demande à venir : 30 + 90 = 120
        assertEquals(120, Redistribution.demandePrevue(100, 30, 10, 30, 50));
        // aucune vente encore : on suppose qu'elle utilisera son quota
        assertEquals(40, Redistribution.demandePrevue(40, 0, 10, 30, 0));
        // dernier jour du mois : plus rien à venir
        assertEquals(30, Redistribution.demandePrevue(100, 30, 30, 30, 0));
    }

    @Test
    void leSurplusDesUnsVaAuxAutres_sansInventerDeBoites() {
        // A va manquer (demande 90 pour 50), B a trop (demande 20 pour 70)
        List<Entree> e = List.of(new Entree(50, 30, 90, false), new Entree(70, 10, 20, false));
        int[] p = Redistribution.redistribuer(e, 120);
        assertEquals(120, somme(p));
        assertEquals(90, p[0]);
        assertEquals(30, p[1]);
    }

    @Test
    void stockInsuffisant_partageEtJamaisSousLeVendu() {
        List<Entree> e = List.of(new Entree(50, 40, 200, false), new Entree(50, 45, 200, false));
        int[] p = Redistribution.redistribuer(e, 100);
        assertEquals(100, somme(p));
        assertTrue(p[0] >= 40 && p[1] >= 45);
    }

    @Test
    void pharmacieFermee_gardeSeulementCeQuEllEAVendu() {
        List<Entree> e = List.of(new Entree(60, 20, 20, true), new Entree(40, 30, 100, false));
        int[] p = Redistribution.redistribuer(e, 100);
        assertEquals(20, p[0]);
        assertEquals(80, p[1]);
    }

    @Test
    void baisseDuStock_retireDAbordLeSurplus() {
        // stock 100 -> 70 : B a 30 boîtes de surplus, on les retire d'abord à B
        List<Entree> e = List.of(new Entree(50, 10, 50, false), new Entree(50, 10, 20, false));
        int[] p = Redistribution.redistribuer(e, 70);
        assertEquals(70, somme(p));
        assertEquals(50, p[0]);
        assertEquals(20, p[1]);
    }

    @Test
    void baisseImpossibleSousLeVendu() {
        List<Entree> e = List.of(new Entree(50, 45, 50, false), new Entree(50, 45, 50, false));
        int[] p = Redistribution.redistribuer(e, 10);
        assertArrayEquals(new int[]{45, 45}, p);
    }

    @Test
    void personneNeManque_aucunChangement() {
        List<Entree> e = List.of(new Entree(50, 10, 40, false), new Entree(50, 10, 45, false));
        assertArrayEquals(new int[]{50, 50}, Redistribution.redistribuer(e, 100));
    }
}
