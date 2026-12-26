package tn.esprit.medivault.notification.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.notification.event.OrdonnanceAnnuleeEvent;
import tn.esprit.medivault.notification.event.OrdonnanceCreeeEvent;
import tn.esprit.medivault.notification.event.ReinitialisationMotDePasseEvent;
import tn.esprit.medivault.notification.event.UtilisateurCreeEvent;
import tn.esprit.medivault.notification.service.ConfidentialNotificationService;

@Component
@RequiredArgsConstructor
public class OrdonnanceUserNotificationListener {

    private final NotificationEventProcessor processor;
    private final ConfidentialNotificationService confidentialNotificationService;

    @RabbitListener(queues = "${medivault.rabbitmq.queues.utilisateur-cree}")
    public void onUtilisateurCree(
            UtilisateurCreeEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterUtilisateurCree(event, messageId);
    }

    /**
     * Canal confidentiel : envoie le lien de réinitialisation UNIQUEMENT sur le canal demandé
     * (EMAIL : Brevo/Resend -> SMTP/Mailpit, ou WHATSAPP : OpenWA/CallMeBot), sans historisation ni SSE.
     */
    @RabbitListener(queues = "${medivault.rabbitmq.queues.reinitialisation-mot-de-passe:notification.reinitialisation-mot-de-passe}")
    public void onReinitialisationMotDePasse(ReinitialisationMotDePasseEvent event) {
        if (event == null) {
            return;
        }
        confidentialNotificationService.envoyerLienReinitialisation(
                event.canal(),
                event.email(),
                event.telephone(),
                event.prenom(),
                event.lienReinitialisation(),
                event.dureeMinutes());
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.ordonnance-creee}")
    public void onOrdonnanceCreee(
            OrdonnanceCreeeEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterOrdonnanceCreee(event, messageId);
    }

    @RabbitListener(queues = "${medivault.rabbitmq.queues.ordonnance-annulee:notification.ordonnance-annulee}")
    public void onOrdonnanceAnnulee(
            OrdonnanceAnnuleeEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {
        processor.traiterOrdonnanceAnnulee(event, messageId);
    }
}
