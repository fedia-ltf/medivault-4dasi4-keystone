package tn.esprit.medivault.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tn.esprit.medivault.notification.dto.CreerNotificationCommand;
import tn.esprit.medivault.notification.dto.LivraisonNotificationResponse;
import tn.esprit.medivault.notification.dto.NotificationResponse;
import tn.esprit.medivault.notification.dto.NotificationStatsResponse;
import tn.esprit.medivault.notification.entity.Notification;
import tn.esprit.medivault.notification.enums.CanalNotification;
import tn.esprit.medivault.notification.enums.CategorieNotification;
import tn.esprit.medivault.notification.enums.PrioriteNotification;
import tn.esprit.medivault.notification.enums.StatutEnvoiEmail;
import tn.esprit.medivault.notification.enums.StatutLivraison;
import tn.esprit.medivault.notification.exception.NotificationNotFoundException;
import tn.esprit.medivault.notification.repository.LivraisonNotificationRepository;
import tn.esprit.medivault.notification.repository.NotificationRepository;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationServiceImpl implements INotificationService {

    private final NotificationRepository notificationRepository;
    private final LivraisonNotificationRepository livraisonRepository;
    private final ChannelPolicyService channelPolicyService;
    private final MultiChannelDispatcher multiChannelDispatcher;

    @Override
    @Transactional
    public NotificationResponse creerEtDiffuser(CreerNotificationCommand command) {
        String cleDeduplication = command.cleIdempotenceEvenement() + "::" + command.destinataireId();
        if (notificationRepository.existsByCleDeduplication(cleDeduplication)) {
            log.debug("Notification déjà présente pour la clé de déduplication {}", cleDeduplication);
            return null;
        }

        ChannelPolicyService.ResolutionCanaux canaux = channelPolicyService.resoudre(
                command.destinataireId(),
                command.typeEvenement(),
                command.inclureWeb(),
                command.notifierParEmailSiConfigure(),
                command.notifierParWhatsApp());

        Notification entity = Notification.builder()
                .destinataireId(command.destinataireId())
                .destinataireRole(command.destinataireRole())
                .categorie(command.categorie())
                .typeEvenement(command.typeEvenement())
                .serviceSource(command.serviceSource())
                .titre(tronquer(command.titre(), 180))
                .message(tronquer(command.message(), 1000))
                .priorite(command.priorite() != null ? command.priorite() : PrioriteNotification.NORMALE)
                .lue(false)
                .dateCreation(LocalDateTime.now())
                .referenceType(command.referenceType())
                .referenceId(command.referenceId())
                .eventId(command.eventId())
                .cleDeduplication(cleDeduplication)
                .statutEmail(StatutEnvoiEmail.NON_APPLICABLE)
                .statutWeb(StatutLivraison.PENDING)
                .statutEmailCanal(StatutLivraison.NON_APPLICABLE)
                .statutWhatsapp(StatutLivraison.NON_APPLICABLE)
                .build();

        Notification saved = notificationRepository.save(entity);
        multiChannelDispatcher.initialiserLivraisons(saved, command, canaux);
        saved = notificationRepository.save(saved);
        NotificationResponse response = NotificationResponse.from(saved);

        Long notificationId = saved.getId();
        apresCommit(() -> multiChannelDispatcher.distribuerApresCommit(notificationId, command));

        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationResponse> listerPourDestinataire(
            String destinataireId,
            boolean estAdmin,
            boolean nonLuesSeulement,
            CategorieNotification categorie) {
        return notificationRepository.findPourDestinataire(destinataireId, estAdmin, nonLuesSeulement, categorie)
                .stream()
                .map(NotificationResponse::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<NotificationResponse> listerHistoriquePourDestinataire(
            String destinataireId,
            boolean estAdmin,
            boolean nonLuesSeulement,
            CategorieNotification categorie,
            Pageable pageable) {
        return notificationRepository
                .findHistoriquePourDestinataire(destinataireId, estAdmin, nonLuesSeulement, categorie, pageable)
                .map(NotificationResponse::from);
    }

    @Override
    @Transactional(readOnly = true)
    public NotificationStatsResponse getStatistiques(String destinataireId, boolean estAdmin) {
        long total = notificationRepository.countTotalPourDestinataire(destinataireId, estAdmin);
        long nonLues = notificationRepository.countNonLuesPourDestinataire(destinataireId, estAdmin);
        long critiques = notificationRepository.countNonLuesParPrioritePourDestinataire(
                destinataireId, estAdmin, PrioriteNotification.CRITIQUE);
        return new NotificationStatsResponse(destinataireId, total, nonLues, critiques);
    }

    @Override
    @Transactional(readOnly = true)
    public NotificationResponse trouverParId(Long id, String callerId, boolean estAdmin) {
        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() -> new NotificationNotFoundException(id));
        verifierAccesNotification(notification, callerId, estAdmin);
        return NotificationResponse.from(notification);
    }

    @Override
    @Transactional
    public NotificationResponse marquerLue(Long id, String callerId, boolean estAdmin) {
        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() -> new NotificationNotFoundException(id));
        verifierAccesNotification(notification, callerId, estAdmin);
        if (!notification.isLue()) {
            notification.setLue(true);
            notification.setDateLecture(LocalDateTime.now());
            notification = notificationRepository.save(notification);
        }
        return NotificationResponse.from(notification);
    }

    @Override
    @Transactional
    public int marquerToutesLues(String destinataireId, boolean estAdmin) {
        return notificationRepository.marquerToutesLues(destinataireId, estAdmin, LocalDateTime.now());
    }

    @Override
    @Transactional
    public void supprimer(Long id, String callerId, boolean estAdmin) {
        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() -> new NotificationNotFoundException(id));
        verifierAccesNotification(notification, callerId, estAdmin);
        livraisonRepository.deleteByNotificationId(id);
        notificationRepository.delete(notification);
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationResponse> listerAdmin(
            String destinataireId,
            CategorieNotification categorie,
            String typeEvenement,
            Boolean lue) {
        return notificationRepository.findAdminAvecFiltres(destinataireId, categorie, typeEvenement, lue)
                .stream()
                .map(NotificationResponse::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<LivraisonNotificationResponse> listerLivraisons(Long notificationId, String callerId, boolean estAdmin) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new NotificationNotFoundException(notificationId));
        verifierAccesNotification(notification, callerId, estAdmin);
        return livraisonRepository.findByNotificationIdOrderByCanalAsc(notificationId)
                .stream()
                .map(LivraisonNotificationResponse::from)
                .toList();
    }

    @Override
    public LivraisonNotificationResponse relancerLivraison(
            Long notificationId, CanalNotification canal, String callerId, boolean estAdmin) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new NotificationNotFoundException(notificationId));
        verifierAccesNotification(notification, callerId, estAdmin);
        return LivraisonNotificationResponse.from(multiChannelDispatcher.relancerLivraison(notificationId, canal));
    }

    private void verifierAccesNotification(Notification notification, String callerId, boolean estAdmin) {
        if (estAdmin) {
            return;
        }
        if (callerId == null || callerId.isBlank()
                || !callerId.equalsIgnoreCase(notification.getDestinataireId())) {
            throw new AccessDeniedException("Accès refusé à une notification appartenant à un autre utilisateur.");
        }
    }

    private void apresCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private String tronquer(String valeur, int maxLen) {
        if (valeur == null) {
            return "";
        }
        return valeur.length() <= maxLen ? valeur : valeur.substring(0, maxLen - 3) + "...";
    }
}
