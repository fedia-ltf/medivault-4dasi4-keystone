package tn.esprit.medivault.notification.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.notification.event.QuotaBientotEpuiseEvent;
import tn.esprit.medivault.notification.event.QuotaRedistribueEvent;
import tn.esprit.medivault.notification.event.SanctionPharmacieEvent;

@Component
@RequiredArgsConstructor
public class MedicamentNotificationListener {

    private final NotificationEventProcessor processor;

    @RabbitListener(queues = "${medivault.rabbitmq.queues.pharmacie-sanction}")
    public void onSanctionPharmacie(
            SanctionPharmacieEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterSanctionPharmacie(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.quota-bientot-epuise}")
    public void onQuotaBientotEpuise(
            QuotaBientotEpuiseEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterQuotaBientotEpuise(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.quota-redistribue:notification.quota-redistribue}")
    public void onQuotaRedistribue(
            QuotaRedistribueEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterQuotaRedistribue(event, messageId);
    }
}
