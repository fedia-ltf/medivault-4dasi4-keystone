package tn.esprit.medivault.notification.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tn.esprit.medivault.notification.channel.ChannelResult;
import tn.esprit.medivault.notification.channel.EmailChannelDispatcher;
import tn.esprit.medivault.notification.channel.WhatsAppChannelDispatcher;
import tn.esprit.medivault.notification.client.UserClient;
import tn.esprit.medivault.notification.dto.CreerNotificationCommand;
import tn.esprit.medivault.notification.dto.NotificationAttachment;
import tn.esprit.medivault.notification.dto.NotificationResponse;
import tn.esprit.medivault.notification.dto.UtilisateurSummaryResponse;
import tn.esprit.medivault.notification.entity.LivraisonNotification;
import tn.esprit.medivault.notification.entity.Notification;
import tn.esprit.medivault.notification.enums.CanalNotification;
import tn.esprit.medivault.notification.enums.StatutEnvoiEmail;
import tn.esprit.medivault.notification.enums.StatutLivraison;
import tn.esprit.medivault.notification.exception.NotificationNotFoundException;
import tn.esprit.medivault.notification.messaging.NotificationStreamService;
import tn.esprit.medivault.notification.repository.LivraisonNotificationRepository;
import tn.esprit.medivault.notification.repository.NotificationRepository;
import tn.esprit.medivault.notification.template.EmailTemplateRenderer;
import tn.esprit.medivault.notification.template.NotificationTemplateData;
import tn.esprit.medivault.notification.template.WhatsAppTemplateRenderer;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Orchestrateur indépendant multi-canal (WEB, EMAIL, WHATSAPP).
 * Chaque canal possède sa propre ligne dans livraisons_notification, son propre statut
 * (PENDING, SENT, FAILED, DISABLED, NON_APPLICABLE), sa clé d'idempotence et son compteur de retries.
 */
@Service
@Slf4j
public class MultiChannelDispatcher {

    private final NotificationRepository notificationRepository;
    private final LivraisonNotificationRepository livraisonRepository;
    private final NotificationStreamService notificationStreamService;
    private final EmailChannelDispatcher emailDispatcher;
    private final WhatsAppChannelDispatcher whatsAppDispatcher;
    private final EmailTemplateRenderer emailTemplateRenderer;
    private final WhatsAppTemplateRenderer whatsAppTemplateRenderer;
    private final UserClient userClient;
    private final TransactionTemplate requiresNewTx;
    private final int maxTentatives;
    private final long backoffInitialSecondes;
    private final long backoffMaxSecondes;

    public MultiChannelDispatcher(
            NotificationRepository notificationRepository,
            LivraisonNotificationRepository livraisonRepository,
            NotificationStreamService notificationStreamService,
            EmailChannelDispatcher emailDispatcher,
            WhatsAppChannelDispatcher whatsAppDispatcher,
            EmailTemplateRenderer emailTemplateRenderer,
            WhatsAppTemplateRenderer whatsAppTemplateRenderer,
            UserClient userClient,
            PlatformTransactionManager transactionManager,
            @Value("${medivault.retry.max-attempts:3}") int maxTentatives,
            @Value("${medivault.retry.initial-delay-seconds:60}") long backoffInitialSecondes,
            @Value("${medivault.retry.max-delay-seconds:900}") long backoffMaxSecondes) {
        this.notificationRepository = notificationRepository;
        this.livraisonRepository = livraisonRepository;
        this.notificationStreamService = notificationStreamService;
        this.emailDispatcher = emailDispatcher;
        this.whatsAppDispatcher = whatsAppDispatcher;
        this.emailTemplateRenderer = emailTemplateRenderer;
        this.whatsAppTemplateRenderer = whatsAppTemplateRenderer;
        this.userClient = userClient;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.maxTentatives = Math.max(1, maxTentatives);
        this.backoffInitialSecondes = Math.max(5, backoffInitialSecondes);
        this.backoffMaxSecondes = Math.max(this.backoffInitialSecondes, backoffMaxSecondes);
    }

