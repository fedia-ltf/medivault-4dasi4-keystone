package tn.esprit.medivault.rendezvous.service;

import tn.esprit.medivault.rendezvous.dto.IndisponibiliteRequest;
import tn.esprit.medivault.rendezvous.dto.IndisponibiliteResponse;
import tn.esprit.medivault.rendezvous.dto.RendezVousResponse;

import java.time.LocalDateTime;
import java.util.List;

public interface IIndisponibiliteService {

    List<RendezVousResponse> apercuRendezVousImpactes(
            String professionnelId, LocalDateTime dateDebut, LocalDateTime dateFin, String actorId, String actorRole);

    IndisponibiliteResponse creerIndisponibilite(IndisponibiliteRequest request, String actorId, String actorRole);

    List<IndisponibiliteResponse> getIndisponibilitesProfessionnel(String professionnelId, String actorId, String actorRole);

    IndisponibiliteResponse modifierIndisponibilite(Long id, IndisponibiliteRequest request, String actorId, String actorRole);

    IndisponibiliteResponse annulerIndisponibilite(Long id, String actorId, String actorRole);

    List<RendezVousResponse> getRendezVousImpactes(Long indisponibiliteId, String actorId, String actorRole);

    int cloturerIndisponibilitesTerminees();
}
