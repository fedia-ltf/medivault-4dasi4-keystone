package tn.esprit.medivault.notification.config;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.retry.RepublishMessageRecoverer;
import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Configuration RabbitMQ de notification-service :
 * - Réutilise l'exchange topic commun medivault.events.
 * - Déclare une file durable dédiée par type d'événement consommé.
 * - Redirige tout message en échec après épuisement des retries vers notification.dlx -> notification.dlq.
 */
@Configuration
public class RabbitMQConfig {

    @Value("${medivault.rabbitmq.exchange}")
    private String exchange;

    @Value("${medivault.rabbitmq.dlx}")
    private String dlxExchange;

    @Value("${medivault.rabbitmq.queues.dlq}")
    private String dlqQueue;

    @Value("${medivault.rabbitmq.routing-keys.dlq}")
    private String dlqRoutingKey;

    @Value("${medivault.rabbitmq.queues.utilisateur-cree}")
    private String qUtilisateurCree;
    @Value("${medivault.rabbitmq.routing-keys.utilisateur-cree}")
    private String rkUtilisateurCree;

    @Value("${medivault.rabbitmq.queues.reinitialisation-mot-de-passe:notification.reinitialisation-mot-de-passe}")
    private String qResetMdp;
    @Value("${medivault.rabbitmq.routing-keys.reinitialisation-mot-de-passe:utilisateur.reinitialisation-mot-de-passe}")
    private String rkResetMdp;

    @Value("${medivault.rabbitmq.queues.ordonnance-creee}")
    private String qOrdonnanceCreee;
    @Value("${medivault.rabbitmq.routing-keys.ordonnance-creee}")
    private String rkOrdonnanceCreee;

    @Value("${medivault.rabbitmq.queues.analyse-affectee}")
    private String qAnalyseAffectee;
    @Value("${medivault.rabbitmq.routing-keys.analyse-affectee}")
    private String rkAnalyseAffectee;

    @Value("${medivault.rabbitmq.queues.resultat-disponible}")
    private String qResultatDisponible;
    @Value("${medivault.rabbitmq.routing-keys.resultat-disponible}")
    private String rkResultatDisponible;

    @Value("${medivault.rabbitmq.queues.pharmacie-sanction}")
    private String qPharmacieSanction;
    @Value("${medivault.rabbitmq.routing-keys.pharmacie-sanction}")
    private String rkPharmacieSanction;

    @Value("${medivault.rabbitmq.queues.quota-bientot-epuise}")
    private String qQuotaEpuise;
    @Value("${medivault.rabbitmq.routing-keys.quota-bientot-epuise}")
    private String rkQuotaEpuise;

    @Value("${medivault.rabbitmq.queues.quota-redistribue:notification.quota-redistribue}")
    private String qQuotaRedistribue;
    @Value("${medivault.rabbitmq.routing-keys.quota-redistribue:quota.redistribue}")
    private String rkQuotaRedistribue;

    @Value("${medivault.rabbitmq.queues.soin-realise}")
    private String qSoinRealise;
    @Value("${medivault.rabbitmq.routing-keys.soin-realise}")
    private String rkSoinRealise;

    @Value("${medivault.rabbitmq.queues.mesure-alerte}")
    private String qMesureAlerte;
    @Value("${medivault.rabbitmq.routing-keys.mesure-alerte}")
    private String rkMesureAlerte;

    @Value("${medivault.rabbitmq.queues.plan-suivi-cree:notification.plan-suivi-cree}")
    private String qPlanSuiviCree;
    @Value("${medivault.rabbitmq.routing-keys.plan-suivi-cree:plan.suivi.cree}")
    private String rkPlanSuiviCree;

    @Value("${medivault.rabbitmq.queues.infirmier-affecte:notification.infirmier-affecte}")
    private String qInfirmierAffecte;
    @Value("${medivault.rabbitmq.routing-keys.infirmier-affecte:visite.infirmier.affecte}")
    private String rkInfirmierAffecte;

    @Value("${medivault.rabbitmq.queues.ordonnance-annulee:notification.ordonnance-annulee}")
    private String qOrdonnanceAnnulee;
    @Value("${medivault.rabbitmq.routing-keys.ordonnance-annulee:ordonnance.annulee}")
    private String rkOrdonnanceAnnulee;
    @Value("${medivault.rabbitmq.queues.visite-demandee:notification.visite-demandee}")
    private String qVisiteDemandee;
    @Value("${medivault.rabbitmq.routing-keys.visite-demandee:visite.demandee}")
    private String rkVisiteDemandee;

    @Value("${medivault.rabbitmq.queues.rendezvous-confirme}")
    private String qRdvConfirme;
    @Value("${medivault.rabbitmq.routing-keys.rendezvous-confirme}")
    private String rkRdvConfirme;

    @Value("${medivault.rabbitmq.queues.rendezvous-annule}")
    private String qRdvAnnule;
    @Value("${medivault.rabbitmq.routing-keys.rendezvous-annule}")
    private String rkRdvAnnule;

    @Value("${medivault.rabbitmq.queues.waitlist-joined}")
    private String qWaitlistJoined;
    @Value("${medivault.rabbitmq.routing-keys.waitlist-joined}")
    private String rkWaitlistJoined;

    @Value("${medivault.rabbitmq.queues.waitlist-proposed}")
    private String qWaitlistProposed;
    @Value("${medivault.rabbitmq.routing-keys.waitlist-proposed}")
    private String rkWaitlistProposed;

