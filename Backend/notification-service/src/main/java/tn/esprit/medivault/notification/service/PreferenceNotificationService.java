package tn.esprit.medivault.notification.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.medivault.notification.config.NotificationChannelProperties;
import tn.esprit.medivault.notification.dto.PreferenceNotificationRequest;
import tn.esprit.medivault.notification.dto.PreferenceNotificationResponse;
import tn.esprit.medivault.notification.entity.PreferenceNotification;
import tn.esprit.medivault.notification.repository.PreferenceNotificationRepository;

import java.util.List;

@Service
@RequiredArgsConstructor
public class PreferenceNotificationService {

    private final PreferenceNotificationRepository preferenceRepository;
    private final NotificationChannelProperties properties;

    @Transactional(readOnly = true)
    public List<PreferenceNotificationResponse> listerPourUtilisateur(String utilisateurId) {
        List<PreferenceNotification> existantes = preferenceRepository
                .findByUtilisateurIdOrderByTypeEvenementAsc(utilisateurId);
        if (existantes.isEmpty()) {
            return List.of(new PreferenceNotificationResponse(
                    null,
                    utilisateurId,
                    PreferenceNotification.EVENEMENT_GLOBAL,
                    properties.isWebParDefaut(),
                    properties.isEmailParDefaut(),
                    properties.isWhatsappParDefaut(),
                    true,
                    null
            ));
        }
        return existantes.stream().map(PreferenceNotificationResponse::from).toList();
    }

    @Transactional
    public PreferenceNotificationResponse enregistrer(String utilisateurId, PreferenceNotificationRequest request) {
        String eventKey = request.typeEvenement().trim();
        PreferenceNotification pref = preferenceRepository
                .findByUtilisateurIdAndTypeEvenement(utilisateurId, eventKey)
                .orElseGet(() -> PreferenceNotification.builder()
                        .utilisateurId(utilisateurId)
                        .typeEvenement(eventKey)
                        .build());
        pref.setWebActif(request.webActif());
        pref.setEmailActif(request.emailActif());
        pref.setWhatsappActif(request.whatsappActif());
        if (request.consentementWhatsapp() != null) {
            pref.setConsentementWhatsapp(request.consentementWhatsapp());
        }
        return PreferenceNotificationResponse.from(preferenceRepository.save(pref));
    }
}
