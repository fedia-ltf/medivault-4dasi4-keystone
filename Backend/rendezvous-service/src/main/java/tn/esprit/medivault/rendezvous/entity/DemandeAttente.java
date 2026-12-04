package tn.esprit.medivault.rendezvous.entity;

import jakarta.persistence.*;
import lombok.*;
import tn.esprit.medivault.rendezvous.enums.PreferenceMoment;
import tn.esprit.medivault.rendezvous.enums.StatutDemandeAttente;
import tn.esprit.medivault.rendezvous.enums.TypeProfessionnel;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.Set;

/**
 * Demande d'inscription en liste d'attente intelligente (Smart Waitlist) avec préférences personnelles.
 */
@Entity
@Table(name = "demandes_attente")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DemandeAttente {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private String patientId;

    @Column(name = "professionnel_id", nullable = false)
    private String professionnelId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type_professionnel", nullable = false)
    private TypeProfessionnel typeProfessionnel;

    @Column(name = "date_debut_souhaitee", nullable = false)
    private LocalDate dateDebutSouhaitee;

    @Column(name = "date_fin_souhaitee", nullable = false)
    private LocalDate dateFinSouhaitee;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "demande_attente_jours", joinColumns = @JoinColumn(name = "demande_attente_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "jour_semaine", nullable = false)
    @Builder.Default
    private Set<DayOfWeek> joursPreferes = new HashSet<>();

    @Column(name = "heure_debut", nullable = false)
    private LocalTime heureDebut;

    @Column(name = "heure_fin", nullable = false)
    private LocalTime heureFin;

    @Enumerated(EnumType.STRING)
    @Column(name = "preference_moment", nullable = false)
    @Builder.Default
    private PreferenceMoment preferenceMoment = PreferenceMoment.INDIFFERENT;

    @Column(nullable = false)
    private String motif;

    @Column(length = 500)
    private String description;

    /** Renseigné si le professionnel est un LABORANTIN (analyse EN_ATTENTE dans analyse-service). */
    @Column(name = "analyse_id")
    private Long analyseId;

    @Column(name = "date_inscription", nullable = false)
    private LocalDateTime dateInscription;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatutDemandeAttente statut;

    @Column(name = "creneau_propose_id")
    private Long creneauProposeId;

    @Column(name = "proposition_active_id")
    private Long propositionActiveId;

    @Column(name = "date_expiration_proposition")
    private LocalDateTime dateExpirationProposition;

    @Column(name = "rendez_vous_confirme_id")
    private Long rendezVousConfirmeId;

    @Version
    private Long version;
}
