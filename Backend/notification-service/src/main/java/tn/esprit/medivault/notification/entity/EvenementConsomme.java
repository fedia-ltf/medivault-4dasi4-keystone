package tn.esprit.medivault.notification.entity;

import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.domain.Persistable;

import java.time.LocalDateTime;

/**
 * Journal d'idempotence des événements RabbitMQ consommés par notification-service.
 * Évite tout double traitement même en cas de redelivery ou de concurrence simultanée.
 */
@Entity
@Table(name = "evenements_consommes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class EvenementConsomme implements Persistable<String> {

    @Id
    @Column(name = "cle_idempotence", nullable = false, length = 180)
    private String cleIdempotence;

    @Column(name = "type_evenement", nullable = false, length = 80)
    private String typeEvenement;

    @Column(name = "date_traitement", nullable = false)
    private LocalDateTime dateTraitement;

    @Transient
    private boolean nouveau = true;

    public EvenementConsomme(String cleIdempotence, String typeEvenement, LocalDateTime dateTraitement) {
        this.cleIdempotence = cleIdempotence;
        this.typeEvenement = typeEvenement;
        this.dateTraitement = dateTraitement;
        this.nouveau = true;
    }

    @Override
    public String getId() {
        return cleIdempotence;
    }

    @Override
    public boolean isNew() {
        return nouveau;
    }

    @PostLoad
    @PostPersist
    void marquerPersiste() {
        this.nouveau = false;
    }
}
