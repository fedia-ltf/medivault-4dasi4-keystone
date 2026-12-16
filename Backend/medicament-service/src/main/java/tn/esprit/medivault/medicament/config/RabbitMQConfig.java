package tn.esprit.medivault.medicament.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Configuration de RabbitMQ.
//   PUBLIE  : vente.sensible.enregistree, pharmacie.sanction, quota.bientot.epuise, quota.redistribue, medicament.retire
//   CONSOMME : utilisateur.statut.modifie (user-service) dans sa propre file : une pharmacie désactivée
//              -> le simulateur de crise propose tout seul de redistribuer ses quotas.
@Configuration
public class RabbitMQConfig {

    @Value("${medivault.rabbitmq.exchange}")
    private String exchange;

    @Value("${medivault.rabbitmq.queue.utilisateur-statut:medicament.utilisateur-statut}")
    private String fileStatutUtilisateur;

    @Value("${medivault.rabbitmq.routing-key.utilisateur-statut-modifie:utilisateur.statut.modifie}")
    private String cleStatutUtilisateur;

    // Exchange commun à tous les microservices MediVault. Type "topic" : il distribue selon la clé de routage.
    // true = durable (survit à un redémarrage de RabbitMQ), false = pas supprimé automatiquement.
    @Bean
    public TopicExchange medivaultExchange() {
        return new TopicExchange(exchange, true, false);
    }

    // File durable de medicament-service pour les changements de statut des comptes
    @Bean
    public Queue fileStatutUtilisateur() {
        return QueueBuilder.durable(fileStatutUtilisateur).build();
    }

    @Bean
    public Binding liaisonStatutUtilisateur(Queue fileStatutUtilisateur, TopicExchange medivaultExchange) {
        return BindingBuilder.bind(fileStatutUtilisateur).to(medivaultExchange).with(cleStatutUtilisateur);
    }

    // Messages en JSON (lisible par tous les services, qui n'ont pas les mêmes classes Java).
    // INFERRED : à la réception, on lit le JSON dans le type du paramètre du listener (pas la classe de l'émetteur).
    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter(objectMapper);
        DefaultJackson2JavaTypeMapper typeMapper = new DefaultJackson2JavaTypeMapper();
        typeMapper.setTypePrecedence(Jackson2JavaTypeMapper.TypePrecedence.INFERRED);
        typeMapper.setTrustedPackages("*");
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }
}
