package tn.esprit.medivault.notification.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.notification.event.AlerteMesureEvent;
import tn.esprit.medivault.notification.event.InfirmierAffecteEvent;
import tn.esprit.medivault.notification.event.PlanSuiviCreeEvent;
import tn.esprit.medivault.notification.event.SoinRealiseEvent;
import tn.esprit.medivault.notification.event.VisiteDemandeeEvent;

@Component
@RequiredArgsConstructor
public class SoinDomicileNotificationListener {

    private final NotificationEventProcessor processor;

    @RabbitListener(queues = "${medivault.rabbitmq.queues.soin-realise}")
    public void onSoinRealise(
            SoinRealiseEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterSoinRealise(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.plan-suivi-cree:notification.plan-suivi-cree}")
    public void onPlanSuiviCree(
            PlanSuiviCreeEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterPlanSuiviCree(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.visite-demandee:notification.visite-demandee}")
    public void onVisiteDemandee(
            VisiteDemandeeEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterVisiteDemandee(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.infirmier-affecte:notification.infirmier-affecte}")
    public void onInfirmierAffecte(
            InfirmierAffecteEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterInfirmierAffecte(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.mesure-alerte}")
    public void onAlerteMesure(
            AlerteMesureEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterAlerteMesure(event, messageId);
    }
}
