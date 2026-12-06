package tn.esprit.medivault.notification.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.notification.event.AnalyseAffecteeEvent;
import tn.esprit.medivault.notification.event.ResultatDisponibleEvent;

@Component
@RequiredArgsConstructor
public class AnalyseNotificationListener {

    private final NotificationEventProcessor processor;

    @RabbitListener(queues = "${medivault.rabbitmq.queues.analyse-affectee}")
    public void onAnalyseAffectee(
            AnalyseAffecteeEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterAnalyseAffectee(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.resultat-disponible}")
    public void onResultatDisponible(
            ResultatDisponibleEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterResultatDisponible(event, messageId);
    }
}
