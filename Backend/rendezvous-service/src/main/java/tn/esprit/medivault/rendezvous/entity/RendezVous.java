package tn.esprit.medivault.rendezvous.entity;

import jakarta.persistence.*;
import lombok.*;
import tn.esprit.medivault.rendezvous.enums.StatutRdv;

import java.time.LocalDateTime;

/**
 * Rendez-vous pris par un patient sur un créneau donné.
 * patientId est l'identifiant String MongoDB de user-service (pas de clé étrangère).
 * analyseId est l'identifiant Long de l'analyse prescrite (renseigné seulement pour un rendez-vous au laboratoire).
 */
@Entity
@Table(name = "rendez_vous")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RendezVous {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private String patientId;

    @Column(nullable = false)
    private String motif;

    /** Précisions facultatives du patient (symptômes, consignes). */
    @Column(length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private StatutRdv statut;

    /**
     * Renseigné seulement si rendez-vous au laboratoire (pour réaliser une analyse prescrite).
     */
    @Column(name = "analyse_id")
    private Long analyseId;

    @OneToOne
    @JoinColumn(name = "creneau_id", nullable = false, unique = true)
    private Creneau creneau;

    /** Indisponibilité ayant déclenché le passage à A_REPROGRAMMER. */
    @Column(name = "indisponibilite_id")
    private Long indisponibiliteId;

    /** Traçabilité : identifiant du RDV d'origine si ce RDV résulte d'une reprogrammation. */
    @Column(name = "reprogramme_depuis_id")
    private Long reprogrammeDepuisId;

    /** Traçabilité : identifiant du nouveau RDV confirmé après reprogrammation. */
    @Column(name = "nouveau_rendez_vous_id")
    private Long nouveauRendezVousId;

    /** True si le patient a refusé les propositions alternatives sans annuler le RDV. */
    @Column(name = "reprogrammation_refusee", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean reprogrammationRefusee = false;

    /** Consultation (dossier-service) réalisée lors de ce rendez-vous, renseignée par ConsultationAjoutee. */
    @Column(name = "consultation_id")
    private Long consultationId;

    @Column(name = "date_reprogrammation")
    private LocalDateTime dateReprogrammation;

    public void annuler() {
        this.statut = StatutRdv.ANNULE;
    }

    public void terminer() {
        this.statut = StatutRdv.TERMINE;
    }

    /** Clôture le rendez-vous et mémorise la consultation qui y a été faite. */
    public void terminer(Long consultationId) {
        terminer();
        this.consultationId = consultationId;
    }

    public void marquerAReprogrammer(Long indispoId) {
        this.statut = StatutRdv.A_REPROGRAMMER;
        this.indisponibiliteId = indispoId;
        this.reprogrammationRefusee = false;
    }
}
