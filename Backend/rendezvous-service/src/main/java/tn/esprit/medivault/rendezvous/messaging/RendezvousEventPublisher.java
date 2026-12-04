package tn.esprit.medivault.rendezvous.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.rendezvous.event.IndisponibiliteAnnuleeEvent;
import tn.esprit.medivault.rendezvous.event.IndisponibiliteCreeeEvent;
import tn.esprit.medivault.rendezvous.event.RendezVousAReprogrammerEvent;
import tn.esprit.medivault.rendezvous.event.RendezVousAnnuleEvent;
import tn.esprit.medivault.rendezvous.event.RendezVousConfirmeEvent;
import tn.esprit.medivault.rendezvous.event.RendezVousReprogrammeEvent;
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

    @Value("${medivault.rabbitmq.routing-keys.indisponibilite-creee:indisponibilite.creee}")
    private String routingKeyIndisponibiliteCreee;

    @Value("${medivault.rabbitmq.routing-keys.indisponibilite-annulee:indisponibilite.annulee}")
    private String routingKeyIndisponibiliteAnnulee;

    @Value("${medivault.rabbitmq.routing-keys.rendezvous-a-reprogrammer:rendezvous.a-reprogrammer}")
    private String routingKeyRendezVousAReprogrammer;

    @Value("${medivault.rabbitmq.routing-keys.rendezvous-reprogramme:rendezvous.reprogramme}")
    private String routingKeyRendezVousReprogramme;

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

    public void publierIndisponibiliteCreee(IndisponibiliteCreeeEvent event) {
        publier(routingKeyIndisponibiliteCreee, "IndisponibiliteCreee", event);
    }

    public void publierIndisponibiliteAnnulee(IndisponibiliteAnnuleeEvent event) {
        publier(routingKeyIndisponibiliteAnnulee, "IndisponibiliteAnnulee", event);
    }

    public void publierRendezVousAReprogrammer(RendezVousAReprogrammerEvent event) {
        publier(routingKeyRendezVousAReprogrammer, "RendezVousAReprogrammer", event);
    }

    public void publierRendezVousReprogramme(RendezVousReprogrammeEvent event) {
        publier(routingKeyRendezVousReprogramme, "RendezVousReprogramme", event);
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
