package tn.esprit.medivault.analyse.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tn.esprit.medivault.analyse.event.AnalyseAffecteeEvent;
import tn.esprit.medivault.analyse.event.ResultatDisponibleEvent;

/**
 * Les deux événements publiés par analyse-service sur l'exchange commun medivault.events :
 *   AnalyseAffectee    (analyse.affectee)    : une analyse est confiée à un laboratoire -> notification
 *   ResultatDisponible (resultat.disponible) : le résultat est saisi -> dossier-service, notification
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AnalyseEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    @Value("${medivault.rabbitmq.exchange}")
    private String exchange;

    @Value("${medivault.rabbitmq.routing-keys.resultat-disponible}")
    private String routingKeyResultatDisponible;

    @Value("${medivault.rabbitmq.routing-keys.analyse-affectee}")
    private String routingKeyAnalyseAffectee;

    /** Publié seulement après l'enregistrement (commit) : jamais d'événement pour un résultat non sauvegardé. */
    public void publierResultatDisponible(ResultatDisponibleEvent event) {
        apresCommit(routingKeyResultatDisponible, event);
    }

    /** Publié seulement après l'enregistrement de l'affectation (commit). */
    public void publierAnalyseAffectee(AnalyseAffecteeEvent event) {
        apresCommit(routingKeyAnalyseAffectee, event);
    }

    private void apresCommit(String cle, Object event) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    envoyer(cle, event);
                }
            });
        } else {
            envoyer(cle, event);
        }
    }

    private void envoyer(String cle, Object event) {
        try {
            rabbitTemplate.convertAndSend(exchange, cle, event);
            log.info("Événement publié ({}) : {}", cle, event);
        } catch (AmqpException e) {
            // RabbitMQ arrêté : les données restent enregistrées, on trace l'échec
            log.error("Échec de publication de l'événement {} ({}) : {}", cle, event, e.getMessage());
        }
    }
}
