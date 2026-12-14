package tn.esprit.medivault.rendezvous.entity;

import jakarta.persistence.*;
import lombok.*;
import tn.esprit.medivault.rendezvous.enums.StatutIndisponibilite;
import tn.esprit.medivault.rendezvous.enums.TypeProfessionnel;

import java.time.LocalDateTime;

/**
 * Indisponibilité exceptionnelle d'un professionnel de santé (congé, réunion, formation, urgence...).
 */
@Entity
@Table(name = "indisponibilites")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Indisponibilite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "professionnel_id", nullable = false)
    private String professionnelId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type_professionnel", nullable = false)
    private TypeProfessionnel typeProfessionnel;

    @Column(name = "date_debut", nullable = false)
    private LocalDateTime dateDebut;

    @Column(name = "date_fin", nullable = false)
    private LocalDateTime dateFin;

    @Column(nullable = false)
    private String motif;

    @Column(name = "date_creation", nullable = false)
    private LocalDateTime dateCreation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatutIndisponibilite statut;

    @Version
    private Long version;
}
