package tn.esprit.medivault.rendezvous.service;

import tn.esprit.medivault.rendezvous.dto.CreneauRequest;
import tn.esprit.medivault.rendezvous.dto.CreneauResponse;
import tn.esprit.medivault.rendezvous.dto.RendezVousRequest;
import tn.esprit.medivault.rendezvous.dto.RendezVousResponse;

import java.time.LocalDate;
import java.util.List;

public interface IRendezvousService {

    List<CreneauResponse> genererCreneaux(String professionnelId);

    List<CreneauResponse> getCreneauxLibres(String professionnelId, LocalDate date);

    List<CreneauResponse> getTousCreneauxProfessionnel(String professionnelId);

    CreneauResponse getCreneauById(Long id);

    CreneauResponse creerCreneau(CreneauRequest request);

    CreneauResponse modifierCreneau(Long id, CreneauRequest request);

    void supprimerCreneau(Long id);

    RendezVousResponse prendreRendezVous(RendezVousRequest request);

    RendezVousResponse annulerRendezVous(Long id);

    RendezVousResponse getRendezVousById(Long id);

    List<RendezVousResponse> getAllRendezVous();

    List<RendezVousResponse> getRendezVousByPatient(String patientId);

    List<RendezVousResponse> getRendezVousByProfessionnel(String professionnelId);

    void supprimerRendezVous(Long id);

    void traiterConsultationAjoutee(Long consultationId, String patientId, String medecinId);

    /**
     * Rendez-vous au cours duquel la consultation a été faite (appel synchrone d'ordonnance-service
     * avant de créer une ordonnance rattachée à cette consultation). 404 s'il n'y en a aucun.
     */
    RendezVousResponse getRendezVousParConsultation(Long consultationId);

    /**
     * Dernier rendez-vous CONFIRME entre un patient et un professionnel (appel synchrone de dossier-service
     * avant d'ajouter une consultation). 404 s'il n'y en a aucun.
     */
    RendezVousResponse getDernierRendezVousConfirme(String patientId, String professionnelId);

    List<CreneauResponse> getCreneauxAlternatifs(Long rendezVousId);

    RendezVousResponse reprogrammerRendezVous(Long rendezVousId, Long nouveauCreneauId, String actorId, String actorRole);

    RendezVousResponse refuserReprogrammation(Long rendezVousId, String actorId, String actorRole);
}
