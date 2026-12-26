package tn.esprit.medivault.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tn.esprit.medivault.notification.channel.ChannelResult;
import tn.esprit.medivault.notification.channel.WhatsAppChannelDispatcher;
import tn.esprit.medivault.notification.client.SoinClient;
import tn.esprit.medivault.notification.client.UserClient;
import tn.esprit.medivault.notification.dto.NotificationAttachment;
import tn.esprit.medivault.notification.dto.UtilisateurSummaryResponse;
import tn.esprit.medivault.notification.dto.VisiteSummaryResponse;
import tn.esprit.medivault.notification.dto.WhatsAppVisiteDispatchResponse;
import tn.esprit.medivault.notification.template.PhoneNumberUtils;

import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Service centralisé d'envoi manuel WhatsApp (bouton "WhatsApp" de l'espace pharmacien).
 * Tous les envois WhatsApp passent exclusivement par notification-service, jamais par wa.me
 * ni depuis soin-domicile-service.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class VisiteWhatsAppService {

    private static final DateTimeFormatter FORMAT_DATE_HEURE = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm");

    private final SoinClient soinClient;
    private final UserClient userClient;
    private final WhatsAppChannelDispatcher whatsAppDispatcher;

    public WhatsAppVisiteDispatchResponse envoyerPourVisite(Long visiteId) {
        VisiteSummaryResponse visite = soinClient.getVisite(visiteId);
        if (visite == null) {
            return new WhatsAppVisiteDispatchResponse(
                    visiteId, false, "NONE", null,
                    "Visite #" + visiteId + " introuvable ou soin-domicile-service indisponible.");
        }
        String numero = PhoneNumberUtils.normaliserChiffres(visite.infirmierTelephone());
        if (numero == null) {
            return new WhatsAppVisiteDispatchResponse(
                    visiteId, false, "NONE", null,
                    "Aucun infirmier avec un numéro de téléphone valide n'est affecté à cette visite.");
        }

        List<NotificationAttachment> attachments = chargerFichePdf(visiteId);
        String texte = construireMessageInfirmier(visite, !attachments.isEmpty());
        ChannelResult res = whatsAppDispatcher.envoyer(visite.infirmierTelephone(), texte, attachments);

        String messageRetour = res.succes()
                ? "Message WhatsApp envoyé via " + res.fournisseur() + " à " + PhoneNumberUtils.masquer(res.cible()) + "."
                : "Échec d'envoi WhatsApp (" + res.fournisseur() + ") : " + res.erreur();
        log.info("Envoi manuel WhatsApp visite #{} : succes={}, fournisseur={}", visiteId, res.succes(), res.fournisseur());
        return new WhatsAppVisiteDispatchResponse(
                visiteId, res.succes(), res.fournisseur(), res.cible(), messageRetour);
    }

    public List<NotificationAttachment> chargerFichePdf(Long visiteId) {
        if (visiteId == null) {
            return List.of();
        }
        try {
            byte[] pdf = soinClient.telechargerFichePdf(visiteId);
            if (pdf != null && pdf.length > 0) {
                return List.of(new NotificationAttachment(
                        "fiche-soin-" + visiteId + ".pdf", "application/pdf", pdf));
            }
        } catch (RuntimeException ex) {
            log.debug("Fiche PDF visite #{} indisponible : {}", visiteId, ex.getMessage());
        }
        return List.of();
    }

    private String construireMessageInfirmier(VisiteSummaryResponse v, boolean avecPdf) {
        String patient = nomUtilisateur(v.patientId());
        String pharmacie = nomEtablissement(v.pharmacieId());
        StringBuilder sb = new StringBuilder("*MediVault · Nouveau soin à domicile*\n")
                .append("Bonjour ").append(v.infirmierNom() != null ? v.infirmierNom() : "Infirmier(ère)").append(",\n")
                .append("Affectation confirmée (réf. #").append(v.id()).append(") :\n")
                .append("- Patient : ").append(patient).append('\n')
                .append("- Soin : ").append(v.typeSoin() != null ? v.typeSoin().replace('_', ' ').toLowerCase() : "soin à domicile").append('\n');
        if (v.date() != null) {
            sb.append("- Date : ").append(v.date().format(FORMAT_DATE_HEURE)).append('\n');
        }
        if (v.adresse() != null && !v.adresse().isBlank()) {
            sb.append("- Adresse : ").append(v.adresse().trim()).append('\n');
        }
        sb.append("- Pharmacie : ").append(pharmacie).append('\n');
        if (avecPdf) {
            sb.append("La fiche de soin PDF suit ce message.\n");
        }
        sb.append("Connectez-vous à MediVault pour consulter les détails médicaux nécessaires.");
        return sb.toString();
    }

    private String nomUtilisateur(String id) {
        if (id == null || id.isBlank()) {
            return "Patient";
        }
        try {
            UtilisateurSummaryResponse u = userClient.trouverParId(id);
            if (u != null && u.nomComplet() != null && !u.nomComplet().isBlank()) {
                return u.nomComplet();
            }
        } catch (RuntimeException ignored) {
        }
        return id;
    }

    private String nomEtablissement(String id) {
        if (id == null || id.isBlank()) {
            return "La pharmacie";
        }
        try {
            UtilisateurSummaryResponse u = userClient.trouverParId(id);
            if (u != null && u.nomEtablissement() != null && !u.nomEtablissement().isBlank()) {
                return u.nomEtablissement();
            }
        } catch (RuntimeException ignored) {
        }
        return "La pharmacie";
    }
}
