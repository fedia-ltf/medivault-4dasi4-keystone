package tn.esprit.medivault.soindomicile.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * soin-domicile publie SoinRealise (soin.realise -> dossier) et AlerteMesure (mesure.alerte -> notification),
 * et consomme MedicamentRetire (medicament.retire -> RG8 : les injections prévues de ce médicament sont annulées).
 * La file est à soin-domicile : elle ne reçoit que les messages medicament.retire.
 */
@Configuration
public class RabbitMQConfig {

    @Value("${medivault.rabbitmq.exchange}") private String exchange;
    @Value("${medivault.rabbitmq.queue.medicament-retire}") private String fileMedicamentRetire;
    @Value("${medivault.rabbitmq.routing-key.medicament-retire}") private String cleMedicamentRetire;

    @Bean
    public TopicExchange medivaultExchange() {
        return new TopicExchange(exchange, true, false);   // durable
    }

    /** File durable de soin-domicile pour MedicamentRetire. */
    @Bean
    public Queue medicamentRetireQueue() {
        return QueueBuilder.durable(fileMedicamentRetire).build();
    }

    @Bean
    public Binding medicamentRetireBinding(Queue medicamentRetireQueue, TopicExchange medivaultExchange) {
        return BindingBuilder.bind(medicamentRetireQueue).to(medivaultExchange).with(cleMedicamentRetire);
    }

    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);   // JSON, dates ISO (ObjectMapper de Spring)
    }
}