    /**
     * Crée les enregistrements initiaux par canal dans la transaction courante.
     */
    @Transactional
    public void initialiserLivraisons(
            Notification notification,
            CreerNotificationCommand command,
            ChannelPolicyService.ResolutionCanaux canaux) {

        StatutLivraison webInit = statInitial(command.inclureWeb(), canaux.web(), false);
        boolean adminVirtuel = "ADMIN".equalsIgnoreCase(notification.getDestinataireId());
        StatutLivraison emailInit = statInitial(command.notifierParEmailSiConfigure(), canaux.email(), adminVirtuel);
        StatutLivraison waInit = statInitial(command.notifierParWhatsApp(), canaux.whatsapp(), adminVirtuel);

        notification.setStatutWeb(webInit);
        notification.setStatutEmailCanal(emailInit);
        notification.setStatutWhatsapp(waInit);
        notification.setStatutEmail(convertirLegacyEmail(emailInit, null));

        creerSiAbsent(notification, CanalNotification.WEB, notification.getDestinataireId(), webInit);
        creerSiAbsent(notification, CanalNotification.EMAIL, command.emailOverride(), emailInit);
        creerSiAbsent(notification, CanalNotification.WHATSAPP, command.telephoneOverride(), waInit);
    }

    /**
     * Exécute l'envoi sur chaque canal PENDING de manière strictement indépendante.
     * Un succès WEB ne modifie jamais le statut EMAIL ou WHATSAPP.
     */
    public void distribuerApresCommit(Long notificationId, CreerNotificationCommand command) {
        Notification notification = notificationRepository.findById(notificationId).orElse(null);
        if (notification == null) {
            return;
        }
        List<NotificationAttachment> attachments = command != null && command.piecesJointes() != null
                ? command.piecesJointes() : List.of();
        String emailOverride = command != null ? command.emailOverride() : null;
        String telOverride = command != null ? command.telephoneOverride() : null;

        // 1. Canal WEB (SSE temps réel)
        livraisonRepository.findByNotificationIdAndCanal(notificationId, CanalNotification.WEB)
                .filter(l -> l.getStatut() == StatutLivraison.PENDING)
                .ifPresent(l -> executerCanalWeb(notification, l));

        // 2. Canal EMAIL (API Brevo/Resend priorité -> SMTP/Mailpit fallback)
        livraisonRepository.findByNotificationIdAndCanal(notificationId, CanalNotification.EMAIL)
                .filter(l -> l.getStatut() == StatutLivraison.PENDING)
                .ifPresent(l -> executerCanalEmail(notification, l, emailOverride, attachments));

        // 3. Canal WHATSAPP (OpenWA priorité -> CallMeBot fallback)
        livraisonRepository.findByNotificationIdAndCanal(notificationId, CanalNotification.WHATSAPP)
                .filter(l -> l.getStatut() == StatutLivraison.PENDING)
                .ifPresent(l -> executerCanalWhatsApp(notification, l, telOverride, attachments));
    }

