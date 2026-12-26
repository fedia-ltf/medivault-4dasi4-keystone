package tn.esprit.medivault.notification.entity;

import jakarta.persistence.*;
import lombok.*;
import tn.esprit.medivault.notification.enums.CanalNotification;
import tn.esprit.medivault.notification.enums.StatutLivraison;

import java.time.LocalDateTime;

/**
 * Suivi indépendant de la livraison d'une notification sur un canal donné (WEB, EMAIL, WHATSAPP).
 * La contrainte unique sur cle_idempotence garantit l'absence de doublon par notification et canal.
 */
@Entity
@Table(name = "livraisons_notification",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_livraison_notif_canal", columnNames = {"notification_id", "canal"}),
                @UniqueConstraint(name = "uk_livraison_idempotence", columnNames = {"cle_idempotence"})
        },
        indexes = {
                @Index(name = "idx_livraison_retry", columnList = "statut, prochaine_tentative"),
                @Index(name = "idx_livraison_notif", columnList = "notification_id")
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LivraisonNotification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "notification_id", nullable = false)
    private Notification notification;

    @Enumerated(EnumType.STRING)
    @Column(name = "canal", nullable = false, length = 20)
    private CanalNotification canal;

    /** Cible résolue du canal : userId (WEB), email (EMAIL) ou numéro international (WHATSAPP). */
    @Column(name = "destinataire_cible", length = 180)
    private String destinataireCible;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 20)
    @Builder.Default
    private StatutLivraison statut = StatutLivraison.PENDING;

    /** Fournisseur utilisé : SSE, BREVO, RESEND, SMTP, OPENWA, CALLMEBOT, NONE. */
    @Column(name = "fournisseur", length = 30)
    private String fournisseur;

    @Column(name = "tentatives", nullable = false)
    @Builder.Default
    private int tentatives = 0;

    @Column(name = "max_tentatives", nullable = false)
    @Builder.Default
    private int maxTentatives = 3;

    @Column(name = "prochaine_tentative")
    private LocalDateTime prochaineTentative;

    @Column(name = "date_derniere_tentative")
    private LocalDateTime dateDerniereTentative;

    @Column(name = "date_envoi")
    private LocalDateTime dateEnvoi;

    @Column(name = "derniere_erreur", length = 500)
    private String derniereErreur;

    @Column(name = "cle_idempotence", nullable = false, length = 250)
    private String cleIdempotence;

    @Column(name = "date_creation", nullable = false)
    private LocalDateTime dateCreation;

    @PrePersist
    void prePersist() {
        if (dateCreation == null) {
            dateCreation = LocalDateTime.now();
        }
        if (statut == null) {
            statut = StatutLivraison.PENDING;
        }
        if (maxTentatives <= 0) {
            maxTentatives = 3;
        }
    }
}
