package tn.esprit.medivault.rendezvous.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.rendezvous.event.RendezVousAnnuleEvent;
import tn.esprit.medivault.rendezvous.event.RendezVousConfirmeEvent;
import tn.esprit.medivault.rendezvous.event.WaitlistJoinedEvent;
import tn.esprit.medivault.rendezvous.event.WaitlistSlotAcceptedEvent;
import tn.esprit.medivault.rendezvous.event.WaitlistSlotExpiredEvent;
import tn.esprit.medivault.rendezvous.event.WaitlistSlotProposedEvent;
import tn.esprit.medivault.rendezvous.event.WaitlistSlotRejectedEvent;

@Component
@RequiredArgsConstructor
@Slf4j
public class RendezvousEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    @Value("${medivault.rabbitmq.exchange}")
    private String exchange;

    @Value("${medivault.rabbitmq.routing-keys.rendezvous-confirme}")
    private String routingKeyRendezVousConfirme;

    @Value("${medivault.rabbitmq.routing-keys.rendezvous-annule}")
    private String routingKeyRendezVousAnnule;

    @Value("${medivault.rabbitmq.routing-keys.waitlist-joined:waitlist.joined}")
    private String routingKeyWaitlistJoined;

    @Value("${medivault.rabbitmq.routing-keys.waitlist-proposed:waitlist.proposed}")
    private String routingKeyWaitlistProposed;

    @Value("${medivault.rabbitmq.routing-keys.waitlist-accepted:waitlist.accepted}")
    private String routingKeyWaitlistAccepted;

    @Value("${medivault.rabbitmq.routing-keys.waitlist-rejected:waitlist.rejected}")
    private String routingKeyWaitlistRejected;

    @Value("${medivault.rabbitmq.routing-keys.waitlist-expired:waitlist.expired}")
    private String routingKeyWaitlistExpired;

    public void publierRendezVousConfirme(RendezVousConfirmeEvent event) {
        publier(routingKeyRendezVousConfirme, "RendezVousConfirme", event);
    }

    public void publierRendezVousAnnule(RendezVousAnnuleEvent event) {
        publier(routingKeyRendezVousAnnule, "RendezVousAnnule", event);
    }

    public void publierWaitlistJoined(WaitlistJoinedEvent event) {
        publier(routingKeyWaitlistJoined, "WaitlistJoined", event);
    }

    public void publierWaitlistProposed(WaitlistSlotProposedEvent event) {
        publier(routingKeyWaitlistProposed, "WaitlistSlotProposed", event);
    }

    public void publierWaitlistAccepted(WaitlistSlotAcceptedEvent event) {
        publier(routingKeyWaitlistAccepted, "WaitlistSlotAccepted", event);
    }

    public void publierWaitlistRejected(WaitlistSlotRejectedEvent event) {
        publier(routingKeyWaitlistRejected, "WaitlistSlotRejected", event);
    }

    public void publierWaitlistExpired(WaitlistSlotExpiredEvent event) {
        publier(routingKeyWaitlistExpired, "WaitlistSlotExpired", event);
    }

    private void publier(String routingKey, String nomEvenement, Object event) {
        try {
            rabbitTemplate.convertAndSend(exchange, routingKey, event);
            log.info("Événement {} publié sur {} avec la clé {} : {}", nomEvenement, exchange, routingKey, event);
        } catch (AmqpException e) {
            log.error("Échec de publication de {} ({}) : {}", nomEvenement, event, e.getMessage());
        }
    }
}