    /**
     * Relance un canal donné (utilisé par le scheduler de retry et par l'endpoint manuel).
     */
    public LivraisonNotification relancerLivraison(Long notificationId, CanalNotification canal) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new NotificationNotFoundException(notificationId));
        LivraisonNotification livraison = livraisonRepository.findByNotificationIdAndCanal(notificationId, canal)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Aucune livraison " + canal + " pour la notification " + notificationId));
        if (livraison.getStatut() == StatutLivraison.SENT) {
            return livraison;
        }
        if (livraison.getStatut() == StatutLivraison.DISABLED
                || livraison.getStatut() == StatutLivraison.NON_APPLICABLE) {
            return livraison;
        }
        return switch (canal) {
            case WEB -> executerCanalWeb(notification, livraison);
            case EMAIL -> executerCanalEmail(notification, livraison, livraison.getDestinataireCible(), List.of());
            case WHATSAPP -> executerCanalWhatsApp(notification, livraison, livraison.getDestinataireCible(), List.of());
        };
    }

    /**
     * Relance un enregistrement échoué dont l'échéance de retry est dépassée.
     */
    public void relancerPourScheduler(LivraisonNotification livraison) {
        Notification n = livraison.getNotification();
        if (n == null || livraison.getStatut() != StatutLivraison.FAILED) {
            return;
        }
        switch (livraison.getCanal()) {
            case WEB -> executerCanalWeb(n, livraison);
            case EMAIL -> executerCanalEmail(n, livraison, livraison.getDestinataireCible(), List.of());
            case WHATSAPP -> executerCanalWhatsApp(n, livraison, livraison.getDestinataireCible(), List.of());
        }
    }

    private LivraisonNotification executerCanalWeb(Notification notification, LivraisonNotification livraison) {
        LocalDateTime now = LocalDateTime.now();
        livraison.setTentatives(livraison.getTentatives() + 1);
        livraison.setDateDerniereTentative(now);
        livraison.setFournisseur("SSE");
        livraison.setDestinataireCible(notification.getDestinataireId());
        try {
            NotificationResponse payload = NotificationResponse.from(notification);
            notificationStreamService.diffuser(payload);
            livraison.setStatut(StatutLivraison.SENT);
            livraison.setDateEnvoi(now);
            livraison.setDerniereErreur(null);
            livraison.setProchaineTentative(null);
        } catch (RuntimeException ex) {
            log.warn("Échec diffusion SSE pour notification #{} : {}", notification.getId(), ex.getMessage());
            livraison.setStatut(StatutLivraison.FAILED);
            livraison.setDerniereErreur(ex.getMessage());
            livraison.setProchaineTentative(calculerProchaineTentative(livraison, true, now));
        }
        return sauvegarderEtSynchroniser(notification, livraison);
    }

    private LivraisonNotification executerCanalEmail(
            Notification notification,
            LivraisonNotification livraison,
            String emailOverride,
            List<NotificationAttachment> attachments) {

        LocalDateTime now = LocalDateTime.now();
        livraison.setTentatives(livraison.getTentatives() + 1);
        livraison.setDateDerniereTentative(now);

        UtilisateurSummaryResponse user = resoudreUtilisateur(notification.getDestinataireId());
        String email = nonVide(emailOverride, user != null ? user.email() : null);
        String nom = user != null ? user.nomComplet() : notification.getDestinataireId();

        ChannelResult result;
        if (email == null) {
            result = ChannelResult.echec("NONE", null, "Adresse e-mail introuvable pour " + notification.getDestinataireId(), false);
        } else {
            EmailTemplateRenderer.RenderedEmail rendered = emailTemplateRenderer.rendre(new NotificationTemplateData(
                    notification.getTypeEvenement(), nom, notification.getDestinataireRole(),
                    notification.getTitre(), notification.getMessage(),
                    notification.getReferenceType(), notification.getReferenceId()));
            result = emailDispatcher.envoyer(email, nom, rendered.sujet(), rendered.html(), rendered.texte(), attachments);
        }
        appliquerResultat(livraison, result, now);
        return sauvegarderEtSynchroniser(notification, livraison);
    }

    private LivraisonNotification executerCanalWhatsApp(
            Notification notification,
            LivraisonNotification livraison,
            String telOverride,
            List<NotificationAttachment> attachments) {

        LocalDateTime now = LocalDateTime.now();
        livraison.setTentatives(livraison.getTentatives() + 1);
        livraison.setDateDerniereTentative(now);

        UtilisateurSummaryResponse user = resoudreUtilisateur(notification.getDestinataireId());
        String telephone = nonVide(telOverride, user != null ? user.telephone() : null);
        String nom = user != null ? user.nomComplet() : notification.getDestinataireId();

        ChannelResult result;
        if (telephone == null) {
            result = ChannelResult.echec("NONE", null, "Numéro de téléphone introuvable pour " + notification.getDestinataireId(), false);
        } else {
            String message = whatsAppTemplateRenderer.rendre(new NotificationTemplateData(
                    notification.getTypeEvenement(), nom, notification.getDestinataireRole(),
                    notification.getTitre(), notification.getMessage(),
                    notification.getReferenceType(), notification.getReferenceId()));
            result = whatsAppDispatcher.envoyer(telephone, message, attachments);
        }
        appliquerResultat(livraison, result, now);
        return sauvegarderEtSynchroniser(notification, livraison);
    }

    private void appliquerResultat(LivraisonNotification livraison, ChannelResult result, LocalDateTime now) {
        ChannelResult safeResult = result != null
                ? result
                : ChannelResult.echec("NONE", livraison.getDestinataireCible(), "Réponse fournisseur vide", false);
        livraison.setFournisseur(safeResult.fournisseur());
        if (safeResult.cible() != null) {
            livraison.setDestinataireCible(safeResult.cible());
        }
        if (safeResult.succes()) {
            livraison.setStatut(StatutLivraison.SENT);
            livraison.setDateEnvoi(now);
            livraison.setDerniereErreur(null);
            livraison.setProchaineTentative(null);
        } else {
            livraison.setStatut(StatutLivraison.FAILED);
            livraison.setDerniereErreur(safeResult.erreur());
            livraison.setProchaineTentative(calculerProchaineTentative(livraison, safeResult.retentable(), now));
        }
    }

    private LivraisonNotification sauvegarderEtSynchroniser(Notification notification, LivraisonNotification livraison) {
        return requiresNewTx.execute(status -> {
            LivraisonNotification managed = livraisonRepository.findById(livraison.getId()).orElse(livraison);
            managed.setDestinataireCible(livraison.getDestinataireCible());
            managed.setStatut(livraison.getStatut());
            managed.setFournisseur(livraison.getFournisseur());
            managed.setTentatives(livraison.getTentatives());
            managed.setProchaineTentative(livraison.getProchaineTentative());
            managed.setDateDerniereTentative(livraison.getDateDerniereTentative());
            managed.setDateEnvoi(livraison.getDateEnvoi());
            managed.setDerniereErreur(livraison.getDerniereErreur());
            LivraisonNotification saved = livraisonRepository.saveAndFlush(managed);

            notificationRepository.findById(notification.getId()).ifPresent(fresh -> {
                switch (saved.getCanal()) {
                    case WEB -> fresh.setStatutWeb(saved.getStatut());
                    case EMAIL -> {
                        fresh.setStatutEmailCanal(saved.getStatut());
                        fresh.setStatutEmail(convertirLegacyEmail(saved.getStatut(), saved.getFournisseur()));
                    }
                    case WHATSAPP -> fresh.setStatutWhatsapp(saved.getStatut());
                }
                notificationRepository.saveAndFlush(fresh);
            });
            return saved;
        });
    }

    private LocalDateTime calculerProchaineTentative(LivraisonNotification l, boolean retentable, LocalDateTime now) {
        if (!retentable || l.getTentatives() >= l.getMaxTentatives()) {
            return null;
        }
        long factor = 1L << Math.min(Math.max(0, l.getTentatives() - 1), 10);
        long delay = Math.min(backoffInitialSecondes * factor, backoffMaxSecondes);
        return now.plusSeconds(delay);
    }

    private void creerSiAbsent(
            Notification notification, CanalNotification canal, String cible, StatutLivraison statutInitial) {
        String cle = notification.getCleDeduplication() + "::" + canal.name();
        if (livraisonRepository.existsByCleIdempotence(cle)) {
            return;
        }
        livraisonRepository.save(LivraisonNotification.builder()
                .notification(notification)
                .canal(canal)
                .destinataireCible(cible)
                .statut(statutInitial)
                .tentatives(0)
                .maxTentatives(maxTentatives)
                .cleIdempotence(cle)
                .dateCreation(LocalDateTime.now())
                .build());
    }

    private UtilisateurSummaryResponse resoudreUtilisateur(String userId) {
        if (userId == null || userId.isBlank() || "ADMIN".equalsIgnoreCase(userId)) {
            return null;
        }
        try {
            return userClient.trouverParId(userId);
        } catch (RuntimeException ex) {
            log.debug("Profil utilisateur {} indisponible : {}", userId, ex.getMessage());
            return null;
        }
    }

    private StatutLivraison statInitial(boolean demandeCommande, boolean actifPolitique, boolean adminVirtuel) {
        if (adminVirtuel) {
            return StatutLivraison.NON_APPLICABLE;
        }
        if (!demandeCommande || !actifPolitique) {
            return StatutLivraison.DISABLED;
        }
        return StatutLivraison.PENDING;
    }

    private StatutEnvoiEmail convertirLegacyEmail(StatutLivraison statut, String fournisseur) {
        return switch (statut) {
            case SENT -> StatutEnvoiEmail.ENVOYE;
            case FAILED -> "NONE".equals(fournisseur) ? StatutEnvoiEmail.NON_CONFIGURE : StatutEnvoiEmail.ECHEC;
            case PENDING -> emailDispatcher.isActif() ? StatutEnvoiEmail.NON_CONFIGURE : StatutEnvoiEmail.NON_CONFIGURE;
            case DISABLED, NON_APPLICABLE -> StatutEnvoiEmail.NON_APPLICABLE;
        };
    }

    private String nonVide(String prioritaire, String fallback) {
        if (prioritaire != null && !prioritaire.isBlank()) {
            return prioritaire.trim();
        }
        if (fallback != null && !fallback.isBlank()) {
            return fallback.trim();
        }
        return null;
    }
}
