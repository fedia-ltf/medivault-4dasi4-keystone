package tn.esprit.medivault.rendezvous.service;

import tn.esprit.medivault.rendezvous.dto.CreneauIndisponibleResponse;
import tn.esprit.medivault.rendezvous.dto.DemandeAttenteRequest;
import tn.esprit.medivault.rendezvous.dto.DemandeAttenteResponse;
import tn.esprit.medivault.rendezvous.dto.NotificationAttenteResponse;
import tn.esprit.medivault.rendezvous.dto.RendezVousResponse;

import java.time.LocalDate;
import java.util.List;

public interface IWaitlistService {

    DemandeAttenteResponse rejoindreWaitlist(DemandeAttenteRequest request);

    DemandeAttenteResponse modifierDemande(Long demandeId, DemandeAttenteRequest request, String actorId, String actorRole);

    DemandeAttenteResponse annulerDemande(Long demandeId, String actorId, String actorRole);

    List<DemandeAttenteResponse> getDemandesPatient(String patientId);

    List<DemandeAttenteResponse> getDemandesProfessionnel(String professionnelId);

    DemandeAttenteResponse getDemandeById(Long demandeId, String actorId, String actorRole);

    RendezVousResponse accepterProposition(Long demandeId, String actorId, String actorRole);

    DemandeAttenteResponse refuserProposition(Long demandeId, String actorId, String actorRole);

    /**
     * Recherche le premier patient FIFO compatible pour un créneau donné et lui envoie une proposition temporaire.
     */
    void rechercherEtProposerPourCreneau(Long creneauId);

    /**
     * Déclenche le matching pour tous les créneaux libres d'un professionnel (ex. après mise à jour de créneaux).
     */
    void rechercherPourProfessionnel(String professionnelId);

    /**
     * Nettoie une éventuelle réservation temporaire expirée sur un créneau donné avant une réservation classique.
     */
    void libererSiReservationExpiree(Long creneauId);

    /**
     * Traite les propositions expirées et réattribue les créneaux aux patients FIFO suivants.
     */
    int expirerPropositionsEchues();

    /**
     * Marque la demande d'attente liée à un rendez-vous comme TERMINEE lorsque la consultation est ajoutée.
     */
    void marquerDemandeTermineePourRendezVous(Long rendezVousId);

    List<NotificationAttenteResponse> getNotificationsPatient(String patientId);

    NotificationAttenteResponse marquerNotificationLue(Long notificationId, String patientId);

    /**
     * Retourne uniquement les tranches de 30 minutes indisponibles (occupées ou non ouvertes)
     * sur la période donnée, en excluant totalement les créneaux déjà libres.
     */
    List<CreneauIndisponibleResponse> getCreneauxIndisponibles(String professionnelId, LocalDate dateDebut, LocalDate dateFin);
}