    @Value("${medivault.rabbitmq.queues.waitlist-accepted}")
    private String qWaitlistAccepted;
    @Value("${medivault.rabbitmq.routing-keys.waitlist-accepted}")
    private String rkWaitlistAccepted;

    @Value("${medivault.rabbitmq.queues.waitlist-rejected}")
    private String qWaitlistRejected;
    @Value("${medivault.rabbitmq.routing-keys.waitlist-rejected}")
    private String rkWaitlistRejected;

    @Value("${medivault.rabbitmq.queues.waitlist-expired}")
    private String qWaitlistExpired;
    @Value("${medivault.rabbitmq.routing-keys.waitlist-expired}")
    private String rkWaitlistExpired;

    @Value("${medivault.rabbitmq.queues.indisponibilite-creee}")
    private String qIndispoCreee;
    @Value("${medivault.rabbitmq.routing-keys.indisponibilite-creee}")
    private String rkIndispoCreee;

    @Value("${medivault.rabbitmq.queues.indisponibilite-annulee}")
    private String qIndispoAnnulee;
    @Value("${medivault.rabbitmq.routing-keys.indisponibilite-annulee}")
    private String rkIndispoAnnulee;

    @Value("${medivault.rabbitmq.queues.rendezvous-a-reprogrammer}")
    private String qRdvAReprogrammer;
    @Value("${medivault.rabbitmq.routing-keys.rendezvous-a-reprogrammer}")
    private String rkRdvAReprogrammer;

    @Value("${medivault.rabbitmq.queues.rendezvous-reprogramme}")
    private String qRdvReprogramme;
    @Value("${medivault.rabbitmq.routing-keys.rendezvous-reprogramme}")
    private String rkRdvReprogramme;

    @Value("${medivault.rabbitmq.queues.rendezvous-reprogrammation-refusee}")
    private String qRdvReprogRefusee;
    @Value("${medivault.rabbitmq.routing-keys.rendezvous-reprogrammation-refusee}")
    private String rkRdvReprogRefusee;

    @Bean
    public TopicExchange medivaultExchange() {
        return new TopicExchange(exchange, true, false);
    }

    @Bean
    public DirectExchange notificationDlxExchange() {
        return new DirectExchange(dlxExchange, true, false);
    }

    @Bean
    public Queue notificationDlq() {
        return QueueBuilder.durable(dlqQueue).build();
    }

    @Bean
    public Binding notificationDlqBinding() {
        return BindingBuilder.bind(notificationDlq()).to(notificationDlxExchange()).with(dlqRoutingKey);
    }

    @Bean
    public Declarables notificationQueuesAndBindings(TopicExchange medivaultExchange) {
        Map<String, String> queueRouting = Map.ofEntries(
                Map.entry(qUtilisateurCree, rkUtilisateurCree),
                Map.entry(qResetMdp, rkResetMdp),
                Map.entry(qOrdonnanceCreee, rkOrdonnanceCreee),
                Map.entry(qOrdonnanceAnnulee, rkOrdonnanceAnnulee),
                Map.entry(qAnalyseAffectee, rkAnalyseAffectee),
                Map.entry(qResultatDisponible, rkResultatDisponible),
                Map.entry(qPharmacieSanction, rkPharmacieSanction),
                Map.entry(qQuotaEpuise, rkQuotaEpuise),
                Map.entry(qQuotaRedistribue, rkQuotaRedistribue),
                Map.entry(qSoinRealise, rkSoinRealise),
                Map.entry(qMesureAlerte, rkMesureAlerte),
                Map.entry(qPlanSuiviCree, rkPlanSuiviCree),
                Map.entry(qInfirmierAffecte, rkInfirmierAffecte),
                Map.entry(qVisiteDemandee, rkVisiteDemandee),
                Map.entry(qRdvConfirme, rkRdvConfirme),
                Map.entry(qRdvAnnule, rkRdvAnnule),
                Map.entry(qWaitlistJoined, rkWaitlistJoined),
                Map.entry(qWaitlistProposed, rkWaitlistProposed),
                Map.entry(qWaitlistAccepted, rkWaitlistAccepted),
                Map.entry(qWaitlistRejected, rkWaitlistRejected),
                Map.entry(qWaitlistExpired, rkWaitlistExpired),
                Map.entry(qIndispoCreee, rkIndispoCreee),
                Map.entry(qIndispoAnnulee, rkIndispoAnnulee),
                Map.entry(qRdvAReprogrammer, rkRdvAReprogrammer),
                Map.entry(qRdvReprogramme, rkRdvReprogramme),
                Map.entry(qRdvReprogRefusee, rkRdvReprogRefusee)
        );
        List<Declarable> declarables = new ArrayList<>();
        queueRouting.forEach((queueName, routingKey) -> {
            Queue queue = QueueBuilder.durable(queueName).build();
            Binding binding = BindingBuilder.bind(queue).to(medivaultExchange).with(routingKey);
            declarables.add(queue);
            declarables.add(binding);
        });
        return new Declarables(declarables);
    }

    @Bean
    public MessageRecoverer rabbitMessageRecoverer(RabbitTemplate rabbitTemplate) {
        return new RepublishMessageRecoverer(rabbitTemplate, dlxExchange, dlqRoutingKey);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        objectMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

        Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter(objectMapper);
        DefaultJackson2JavaTypeMapper typeMapper = new DefaultJackson2JavaTypeMapper();
        typeMapper.setTypePrecedence(DefaultJackson2JavaTypeMapper.TypePrecedence.INFERRED);
        typeMapper.setTrustedPackages("*");
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }
}
