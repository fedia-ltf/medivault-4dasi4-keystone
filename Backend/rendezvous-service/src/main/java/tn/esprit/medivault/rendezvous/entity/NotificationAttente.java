package tn.esprit.medivault.rendezvous.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Notification persistée pour le patient concernant l'état de sa liste d'attente.
 */
@Entity
@Table(name = "notifications_attente")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NotificationAttente {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private String patientId;

    @Column(name = "demande_attente_id", nullable = false)
    private Long demandeAttenteId;

    @Column(name = "proposition_id")
    private Long propositionId;

    @Column(name = "creneau_id")
    private Long creneauId;

    @Column(nullable = false, length = 40)
    private String type;

    @Column(nullable = false, length = 160)
    private String titre;

    @Column(nullable = false, length = 600)
    private String message;

    @Column(name = "date_creation", nullable = false)
    private LocalDateTime dateCreation;

    @Column(name = "date_expiration")
    private LocalDateTime dateExpiration;

    @Column(nullable = false)
    @Builder.Default
    private boolean lue = false;
}
