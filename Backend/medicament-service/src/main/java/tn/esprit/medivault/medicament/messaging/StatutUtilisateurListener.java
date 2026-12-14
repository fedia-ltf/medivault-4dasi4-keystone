package tn.esprit.medivault.medicament.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.medicament.events.UtilisateurStatutModifie;
import tn.esprit.medivault.medicament.services.SimulationService;

// CONSOMMER un événement (communication ASYNCHRONE) : user-service publie utilisateur.statut.modifie
// quand l'administrateur active ou désactive un compte. Pour une PHARMACIE désactivée, on prépare tout de suite
// une simulation « fermeture de la pharmacie » : l'administrateur la retrouve dans le simulateur et décide.
@Component
@RequiredArgsConstructor
@Slf4j
public class StatutUtilisateurListener {

    private final SimulationService simulations;

    @RabbitListener(queues = "${medivault.rabbitmq.queue.utilisateur-statut:medicament.utilisateur-statut}")
    public void surStatutModifie(UtilisateurStatutModifie evenement) {
        if (evenement == null || evenement.actif() || evenement.utilisateurId() == null
                || !"PHARMACIEN".equalsIgnoreCase(String.valueOf(evenement.role()))) {
            return;
        }
        try {
            simulations.proposerFermeture(evenement.utilisateurId(), evenement.nom());
        } catch (RuntimeException e) {
            // On ne renvoie pas le message en boucle : la proposition peut toujours être faite à la main
            log.warn("Pas de proposition automatique pour la pharmacie {} : {}", evenement.utilisateurId(), e.getMessage());
        }
    }
}
