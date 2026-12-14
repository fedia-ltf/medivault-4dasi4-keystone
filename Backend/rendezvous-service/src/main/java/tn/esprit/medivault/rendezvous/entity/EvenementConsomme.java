package tn.esprit.medivault.rendezvous.entity;

import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.domain.Persistable;

import java.time.LocalDateTime;

/**
 * Registre d'idempotence des événements RabbitMQ consommés par rendezvous-service.
 * Empêche le double traitement en cas de nouvelle livraison (retry / redelivery / concurrence).
 */
@Entity
@Table(name = "evenements_consommes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EvenementConsomme implements Persistable<String> {

    @Id
    @Column(name = "cle_idempotence", nullable = false, length = 180)
    private String cleIdempotence;

    @Column(name = "type_evenement", nullable = false, length = 80)
    private String typeEvenement;

    @Column(name = "date_traitement", nullable = false)
    private LocalDateTime dateTraitement;

    @Transient
    @Builder.Default
    private boolean nouveau = true;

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
