package tn.esprit.medivault.notification.entity;

import jakarta.persistence.*;
import lombok.*;
import tn.esprit.medivault.notification.enums.CategorieNotification;
import tn.esprit.medivault.notification.enums.PrioriteNotification;
import tn.esprit.medivault.notification.enums.StatutEnvoiEmail;
import tn.esprit.medivault.notification.enums.StatutLivraison;

import java.time.LocalDateTime;

@Entity
@Table(name = "notifications", indexes = {
        @Index(name = "idx_notif_destinataire_date", columnList = "destinataire_id, date_creation"),
        @Index(name = "idx_notif_destinataire_lue", columnList = "destinataire_id, lue"),
        @Index(name = "idx_notif_type_evenement", columnList = "type_evenement")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Identifiant utilisateur MediVault (ex. patient-ahmed, medecin-karim) ou "ADMIN". */
    @Column(name = "destinataire_id", nullable = false, length = 120)
    private String destinataireId;

    /** Rôle cible indicatif (PATIENT, MEDECIN, LABORANTIN, PHARMACIEN, ADMIN). */
    @Column(name = "destinataire_role", length = 30)
    private String destinataireRole;

    @Enumerated(EnumType.STRING)
    @Column(name = "categorie", nullable = false, length = 30)
    private CategorieNotification categorie;

    /** Nom de l'événement métier source (ex. WaitlistSlotProposed, RendezVousConfirme). */
    @Column(name = "type_evenement", nullable = false, length = 80)
    private String typeEvenement;

    @Column(name = "service_source", nullable = false, length = 50)
    private String serviceSource;

    @Column(name = "titre", nullable = false, length = 180)
    private String titre;

    @Column(name = "message", nullable = false, length = 1000)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(name = "priorite", nullable = false, length = 20)
    @Builder.Default
    private PrioriteNotification priorite = PrioriteNotification.NORMALE;

    @Column(name = "lue", nullable = false)
    @Builder.Default
    private boolean lue = false;

    @Column(name = "date_creation", nullable = false)
    private LocalDateTime dateCreation;

    @Column(name = "date_lecture")
    private LocalDateTime dateLecture;

    /** Référence métier facultative (id de RDV, analyse, visite, etc.). */
    @Column(name = "reference_type", length = 50)
    private String referenceType;

    @Column(name = "reference_id", length = 80)
    private String referenceId;

    /** Identifiant UUID ou clé métier de l'événement source pour traçabilité. */
    @Column(name = "event_id", length = 120)
    private String eventId;

    /** Clé unique (événement + destinataire) garantissant l'absence de doublon en base. */
    @Column(name = "cle_deduplication", nullable = false, unique = true, length = 220)
    private String cleDeduplication;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut_email", nullable = false, length = 20)
    @Builder.Default
    private StatutEnvoiEmail statutEmail = StatutEnvoiEmail.NON_APPLICABLE;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut_web", nullable = false, length = 20)
    @Builder.Default
    private StatutLivraison statutWeb = StatutLivraison.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut_email_canal", nullable = false, length = 20)
    @Builder.Default
    private StatutLivraison statutEmailCanal = StatutLivraison.NON_APPLICABLE;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut_whatsapp", nullable = false, length = 20)
    @Builder.Default
    private StatutLivraison statutWhatsapp = StatutLivraison.NON_APPLICABLE;

    @PrePersist
    void prePersist() {
        if (dateCreation == null) {
            dateCreation = LocalDateTime.now();
        }
        if (priorite == null) {
            priorite = PrioriteNotification.NORMALE;
        }
        if (statutEmail == null) {
            statutEmail = StatutEnvoiEmail.NON_APPLICABLE;
        }
        if (statutWeb == null) {
            statutWeb = StatutLivraison.PENDING;
        }
        if (statutEmailCanal == null) {
            statutEmailCanal = StatutLivraison.NON_APPLICABLE;
        }
        if (statutWhatsapp == null) {
            statutWhatsapp = StatutLivraison.NON_APPLICABLE;
        }
    }
}
