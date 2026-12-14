package tn.esprit.medivault.soindomicile.entities;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Règles portées par les entités : RG1 (génération des visites), RG4 (seuil), RG5 (annulation), RG9 (horaires). */
class ReglesEntitesTest {

    @Test
    void planQuotidienSurTroisJours_genereTroisVisitesDemandees_RG1() {
        LocalDate debut = LocalDate.now().plusDays(1);
        PlanSuivi plan = PlanSuivi.builder().patientId("patient-ahmed").pharmacieId("ph-ennasr").adresse("Ariana")
                .typeSoin(TypeSoin.MESURE_TENSION).frequence(Frequence.QUOTIDIENNE)
                .dateDebut(debut).dateFin(debut.plusDays(2)).heureVisite(LocalTime.of(9, 0)).build();

        var visites = plan.genererVisites(LocalDateTime.now());

        assertThat(visites).hasSize(3).allMatch(v -> v.getStatut() == StatutVisite.DEMANDEE && v.getPlan() == plan);
    }

    @Test
    void seuilDeTension_RG4() {
        Visite haute = Visite.builder().tension("16/10").build();
        Visite normale = Visite.builder().tension("12/8").build();

        assertThat(haute.estAnormale("tension>14/9")).isTrue();
        assertThat(normale.estAnormale("tension>14/9")).isFalse();
        assertThat(Visite.builder().glycemie(2.1).build().estAnormale("glycemie>1.8")).isTrue();
    }

    @Test
    void annulation_jusqua2hAvant_RG5() {
        LocalDateTime maintenant = LocalDateTime.now();
        Visite dans3h = Visite.builder().statut(StatutVisite.DEMANDEE).date(maintenant.plusHours(3)).build();
        Visite dans1h = Visite.builder().statut(StatutVisite.DEMANDEE).date(maintenant.plusHours(1)).build();

        assertThat(dans3h.peutEtreAnnulee(maintenant)).isTrue();
        assertThat(dans1h.peutEtreAnnulee(maintenant)).isFalse();
    }

    @Test
    void infirmierDisponibleDansSesHoraires_RG9() {
        Infirmier i = Infirmier.builder().heureDebut(LocalTime.of(8, 0)).heureFin(LocalTime.of(16, 0)).build();

        assertThat(i.disponibleA(LocalTime.of(10, 0))).isTrue();
        assertThat(i.disponibleA(LocalTime.of(18, 0))).isFalse();
    }
}
