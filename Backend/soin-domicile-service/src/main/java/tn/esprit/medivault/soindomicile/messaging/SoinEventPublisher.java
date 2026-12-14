package tn.esprit.medivault.soindomicile.messaging;

import tn.esprit.medivault.soindomicile.dto.InfirmierAffecteEvent;
import tn.esprit.medivault.soindomicile.dto.PlanSuiviCreeEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.soindomicile.dto.AlerteMesureEvent;
import tn.esprit.medivault.soindomicile.dto.SoinRealiseEvent;
import tn.esprit.medivault.soindomicile.dto.VisiteDemandeeEvent;

@Component
@RequiredArgsConstructor
@Slf4j
public class SoinEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    @Value("${medivault.rabbitmq.exchange}") private String exchange;
    @Value("${medivault.rabbitmq.routing-key.soin-realise}") private String cleSoin;
    @Value("${medivault.rabbitmq.routing-key.alerte-mesure}") private String cleAlerte;
    @Value("${medivault.rabbitmq.routing-key.plan-suivi-cree:plan.suivi.cree}") private String clePlan;
    @Value("${medivault.rabbitmq.routing-key.infirmier-affecte:visite.infirmier.affecte}") private String cleAffectation;
    @Value("${medivault.rabbitmq.routing-key.visite-demandee:visite.demandee}") private String cleDemande;

    public void publierSoinRealise(SoinRealiseEvent e) {
        rabbitTemplate.convertAndSend(exchange, cleSoin, e);
        log.info("SoinRealise publié : {}", e);
    }

    /** La prescription reste enregistrée même si RabbitMQ est arrêté : seule la notification est perdue. */
    public void publierPlanSuiviCree(PlanSuiviCreeEvent e) {
        try {
            rabbitTemplate.convertAndSend(exchange, clePlan, e);
            log.info("PlanSuiviCree publié : {}", e);
        } catch (AmqpException ex) {
            log.warn("PlanSuiviCree non publié (RabbitMQ indisponible) pour le plan {} : {}", e.planId(), ex.getMessage());
        }
    }

    /** La demande reste enregistrée même si RabbitMQ est arrêté : seule la notification au pharmacien est perdue. */
    public void publierVisiteDemandee(VisiteDemandeeEvent e) {
        try {
            rabbitTemplate.convertAndSend(exchange, cleDemande, e);
            log.info("VisiteDemandee publiée : {}", e);
        } catch (AmqpException ex) {
            log.warn("VisiteDemandee non publiée (RabbitMQ indisponible) pour la visite {} : {}", e.visiteId(), ex.getMessage());
        }
    }

    /** L'affectation reste enregistrée même si RabbitMQ est arrêté : seule la notification est perdue. */
    public void publierInfirmierAffecte(InfirmierAffecteEvent e) {
        try {
            rabbitTemplate.convertAndSend(exchange, cleAffectation, e);
            log.info("InfirmierAffecte publié : {}", e);
        } catch (AmqpException ex) {
            log.warn("InfirmierAffecte non publié (RabbitMQ indisponible) pour la visite {} : {}", e.visiteId(), ex.getMessage());
        }
    }

    public void publierAlerteMesure(AlerteMesureEvent e) {
        rabbitTemplate.convertAndSend(exchange, cleAlerte, e);
        log.info("AlerteMesure publiée : {}", e);
    }
}
