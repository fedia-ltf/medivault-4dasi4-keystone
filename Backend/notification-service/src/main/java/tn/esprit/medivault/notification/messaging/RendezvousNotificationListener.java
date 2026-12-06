package tn.esprit.medivault.notification.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.notification.event.*;

@Component
@RequiredArgsConstructor
public class RendezvousNotificationListener {

    private final NotificationEventProcessor processor;

    @RabbitListener(queues = "${medivault.rabbitmq.queues.rendezvous-confirme}")
    public void onRendezVousConfirme(
            RendezVousConfirmeEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterRendezVousConfirme(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.rendezvous-annule}")
    public void onRendezVousAnnule(
            RendezVousAnnuleEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterRendezVousAnnule(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.waitlist-joined}")
    public void onWaitlistJoined(
            WaitlistJoinedEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterWaitlistJoined(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.waitlist-proposed}")
    public void onWaitlistProposed(
            WaitlistSlotProposedEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterWaitlistProposed(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.waitlist-accepted}")
    public void onWaitlistAccepted(
            WaitlistSlotAcceptedEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterWaitlistAccepted(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.waitlist-rejected}")
    public void onWaitlistRejected(
            WaitlistSlotRejectedEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterWaitlistRejected(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.waitlist-expired}")
    public void onWaitlistExpired(
            WaitlistSlotExpiredEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterWaitlistExpired(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.indisponibilite-creee}")
    public void onIndisponibiliteCreee(
            IndisponibiliteCreeeEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterIndisponibiliteCreee(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.indisponibilite-annulee}")
    public void onIndisponibiliteAnnulee(
            IndisponibiliteAnnuleeEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterIndisponibiliteAnnulee(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.rendezvous-a-reprogrammer}")
    public void onRendezVousAReprogrammer(
            RendezVousAReprogrammerEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterRendezVousAReprogrammer(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.rendezvous-reprogramme}")
    public void onRendezVousReprogramme(
            RendezVousReprogrammeEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterRendezVousReprogramme(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.rendezvous-reprogrammation-refusee}")
    public void onRendezVousReprogrammationRefusee(
            RendezVousReprogrammationRefuseeEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterRendezVousReprogrammationRefusee(event, messageId);
    }
}
