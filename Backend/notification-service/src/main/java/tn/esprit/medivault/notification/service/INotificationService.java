package tn.esprit.medivault.notification.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import tn.esprit.medivault.notification.dto.CreerNotificationCommand;
import tn.esprit.medivault.notification.dto.LivraisonNotificationResponse;
import tn.esprit.medivault.notification.dto.NotificationResponse;
import tn.esprit.medivault.notification.dto.NotificationStatsResponse;
import tn.esprit.medivault.notification.enums.CanalNotification;
import tn.esprit.medivault.notification.enums.CategorieNotification;

import java.util.List;

public interface INotificationService {

    NotificationResponse creerEtDiffuser(CreerNotificationCommand command);

    List<NotificationResponse> listerPourDestinataire(
            String destinataireId,
            boolean estAdmin,
            boolean nonLuesSeulement,
            CategorieNotification categorie);

    Page<NotificationResponse> listerHistoriquePourDestinataire(
            String destinataireId,
            boolean estAdmin,
            boolean nonLuesSeulement,
            CategorieNotification categorie,
            Pageable pageable);

    NotificationStatsResponse getStatistiques(String destinataireId, boolean estAdmin);

    NotificationResponse trouverParId(Long id, String callerId, boolean estAdmin);

    NotificationResponse marquerLue(Long id, String callerId, boolean estAdmin);

    int marquerToutesLues(String destinataireId, boolean estAdmin);

    void supprimer(Long id, String callerId, boolean estAdmin);

    List<NotificationResponse> listerAdmin(
            String destinataireId,
            CategorieNotification categorie,
            String typeEvenement,
            Boolean lue);

    List<LivraisonNotificationResponse> listerLivraisons(Long notificationId, String callerId, boolean estAdmin);

    LivraisonNotificationResponse relancerLivraison(
            Long notificationId, CanalNotification canal, String callerId, boolean estAdmin);
}
