package tn.esprit.medivault.notification.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Préférences de notification d'un utilisateur par type d'événement.
 * La valeur typeEvenement = "*" représente les préférences globales par défaut de l'utilisateur
 * (incluant son consentement explicite WhatsApp).
 */
@Entity
@Table(name = "preferences_notification",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_pref_user_event", columnNames = {"utilisateur_id", "type_evenement"})
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PreferenceNotification {

    public static final String EVENEMENT_GLOBAL = "*";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "utilisateur_id", nullable = false, length = 120)
    private String utilisateurId;

    @Column(name = "type_evenement", nullable = false, length = 80)
    @Builder.Default
    private String typeEvenement = EVENEMENT_GLOBAL;

    @Column(name = "web_actif", nullable = false)
    @Builder.Default
    private boolean webActif = true;

    @Column(name = "email_actif", nullable = false)
    @Builder.Default
    private boolean emailActif = true;

    @Column(name = "whatsapp_actif", nullable = false)
    @Builder.Default
    private boolean whatsappActif = true;

    /** Consentement explicite à recevoir des messages WhatsApp (règle globale ou spécifique). */
    @Column(name = "consentement_whatsapp", nullable = false)
    @Builder.Default
    private boolean consentementWhatsapp = true;

    @Column(name = "date_mise_a_jour", nullable = false)
    private LocalDateTime dateMiseAJour;

    @PrePersist
    @PreUpdate
    void touch() {
        if (typeEvenement == null || typeEvenement.isBlank()) {
            typeEvenement = EVENEMENT_GLOBAL;
        }
        dateMiseAJour = LocalDateTime.now();
    }
}
