package tn.esprit.medivault.notification.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.medivault.notification.entity.PreferenceNotification;

import java.util.List;
import java.util.Optional;

public interface PreferenceNotificationRepository extends JpaRepository<PreferenceNotification, Long> {

    List<PreferenceNotification> findByUtilisateurIdOrderByTypeEvenementAsc(String utilisateurId);

    Optional<PreferenceNotification> findByUtilisateurIdAndTypeEvenement(String utilisateurId, String typeEvenement);
}
