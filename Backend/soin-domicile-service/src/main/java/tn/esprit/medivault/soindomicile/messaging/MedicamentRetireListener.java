package tn.esprit.medivault.soindomicile.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.soindomicile.dto.MedicamentRetireEvent;
import tn.esprit.medivault.soindomicile.services.IVisiteService;

/**
 * Communication asynchrone : soin-domicile CONSOMME MedicamentRetire (medicament-service).
 * RG8 : les injections prévues (DEMANDEE ou ACCEPTEE) avec ce médicament sont annulées.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class MedicamentRetireListener {

    private final IVisiteService visiteService;

    @RabbitListener(queues = "${medivault.rabbitmq.queue.medicament-retire}")
    public void onMedicamentRetire(MedicamentRetireEvent event) {
        log.info("MedicamentRetire reçu : {}", event);
        if (event == null || event.medicamentId() == null) {
            log.warn("MedicamentRetire ignoré : id du médicament absent");
            return;
        }
        String motif = event.motif() == null || event.motif().isBlank() ? "retrait du médicament" : event.motif();
        int annulees = visiteService.annulerInjections(event.medicamentId(), motif);
        log.info("RG8 : {} injection(s) annulée(s) pour le médicament {}", annulees, event.medicamentId());
    }
}
