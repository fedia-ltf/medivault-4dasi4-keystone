package tn.esprit.medivault.user.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.user.dto.ReinitialisationMotDePasseEvent;
import tn.esprit.medivault.user.dto.UtilisateurCreeEvent;
import tn.esprit.medivault.user.dto.UtilisateurStatutModifieEvent;

@Component
@RequiredArgsConstructor
@Slf4j
public class UserEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    @Value("${medivault.rabbitmq.exchange}")
    private String exchange;

    @Value("${medivault.rabbitmq.routing-key.utilisateur-cree}")
    private String routingKeyUtilisateurCree;

    @Value("${medivault.rabbitmq.routing-key.utilisateur-statut-modifie:utilisateur.statut.modifie}")
    private String routingKeyStatutModifie;

    @Value("${medivault.rabbitmq.routing-key.reinitialisation-mot-de-passe:utilisateur.reinitialisation-mot-de-passe}")
    private String routingKeyReinitialisationMdp;

    public void publierUtilisateurCree(UtilisateurCreeEvent event) {
        try {
            rabbitTemplate.convertAndSend(exchange, routingKeyUtilisateurCree, event);
            log.info("Événement UtilisateurCree publié : {}", event);
        } catch (AmqpException e) {
            // RabbitMQ arrêté : le compte reste créé, on trace l'échec
            log.error("Échec de publication de UtilisateurCree ({}) : {}", event, e.getMessage());
        }
    }

    public void publierStatutModifie(UtilisateurStatutModifieEvent event) {
        try {
            rabbitTemplate.convertAndSend(exchange, routingKeyStatutModifie, event);
            log.info("Événement UtilisateurStatutModifie publié : {}", event);
        } catch (AmqpException e) {
            // RabbitMQ arrêté : le changement de statut reste enregistré
            log.error("Échec de publication de UtilisateurStatutModifie ({}) : {}", event, e.getMessage());
        }
    }

    /**
     * Publie la demande confidentielle de réinitialisation de mot de passe vers notification-service.
     * Ne journalise jamais le lien secret.
     */
    public void publierReinitialisationMotDePasse(ReinitialisationMotDePasseEvent event) {
        try {
            rabbitTemplate.convertAndSend(exchange, routingKeyReinitialisationMdp, event);
            log.info("Événement ReinitialisationMotDePasse publié pour utilisateur={} (canal={})",
                    event.utilisateurId(), event.canal());
        } catch (AmqpException e) {
            log.error("Échec de publication de ReinitialisationMotDePasse pour {} : {}",
                    event.utilisateurId(), e.getMessage());
            throw e;
        }
    }
}
