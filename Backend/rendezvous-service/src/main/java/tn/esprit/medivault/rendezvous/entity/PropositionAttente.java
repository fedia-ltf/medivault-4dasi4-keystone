package tn.esprit.medivault.rendezvous.entity;

import jakarta.persistence.*;
import lombok.*;
import tn.esprit.medivault.rendezvous.enums.StatutDemandeAttente;

import java.time.LocalDateTime;

/**
 * Proposition individuelle d'un créneau à une demande d'attente.
 * Permet à la demande principale de rester EN_ATTENTE lorsque la proposition est REFUSEE ou EXPIREE.
 */
@Entity
@Table(name = "propositions_attente")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PropositionAttente {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "demande_attente_id", nullable = false)
    private DemandeAttente demandeAttente;

    @Column(name = "creneau_id", nullable = false)
    private Long creneauId;

    @Column(name = "patient_id", nullable = false)
    private String patientId;

    @Column(name = "professionnel_id", nullable = false)
    private String professionnelId;

    @Column(name = "date_debut_creneau", nullable = false)
    private LocalDateTime dateDebutCreneau;

    @Column(name = "date_fin_creneau", nullable = false)
    private LocalDateTime dateFinCreneau;

    @Column(name = "date_proposition", nullable = false)
    private LocalDateTime dateProposition;

    @Column(name = "date_expiration", nullable = false)
    private LocalDateTime dateExpiration;

    @Column(name = "date_reponse")
    private LocalDateTime dateReponse;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatutDemandeAttente statut;

    @Version
    private Long version;
}
