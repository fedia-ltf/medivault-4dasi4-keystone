package tn.esprit.medivault.notification.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.medivault.notification.client.OrdonnanceClient;
import tn.esprit.medivault.notification.client.SoinClient;
import tn.esprit.medivault.notification.client.UserClient;
import tn.esprit.medivault.notification.dto.CreerNotificationCommand;
import tn.esprit.medivault.notification.dto.NotificationAttachment;
import tn.esprit.medivault.notification.dto.UtilisateurSummaryResponse;
import tn.esprit.medivault.notification.enums.CategorieNotification;
import tn.esprit.medivault.notification.enums.PrioriteNotification;
import tn.esprit.medivault.notification.event.*;
import tn.esprit.medivault.notification.service.INotificationService;
import tn.esprit.medivault.notification.service.IdempotenceService;
import tn.esprit.medivault.notification.template.PhoneNumberUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/**
 * Processeur centralisé de tous les événements métier MediVault vers notifications persistantes + SSE/e-mail.
 * Chaque méthode est atomiquement idempotente (Savepoint JDBC sur evenements_consommes + persistance JPA dans la même TX).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationEventProcessor {

    private static final DateTimeFormatter FORMAT_DATE_HEURE = DateTimeFormatter.ofPattern("dd/MM/yyyy à HH:mm");
    private static final DateTimeFormatter FORMAT_JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FORMAT_HEURE = DateTimeFormatter.ofPattern("HH:mm");

    private final IdempotenceService idempotenceService;
    private final INotificationService notificationService;
    private final UserClient userClient;
    private final OrdonnanceClient ordonnanceClient;
    private final SoinClient soinClient;

    @Transactional
    public void traiterUtilisateurCree(UtilisateurCreeEvent e, String messageId) {
        if (e == null || blank(e.utilisateurId())) {
            return;
        }
        String cle = "UTILISATEUR_CREE:" + e.utilisateurId();
        String nom = ((e.prenom() != null ? e.prenom() : "") + " " + (e.nom() != null ? e.nom() : "")).trim();
        enregistrerSiNouveau(cle, "UtilisateurCree", List.of(
                new CreerNotificationCommand(
                        e.utilisateurId(),
                        nonBlankOr(e.role(), "PATIENT"),
                        CategorieNotification.COMPTE,
                        "UtilisateurCree",
                        "user-service",
                        "Bienvenue sur MediVault",
                        "Bonjour " + (nom.isBlank() ? e.utilisateurId() : nom)
                                + ", votre compte (" + nonBlankOr(e.role(), "UTILISATEUR") + ") est activé.",
                        PrioriteNotification.NORMALE,
                        "UTILISATEUR",
                        e.utilisateurId(),
                        null,
                        cle,
                        true
                )
        ));
    }

    @Transactional
    public void traiterOrdonnanceAnnulee(OrdonnanceAnnuleeEvent e, String messageId) {
        if (e == null || blank(e.patientId())) {
            return;
        }
        String cle = cleAvecFallback("ORDONNANCE_ANNULEE", e.ordonnanceId(), messageId,
                e.patientId() + ":" + e.code() + ":" + e.date());
        String motif = blank(e.motif()) ? "" : " Motif : " + e.motif().trim() + ".";
        enregistrerSiNouveau(cle, "OrdonnanceAnnulee", List.of(
                new CreerNotificationCommand(
                        e.patientId(),
                        "PATIENT",
                        CategorieNotification.ORDONNANCE,
                        "OrdonnanceAnnulee",
                        "ordonnance-service",
                        "Ordonnance annulée",
                        "Votre ordonnance " + nonBlankOr(e.code(), "#" + e.ordonnanceId())
                                + " a été annulée par " + nonBlankOr(e.medecinId(), "votre médecin")
                                + " : elle ne peut plus être délivrée en pharmacie." + motif,
                        PrioriteNotification.HAUTE,
                        "ORDONNANCE",
                        val(e.ordonnanceId()),
                        null,
                        cle,
                        true
                )
        ));
    }

    @Transactional
    public void traiterOrdonnanceCreee(OrdonnanceCreeeEvent e, String messageId) {
        if (e == null || blank(e.patientId())) {
            return;
        }
        String cle = cleAvecFallback("ORDONNANCE_CREEE", e.ordonnanceId(), messageId,
                e.patientId() + ":" + e.code() + ":" + e.dateEmission());
        List<NotificationAttachment> piecesJointes = chargerPdfOrdonnance(e.ordonnanceId(), e.code());
        enregistrerSiNouveau(cle, "OrdonnanceCreee", List.of(
                new CreerNotificationCommand(
                        e.patientId(),
                        "PATIENT",
                        CategorieNotification.ORDONNANCE,
                        "OrdonnanceCreee",
                        "ordonnance-service",
                        "Nouvelle ordonnance disponible",
                        "Votre ordonnance " + nonBlankOr(e.code(), "#" + e.ordonnanceId())
                                + " a été émise par " + nonBlankOr(e.medecinId(), "votre médecin") + ".",
                        PrioriteNotification.NORMALE,
                        "ORDONNANCE",
                        val(e.ordonnanceId()),
                        null,
                        cle,
                        true,
                        true,
                        true,
                        null,
                        null,
                        piecesJointes
                )
        ));
    }

    private List<NotificationAttachment> chargerPdfOrdonnance(Long ordonnanceId, String code) {
        if (ordonnanceId == null) {
            return List.of();
        }
        try {
            byte[] pdf = ordonnanceClient.telechargerPdf(ordonnanceId);
            if (pdf != null && pdf.length > 0) {
                String nom = "ordonnance-" + nonBlankOr(code, String.valueOf(ordonnanceId)) + ".pdf";
                return List.of(new NotificationAttachment(nom, "application/pdf", pdf));
            }
        } catch (RuntimeException ex) {
            log.warn("PDF ordonnance #{} indisponible pour pièce jointe : {}", ordonnanceId, ex.getMessage());
        }
        return List.of();
    }

    @Transactional
    public void traiterAnalyseAffectee(AnalyseAffecteeEvent e, String messageId) {
        if (e == null) {
            return;
        }
        String cle = cleAvecFallback("ANALYSE_AFFECTEE",
                e.analyseId() != null ? e.analyseId() + ":" + e.rendezVousId() : null,
                messageId, e.patientId() + ":" + e.laboratoireId() + ":" + e.date());
        List<CreerNotificationCommand> cibles = new java.util.ArrayList<>();
        if (!blank(e.laboratoireId())) {
            cibles.add(new CreerNotificationCommand(
                    e.laboratoireId(),
                    "LABORANTIN",
                    CategorieNotification.ANALYSE,
                    "AnalyseAffectee",
                    "analyse-service",
                    "Nouvelle analyse confiée",
                    "L'analyse " + nonBlankOr(e.typeAnalyse(), "#" + e.analyseId())
                            + " du patient " + nonBlankOr(e.patientId(), "-")
                            + " vous est confiée (RDV #" + val(e.rendezVousId()) + ").",
                    PrioriteNotification.HAUTE,
                    "ANALYSE",
                    val(e.analyseId()),
                    null,
                    cle,
                    false
            ));
        }
        if (!blank(e.medecinId())) {
            cibles.add(new CreerNotificationCommand(
                    e.medecinId(),
                    "MEDECIN",
                    CategorieNotification.ANALYSE,
                    "AnalyseAffectee",
                    "analyse-service",
                    "Analyse prise en charge par un laboratoire",
                    "L'analyse " + nonBlankOr(e.typeAnalyse(), "#" + e.analyseId())
                            + " pour " + nonBlankOr(e.patientId(), "le patient")
                            + " a été confiée au laboratoire " + nonBlankOr(e.laboratoireId(), "-") + ".",
                    PrioriteNotification.NORMALE,
                    "ANALYSE",
                    val(e.analyseId()),
                    null,
                    cle,
                    false
            ));
        }
        enregistrerSiNouveau(cle, "AnalyseAffectee", cibles);
    }

    @Transactional
    public void traiterResultatDisponible(ResultatDisponibleEvent e, String messageId) {
        if (e == null) {
            return;
        }
        String cle = cleAvecFallback("RESULTAT_DISPONIBLE",
                e.analyseId() != null ? e.analyseId() + ":" + val(e.date()) : null,
                messageId, e.patientId() + ":" + e.typeAnalyse() + ":" + val(e.date()));
        List<CreerNotificationCommand> cibles = new java.util.ArrayList<>();
        if (!blank(e.patientId())) {
            cibles.add(new CreerNotificationCommand(
                    e.patientId(),
                    "PATIENT",
                    CategorieNotification.ANALYSE,
                    "ResultatDisponible",
                    "analyse-service",
                    "Résultat d'analyse disponible",
                    "Le résultat de votre analyse « " + nonBlankOr(e.typeAnalyse(), "#" + e.analyseId())
                            + " » saisi par " + nonBlankOr(e.laboratoireId(), "le laboratoire") + " est disponible.",
                    PrioriteNotification.HAUTE,
                    "ANALYSE",
                    val(e.analyseId()),
                    null,
                    cle,
                    true
            ));
        }
        if (!blank(e.medecinId())) {
            cibles.add(new CreerNotificationCommand(
                    e.medecinId(),
                    "MEDECIN",
                    CategorieNotification.ANALYSE,
                    "ResultatDisponible",
                    "analyse-service",
                    "Résultat d'analyse patient disponible",
                    "Le résultat d'analyse (" + nonBlankOr(e.typeAnalyse(), "#" + e.analyseId())
                            + ") du patient " + nonBlankOr(e.patientId(), "-") + " est prêt.",
                    PrioriteNotification.NORMALE,
                    "ANALYSE",
                    val(e.analyseId()),
                    null,
                    cle,
                    false
            ));
        }
        enregistrerSiNouveau(cle, "ResultatDisponible", cibles);
    }

    @Transactional
    public void traiterSanctionPharmacie(SanctionPharmacieEvent e, String messageId) {
        if (e == null) {
            return;
        }
        String cle = cleAvecFallback("SANCTION_PHARMACIE", null, messageId,
                e.pharmacieId() + ":" + e.niveau() + ":" + val(e.date()));
        PrioriteNotification prio = "SUSPENSION".equalsIgnoreCase(e.niveau())
                ? PrioriteNotification.CRITIQUE
                : PrioriteNotification.HAUTE;
        List<CreerNotificationCommand> cibles = new java.util.ArrayList<>();
        if (!blank(e.pharmacieId())) {
            cibles.add(new CreerNotificationCommand(
                    e.pharmacieId(),
                    "PHARMACIEN",
                    CategorieNotification.MEDICAMENT,
                    "SanctionPharmacie",
                    "medicament-service",
                    "Sanction pharmacie : " + nonBlankOr(e.niveau(), "ALERTE"),
                    "Une mesure (" + nonBlankOr(e.niveau(), "ALERTE") + ") a été appliquée à votre officine. Motif : "
                            + nonBlankOr(e.motif(), "Non précisé") + ".",
                    prio,
                    "PHARMACIE",
                    e.pharmacieId(),
                    null,
                    cle,
                    true
            ));
        }
        cibles.add(new CreerNotificationCommand(
                "ADMIN",
                "ADMIN",
                CategorieNotification.MEDICAMENT,
                "SanctionPharmacie",
                "medicament-service",
                "Sanction appliquée à " + nonBlankOr(e.pharmacieId(), "une pharmacie"),
                "Niveau : " + nonBlankOr(e.niveau(), "-") + " — Motif : " + nonBlankOr(e.motif(), "-"),
                prio,
                "PHARMACIE",
                e.pharmacieId(),
                null,
                cle,
                false
        ));
        enregistrerSiNouveau(cle, "SanctionPharmacie", cibles);
    }

    @Transactional
    public void traiterQuotaBientotEpuise(QuotaBientotEpuiseEvent e, String messageId) {
        if (e == null) {
            return;
        }
        String cle = cleAvecFallback("QUOTA_EPUISE", null, messageId,
                e.pharmacieId() + ":" + e.medicamentId() + ":" + val(e.date()));
        String msg = "Le quota de « " + nonBlankOr(e.medicamentNom(), "#" + e.medicamentId())
                + " » est utilisé à " + e.pourcentageUtilise() + " % (reste : " + e.reste() + ").";
        List<CreerNotificationCommand> cibles = new java.util.ArrayList<>();
        if (!blank(e.pharmacieId())) {
            cibles.add(new CreerNotificationCommand(
                    e.pharmacieId(),
                    "PHARMACIEN",
                    CategorieNotification.MEDICAMENT,
                    "QuotaBientotEpuise",
                    "medicament-service",
                    "Quota médicament bientôt épuisé",
                    msg,
                    PrioriteNotification.HAUTE,
                    "MEDICAMENT",
                    val(e.medicamentId()),
                    null,
                    cle,
                    true
            ));
        }
        cibles.add(new CreerNotificationCommand(
                "ADMIN",
                "ADMIN",
                CategorieNotification.MEDICAMENT,
                "QuotaBientotEpuise",
                "medicament-service",
                "Alerte quota pharmacie " + nonBlankOr(e.pharmacieId(), "-"),
                msg,
                PrioriteNotification.HAUTE,
                "MEDICAMENT",
                val(e.medicamentId()),
                null,
                cle,
                false
        ));
        enregistrerSiNouveau(cle, "QuotaBientotEpuise", cibles);
    }

    /** Simulation de crise approuvée : le pharmacien est prévenu que son quota du mois a changé. */
    @Transactional
    public void traiterQuotaRedistribue(QuotaRedistribueEvent e, String messageId) {
        if (e == null || blank(e.pharmacieId())) {
            return;
        }
        String cle = cleAvecFallback("QUOTA_REDISTRIBUE", null, messageId,
                e.simulationId() + ":" + e.pharmacieId() + ":" + e.medicamentId());
        boolean hausse = e.nouveauQuota() > e.ancienQuota();
        String msg = "Votre quota de « " + nonBlankOr(e.medicamentNom(), "#" + e.medicamentId()) + " » ce mois-ci passe de "
                + e.ancienQuota() + " à " + e.nouveauQuota() + " boîte(s), après une redistribution décidée par l'administration ("
                + nonBlankOr(e.motif(), "simulation de crise") + ").";
        enregistrerSiNouveau(cle, "QuotaRedistribue", List.of(new CreerNotificationCommand(
                e.pharmacieId(),
                "PHARMACIEN",
                CategorieNotification.MEDICAMENT,
                "QuotaRedistribue",
                "medicament-service",
                hausse ? "Quota augmenté" : "Quota ajusté",
                msg,
                hausse ? PrioriteNotification.NORMALE : PrioriteNotification.HAUTE,
                "MEDICAMENT",
                val(e.medicamentId()),
                null,
                cle,
                true
        )));
    }

    @Transactional
    public void traiterSoinRealise(SoinRealiseEvent e, String messageId) {
        if (e == null || blank(e.patientId())) {
            return;
        }
        String cle = cleAvecFallback("SOIN_REALISE", e.visiteId() != null ? e.visiteId() + ":" + val(e.date()) : null,
                messageId, e.patientId() + ":" + e.typeSoin() + ":" + val(e.date()));
        enregistrerSiNouveau(cle, "SoinRealise", List.of(
                new CreerNotificationCommand(
                        e.patientId(),
                        "PATIENT",
                        CategorieNotification.SOIN_DOMICILE,
                        "SoinRealise",
                        "soin-domicile-service",
                        "Soin à domicile enregistré",
                        "Votre soin (« " + nonBlankOr(e.typeSoin(), "soin à domicile") + " ») réalisé par "
                                + nonBlankOr(e.infirmierNom(), "l'infirmier(ère)") + " a été consigné dans votre dossier.",
                        PrioriteNotification.NORMALE,
                        "VISITE",
                        val(e.visiteId()),
                        null,
                        cle,
                        false
                )
        ));
    }

    /** Un médecin a prescrit un suivi à domicile : le patient et la pharmacie choisie sont prévenus. */
    @Transactional
    public void traiterPlanSuiviCree(PlanSuiviCreeEvent e, String messageId) {
        if (e == null || blank(e.patientId())) {
            return;
        }
        String cle = cleAvecFallback("PLAN_SUIVI_CREE", e.planId(), messageId,
                e.patientId() + ":" + e.typeSoin() + ":" + e.dateDebut());
        String soin = libelleSoin(e.typeSoin());
        String rythme = libelleFrequence(e.frequence())
                + (e.heureVisite() != null ? " à " + e.heureVisite().format(FORMAT_HEURE) : "");
        String periode = "du " + formaterJour(e.dateDebut()) + " au " + formaterJour(e.dateFin());
        String pharmacie = nomPharmacie(e.pharmacieId());
        List<CreerNotificationCommand> cibles = new java.util.ArrayList<>();
        cibles.add(new CreerNotificationCommand(
                e.patientId(),
                "PATIENT",
                CategorieNotification.SOIN_DOMICILE,
                "PlanSuiviCree",
                "soin-domicile-service",
                "Nouveau suivi à domicile prescrit",
                "Votre médecin vous a prescrit un suivi à domicile : " + soin + ", " + rythme + ", " + periode
                        + " (" + e.nombreVisites() + " visite" + (e.nombreVisites() > 1 ? "s" : "") + "). "
                        + pharmacie + " confirmera chaque visite et vous enverra un(e) infirmier(ère)"
                        + (blank(e.adresse()) ? "." : " au " + e.adresse() + "."),
                PrioriteNotification.NORMALE,
                "PLAN_SUIVI",
                val(e.planId()),
                null,
                cle,
                true
        ));
        if (!blank(e.pharmacieId())) {
            cibles.add(new CreerNotificationCommand(
                    e.pharmacieId(),
                    "PHARMACIEN",
                    CategorieNotification.SOIN_DOMICILE,
                    "PlanSuiviCree",
                    "soin-domicile-service",
                    "Nouvelles visites à domicile à confirmer",
                    e.nombreVisites() + " visite" + (e.nombreVisites() > 1 ? "s" : "") + " (" + soin + ", " + rythme
                            + ", " + periode + ") attendent votre confirmation"
                            + (blank(e.adresse()) ? "." : " — " + e.adresse() + "."),
                    PrioriteNotification.HAUTE,
                    "PLAN_SUIVI",
                    val(e.planId()),
                    null,
                    cle,
                    false
            ));
        }
        enregistrerSiNouveau(cle, "PlanSuiviCree", cibles);
    }

    /** Un patient a demandé un soin à domicile : le pharmacien de la pharmacie choisie doit le confirmer. */
    @Transactional
    public void traiterVisiteDemandee(VisiteDemandeeEvent e, String messageId) {
        if (e == null || blank(e.pharmacieId())) {
            return;
        }
        String cle = cleAvecFallback("VISITE_DEMANDEE", e.visiteId(), messageId,
                e.patientId() + ":" + e.pharmacieId() + ":" + val(e.date()));
        String soin = libelleSoin(e.typeSoin())
                + (blank(e.dose()) ? "" : " (" + e.dose().trim() + ")");
        List<CreerNotificationCommand> cibles = new java.util.ArrayList<>();
        cibles.add(new CreerNotificationCommand(
                e.pharmacieId(),
                "PHARMACIEN",
                CategorieNotification.SOIN_DOMICILE,
                "VisiteDemandee",
                "soin-domicile-service",
                "Nouvelle demande de soin à domicile",
                nomPatient(e.patientId()) + " demande une " + soin + " le " + formaterDate(e.date())
                        + (blank(e.adresse()) ? "" : " — " + e.adresse().trim())
                        + ". Affectez un(e) infirmier(ère) pour confirmer la visite.",
                PrioriteNotification.HAUTE,
                "VISITE",
                val(e.visiteId()),
                null,
                cle,
                false
        ));
        enregistrerSiNouveau(cle, "VisiteDemandee", cibles);
    }

    /** Le pharmacien a confirmé la visite et affecté un infirmier : le patient (et le médecin du suivi) sont prévenus. */
    @Transactional
    public void traiterInfirmierAffecte(InfirmierAffecteEvent e, String messageId) {
        if (e == null || blank(e.patientId())) {
            return;
        }
        String cle = cleAvecFallback("INFIRMIER_AFFECTE", e.visiteId(), messageId,
                e.patientId() + ":" + e.infirmierNom() + ":" + val(e.date()));
        String soin = libelleSoin(e.typeSoin());
        String quand = formaterDate(e.date());
        String infirmier = nonBlankOr(e.infirmierNom(), "Un(e) infirmier(ère)");
        String pharmacie = nomPharmacie(e.pharmacieId());
        List<CreerNotificationCommand> cibles = new java.util.ArrayList<>();
        cibles.add(new CreerNotificationCommand(
                e.patientId(),
                "PATIENT",
                CategorieNotification.SOIN_DOMICILE,
                "InfirmierAffecte",
                "soin-domicile-service",
                "Soin à domicile confirmé",
                pharmacie + " a confirmé votre " + soin + " du " + quand + " : " + infirmier
                        + (blank(e.infirmierTelephone()) ? "" : " (" + e.infirmierTelephone().trim() + ")")
                        + " viendra" + (blank(e.adresse()) ? "." : " au " + e.adresse().trim() + "."),
                PrioriteNotification.HAUTE,
                "VISITE",
                val(e.visiteId()),
                null,
                cle,
                true
        ));
        if (!blank(e.medecinId())) {
            cibles.add(new CreerNotificationCommand(
                    e.medecinId(),
                    "MEDECIN",
                    CategorieNotification.SOIN_DOMICILE,
                    "InfirmierAffecte",
                    "soin-domicile-service",
                    "Visite de suivi confirmée",
                    pharmacie + " a affecté " + infirmier + " à la visite (" + soin + ") du " + quand
                            + " pour " + nomPatient(e.patientId()) + ".",
                    PrioriteNotification.NORMALE,
                    "VISITE",
                    val(e.visiteId()),
                    null,
                    cle,
                    false
            ));
        }
        String telInfirmier = PhoneNumberUtils.normaliserChiffres(e.infirmierTelephone());
        if (telInfirmier != null) {
            List<NotificationAttachment> fichePdf = chargerFicheSoin(e.visiteId());
            String msgInfirmier = "Affectation confirmée (" + pharmacie + ") : " + soin + " le " + quand
                    + (blank(e.adresse()) ? "." : " — " + e.adresse().trim() + ".")
                    + " Patient : " + nomPatient(e.patientId()) + ".";
            cibles.add(new CreerNotificationCommand(
                    "infirmier:" + telInfirmier,
                    "INFIRMIER",
                    CategorieNotification.SOIN_DOMICILE,
                    "InfirmierAffecte",
                    "soin-domicile-service",
                    "Nouveau soin à domicile affecté",
                    msgInfirmier,
                    PrioriteNotification.HAUTE,
                    "VISITE",
                    val(e.visiteId()),
                    null,
                    cle,
                    false,
                    true,
                    false,
                    null,
                    e.infirmierTelephone(),
                    fichePdf
            ));
        }
        enregistrerSiNouveau(cle, "InfirmierAffecte", cibles);
    }

    private List<NotificationAttachment> chargerFicheSoin(Long visiteId) {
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

    private String nomPatient(String patientId) {
        try {
            UtilisateurSummaryResponse p = userClient.trouverParId(patientId);
            if (p != null) {
                String nom = (nonBlankOr(p.prenom(), "") + " " + nonBlankOr(p.nom(), "")).trim();
                if (!nom.isEmpty()) {
                    return nom;
                }
            }
        } catch (RuntimeException ex) {
            log.debug("Nom du patient {} introuvable : {}", patientId, ex.getMessage());
        }
        return "le patient " + patientId;
    }

    private String nomPharmacie(String pharmacieId) {
        if (blank(pharmacieId)) {
            return "La pharmacie";
        }
        try {
            UtilisateurSummaryResponse p = userClient.trouverParId(pharmacieId);
            if (p != null && !blank(p.nomEtablissement())) {
                return p.nomEtablissement();
            }
        } catch (RuntimeException ex) {
            log.debug("Nom de la pharmacie {} introuvable : {}", pharmacieId, ex.getMessage());
        }
        return "La pharmacie";
    }

    private static String libelleSoin(String typeSoin) {
        if (typeSoin == null) {
            return "soin à domicile";
        }
        return switch (typeSoin) {
            case "INJECTION" -> "injection";
            case "MESURE_TENSION" -> "mesure de tension";
            case "GLYCEMIE" -> "glycémie";
            case "PRISE_DE_SANG" -> "prise de sang";
            default -> typeSoin.toLowerCase().replace('_', ' ');
        };
    }

    private static String libelleFrequence(String frequence) {
        if (frequence == null) {
            return "selon le planning";
        }
        return switch (frequence) {
            case "QUOTIDIENNE" -> "chaque jour";
            case "HEBDOMADAIRE" -> "chaque semaine";
            case "MENSUELLE" -> "chaque mois";
            default -> frequence.toLowerCase();
        };
    }

    private String formaterJour(java.time.LocalDate jour) {
        return jour != null ? jour.format(FORMAT_JOUR) : "-";
    }

    @Transactional
    public void traiterAlerteMesure(AlerteMesureEvent e, String messageId) {
        if (e == null) {
            return;
        }
        String cle = cleAvecFallback("ALERTE_MESURE", e.visiteId() != null ? e.visiteId() + ":" + val(e.date()) : null,
                messageId, e.patientId() + ":" + e.medecinId() + ":" + val(e.date()));
        String detail = "Mesures critiques détectées pour le patient " + nonBlankOr(e.patientId(), "-")
                + " (tension=" + nonBlankOr(e.tension(), "-")
                + ", glycémie=" + (e.glycemie() != null ? e.glycemie() : "-")
                + ", seuil=" + nonBlankOr(e.seuilAlerte(), "-") + ").";
        List<CreerNotificationCommand> cibles = new java.util.ArrayList<>();
        if (!blank(e.medecinId())) {
            cibles.add(new CreerNotificationCommand(
                    e.medecinId(),
                    "MEDECIN",
                    CategorieNotification.SOIN_DOMICILE,
                    "AlerteMesure",
                    "soin-domicile-service",
                    "Alerte clinique — Mesure hors seuil",
                    detail,
                    PrioriteNotification.CRITIQUE,
                    "VISITE",
                    val(e.visiteId()),
                    null,
                    cle,
                    true
            ));
        }
        if (!blank(e.patientId())) {
            cibles.add(new CreerNotificationCommand(
                    e.patientId(),
                    "PATIENT",
                    CategorieNotification.SOIN_DOMICILE,
                    "AlerteMesure",
                    "soin-domicile-service",
                    "Suivi de vos constantes de soin",
                    "Une mesure nécessitant l'avis de votre médecin a été relevée lors de votre visite (#"
                            + val(e.visiteId()) + ").",
                    PrioriteNotification.HAUTE,
                    "VISITE",
                    val(e.visiteId()),
                    null,
                    cle,
                    false
            ));
        }
        enregistrerSiNouveau(cle, "AlerteMesure", cibles);
    }

    @Transactional
    public void traiterRendezVousConfirme(RendezVousConfirmeEvent e, String messageId) {
        if (e == null) {
            return;
        }
        String cle = cleDepuisMessageOuFallback("RENDEZVOUS_CONFIRME", messageId, e.rendezVousId(),
                e.patientId() + ":" + e.professionnelId() + ":" + val(e.date()));
        String eventId = !blank(messageId) ? messageId.trim() : null;
        String dateTxt = formaterDate(e.date());
        List<CreerNotificationCommand> cibles = new java.util.ArrayList<>();
        if (!blank(e.patientId())) {
            cibles.add(new CreerNotificationCommand(
                    e.patientId(),
                    "PATIENT",
                    CategorieNotification.RENDEZVOUS,
                    "RendezVousConfirme",
                    "rendezvous-service",
                    "Rendez-vous confirmé",
                    "Votre rendez-vous #" + val(e.rendezVousId()) + " avec "
                            + nonBlankOr(e.professionnelId(), "le professionnel")
                            + " est confirmé pour le " + dateTxt + ".",
                    PrioriteNotification.NORMALE,
                    "RENDEZVOUS",
                    val(e.rendezVousId()),
                    eventId,
                    cle,
                    true
            ));
        }
        if (!blank(e.professionnelId())) {
            cibles.add(new CreerNotificationCommand(
                    e.professionnelId(),
                    roleDepuisTypeProfessionnel(e.typeProfessionnel()),
                    CategorieNotification.RENDEZVOUS,
                    "RendezVousConfirme",
                    "rendezvous-service",
                    "Nouveau rendez-vous confirmé",
                    "Le patient " + nonBlankOr(e.patientId(), "-")
                            + " a confirmé le rendez-vous #" + val(e.rendezVousId()) + " le " + dateTxt + ".",
                    PrioriteNotification.NORMALE,
                    "RENDEZVOUS",
                    val(e.rendezVousId()),
                    eventId,
                    cle,
                    false
            ));
        }
        enregistrerSiNouveau(cle, "RendezVousConfirme", cibles);
    }

    @Transactional
    public void traiterRendezVousAnnule(RendezVousAnnuleEvent e, String messageId) {
        if (e == null) {
            return;
        }
        String cle = cleDepuisMessageOuFallback("RENDEZVOUS_ANNULE", messageId, e.rendezVousId(),
                e.patientId() + ":" + e.professionnelId());
        String eventId = !blank(messageId) ? messageId.trim() : null;
        List<CreerNotificationCommand> cibles = new java.util.ArrayList<>();
        if (!blank(e.patientId())) {
            cibles.add(new CreerNotificationCommand(
                    e.patientId(),
                    "PATIENT",
                    CategorieNotification.RENDEZVOUS,
                    "RendezVousAnnule",
                    "rendezvous-service",
                    "Rendez-vous annulé",
                    "Votre rendez-vous #" + val(e.rendezVousId()) + " avec "
                            + nonBlankOr(e.professionnelId(), "le professionnel") + " a été annulé.",
                    PrioriteNotification.NORMALE,
                    "RENDEZVOUS",
                    val(e.rendezVousId()),
                    eventId,
                    cle,
                    true
            ));
        }
        if (!blank(e.professionnelId())) {
            cibles.add(new CreerNotificationCommand(
                    e.professionnelId(),
                    roleDepuisTypeProfessionnel(e.typeProfessionnel()),
                    CategorieNotification.RENDEZVOUS,
                    "RendezVousAnnule",
                    "rendezvous-service",
                    "Rendez-vous annulé par le patient",
                    "Le rendez-vous #" + val(e.rendezVousId()) + " du patient "
                            + nonBlankOr(e.patientId(), "-") + " a été annulé.",
                    PrioriteNotification.NORMALE,
                    "RENDEZVOUS",
                    val(e.rendezVousId()),
                    eventId,
                    cle,
                    false
            ));
        }
        enregistrerSiNouveau(cle, "RendezVousAnnule", cibles);
    }

    @Transactional
    public void traiterWaitlistJoined(WaitlistJoinedEvent e, String messageId) {
        if (e == null || blank(e.patientId())) {
            return;
        }
        String cle = cleDepuisUuid("WAITLIST_JOINED", e.eventId(), e.demandeAttenteId(), messageId, e.patientId());
        enregistrerSiNouveau(cle, "WaitlistJoined", List.of(
                new CreerNotificationCommand(
                        e.patientId(),
                        "PATIENT",
                        CategorieNotification.WAITLIST,
                        "WaitlistJoined",
                        "rendezvous-service",
                        "Inscription en liste d'attente",
                        "Votre demande #" + val(e.demandeAttenteId()) + " auprès de "
                                + nonBlankOr(e.professionnelId(), "le professionnel")
                                + " est active du " + val(e.dateDebutSouhaitee()) + " au " + val(e.dateFinSouhaitee()) + ".",
                        PrioriteNotification.NORMALE,
                        "DEMANDE_ATTENTE",
                        val(e.demandeAttenteId()),
                        uuidStr(e.eventId()),
                        cle,
                        false
                )
        ));
    }

    @Transactional
    public void traiterWaitlistProposed(WaitlistSlotProposedEvent e, String messageId) {
        if (e == null || blank(e.patientId())) {
            return;
        }
        String cle = cleDepuisUuid("WAITLIST_PROPOSED", e.eventId(), e.propositionId(), messageId, e.patientId());
        String msg = !blank(e.message()) ? e.message()
                : "Un créneau est disponible avec " + nonBlankOr(e.professionnelId(), "le professionnel")
                + " le " + formaterDate(e.dateDebutCreneau()) + ". Expire le " + formaterDate(e.dateExpiration()) + ".";
        enregistrerSiNouveau(cle, "WaitlistSlotProposed", List.of(
                new CreerNotificationCommand(
                        e.patientId(),
                        "PATIENT",
                        CategorieNotification.WAITLIST,
                        "WaitlistSlotProposed",
                        "rendezvous-service",
                        "Créneau libre trouvé — Liste d'attente",
                        msg,
                        PrioriteNotification.HAUTE,
                        "PROPOSITION_ATTENTE",
                        val(e.propositionId()),
                        uuidStr(e.eventId()),
                        cle,
                        true
                )
        ));
    }

    @Transactional
    public void traiterWaitlistAccepted(WaitlistSlotAcceptedEvent e, String messageId) {
        if (e == null) {
            return;
        }
        String cle = cleDepuisUuid("WAITLIST_ACCEPTED", e.eventId(), e.propositionId(), messageId, e.patientId());
        List<CreerNotificationCommand> cibles = new java.util.ArrayList<>();
        if (!blank(e.patientId())) {
            cibles.add(new CreerNotificationCommand(
                    e.patientId(),
                    "PATIENT",
                    CategorieNotification.WAITLIST,
                    "WaitlistSlotAccepted",
                    "rendezvous-service",
                    "Proposition acceptée — RDV confirmé",
                    "Vous avez accepté le créneau du " + formaterDate(e.dateDebutCreneau())
                            + " avec " + nonBlankOr(e.professionnelId(), "le professionnel")
                            + " (RDV #" + val(e.rendezVousId()) + ").",
                    PrioriteNotification.NORMALE,
                    "RENDEZVOUS",
                    val(e.rendezVousId()),
                    uuidStr(e.eventId()),
                    cle,
                    false
            ));
        }
        if (!blank(e.professionnelId())) {
            cibles.add(new CreerNotificationCommand(
                    e.professionnelId(),
                    "MEDECIN",
                    CategorieNotification.WAITLIST,
                    "WaitlistSlotAccepted",
                    "rendezvous-service",
                    "Créneau pourvu via Smart Waitlist",
                    "Le patient " + nonBlankOr(e.patientId(), "-")
                            + " a accepté le créneau libéré du " + formaterDate(e.dateDebutCreneau()) + ".",
                    PrioriteNotification.NORMALE,
                    "RENDEZVOUS",
                    val(e.rendezVousId()),
                    uuidStr(e.eventId()),
                    cle,
                    false
            ));
        }
        enregistrerSiNouveau(cle, "WaitlistSlotAccepted", cibles);
    }

    @Transactional
    public void traiterWaitlistRejected(WaitlistSlotRejectedEvent e, String messageId) {
        if (e == null || blank(e.patientId())) {
            return;
        }
        String cle = cleDepuisUuid("WAITLIST_REJECTED", e.eventId(), e.propositionId(), messageId, e.patientId());
        enregistrerSiNouveau(cle, "WaitlistSlotRejected", List.of(
                new CreerNotificationCommand(
                        e.patientId(),
                        "PATIENT",
                        CategorieNotification.WAITLIST,
                        "WaitlistSlotRejected",
                        "rendezvous-service",
                        "Proposition refusée — Demande maintenue",
                        "Vous avez décliné la proposition #" + val(e.propositionId())
                                + ". Votre demande reste active en liste d'attente.",
                        PrioriteNotification.NORMALE,
                        "DEMANDE_ATTENTE",
                        val(e.demandeAttenteId()),
                        uuidStr(e.eventId()),
                        cle,
                        false
                )
        ));
    }

    @Transactional
    public void traiterWaitlistExpired(WaitlistSlotExpiredEvent e, String messageId) {
        if (e == null || blank(e.patientId())) {
            return;
        }
        String cle = cleDepuisUuid("WAITLIST_EXPIRED", e.eventId(), e.propositionId(), messageId, e.patientId());
        enregistrerSiNouveau(cle, "WaitlistSlotExpired", List.of(
                new CreerNotificationCommand(
                        e.patientId(),
                        "PATIENT",
                        CategorieNotification.WAITLIST,
                        "WaitlistSlotExpired",
                        "rendezvous-service",
                        "Proposition de créneau expirée",
                        "Le délai de réponse pour le créneau proposé le " + formaterDate(e.dateExpiration())
                                + " est expiré. Vous restez prioritaire dès qu'un autre créneau se libère.",
                        PrioriteNotification.NORMALE,
                        "DEMANDE_ATTENTE",
                        val(e.demandeAttenteId()),
                        uuidStr(e.eventId()),
                        cle,
                        true
                )
        ));
    }

    @Transactional
    public void traiterIndisponibiliteCreee(IndisponibiliteCreeeEvent e, String messageId) {
        if (e == null || blank(e.professionnelId())) {
            return;
        }
        String cle = cleDepuisUuid("INDISPONIBILITE_CREEE", e.eventId(), e.indisponibiliteId(), messageId, e.professionnelId());
        enregistrerSiNouveau(cle, "IndisponibiliteCreee", List.of(
                new CreerNotificationCommand(
                        e.professionnelId(),
                        roleDepuisTypeProfessionnel(e.typeProfessionnel()),
                        CategorieNotification.DISPONIBILITE,
                        "IndisponibiliteCreee",
                        "rendezvous-service",
                        "Période d'indisponibilité enregistrée",
                        "Indisponibilité (" + nonBlankOr(e.motif(), "-") + ") du " + formaterDate(e.dateDebut())
                                + " au " + formaterDate(e.dateFin()) + " : " + e.nombreCreneauxBloques()
                                + " créneau(x) bloqué(s), " + e.nombreRendezVousImpactes() + " RDV impacté(s).",
                        PrioriteNotification.NORMALE,
                        "INDISPONIBILITE",
                        val(e.indisponibiliteId()),
                        uuidStr(e.eventId()),
                        cle,
                        false
                )
        ));
    }

    @Transactional
    public void traiterIndisponibiliteAnnulee(IndisponibiliteAnnuleeEvent e, String messageId) {
        if (e == null || blank(e.professionnelId())) {
            return;
        }
        String cle = cleDepuisUuid("INDISPONIBILITE_ANNULEE", e.eventId(), e.indisponibiliteId(), messageId, e.professionnelId());
        enregistrerSiNouveau(cle, "IndisponibiliteAnnulee", List.of(
                new CreerNotificationCommand(
                        e.professionnelId(),
                        "MEDECIN",
                        CategorieNotification.DISPONIBILITE,
                        "IndisponibiliteAnnulee",
                        "rendezvous-service",
                        "Indisponibilité annulée — Créneaux libérés",
                        "Votre indisponibilité #" + val(e.indisponibiliteId()) + " (du " + formaterDate(e.dateDebut())
                                + " au " + formaterDate(e.dateFin()) + ") a été annulée : "
                                + e.nombreCreneauxDebloques() + " créneau(x) débloqué(s).",
                        PrioriteNotification.NORMALE,
                        "INDISPONIBILITE",
                        val(e.indisponibiliteId()),
                        uuidStr(e.eventId()),
                        cle,
                        false
                )
        ));
    }

    @Transactional
    public void traiterRendezVousAReprogrammer(RendezVousAReprogrammerEvent e, String messageId) {
        if (e == null || blank(e.patientId())) {
            return;
        }
        String cle = cleDepuisUuid("RENDEZVOUS_A_REPROGRAMMER", e.eventId(), e.rendezVousId(), messageId, e.patientId());
        String msg = !blank(e.message()) ? e.message()
                : "Votre rendez-vous #" + val(e.rendezVousId()) + " prévu le " + formaterDate(e.dateDebutInitiale())
                + " avec " + nonBlankOr(e.professionnelId(), "le professionnel")
                + " doit être reprogrammé (" + nonBlankOr(e.motifIndisponibilite(), "indisponibilité") + ").";
        enregistrerSiNouveau(cle, "RendezVousAReprogrammer", List.of(
                new CreerNotificationCommand(
                        e.patientId(),
                        "PATIENT",
                        CategorieNotification.DISPONIBILITE,
                        "RendezVousAReprogrammer",
                        "rendezvous-service",
                        "Action requise — Rendez-vous à reprogrammer",
                        msg,
                        PrioriteNotification.HAUTE,
                        "RENDEZVOUS",
                        val(e.rendezVousId()),
                        uuidStr(e.eventId()),
                        cle,
                        true
                )
        ));
    }

    @Transactional
    public void traiterRendezVousReprogramme(RendezVousReprogrammeEvent e, String messageId) {
        if (e == null) {
            return;
        }
        String cle = cleDepuisUuid("RENDEZVOUS_REPROGRAMME", e.eventId(), e.nouveauRendezVousId(), messageId, e.patientId());
        String nouvelleDate = formaterDate(e.nouvelleDateDebut());
        List<CreerNotificationCommand> cibles = new java.util.ArrayList<>();
        if (!blank(e.patientId())) {
            cibles.add(new CreerNotificationCommand(
                    e.patientId(),
                    "PATIENT",
                    CategorieNotification.DISPONIBILITE,
                    "RendezVousReprogramme",
                    "rendezvous-service",
                    "Rendez-vous reprogrammé avec succès",
                    "Votre rendez-vous #" + val(e.ancienRendezVousId()) + " a été reporté au "
                            + nouvelleDate + " (nouveau RDV #" + val(e.nouveauRendezVousId()) + ").",
                    PrioriteNotification.NORMALE,
                    "RENDEZVOUS",
                    val(e.nouveauRendezVousId()),
                    uuidStr(e.eventId()),
                    cle,
                    true
            ));
        }
        if (!blank(e.professionnelId())) {
            cibles.add(new CreerNotificationCommand(
                    e.professionnelId(),
                    "MEDECIN",
                    CategorieNotification.DISPONIBILITE,
                    "RendezVousReprogramme",
                    "rendezvous-service",
                    "Rendez-vous patient reprogrammé",
                    "Le patient " + nonBlankOr(e.patientId(), "-")
                            + " a reprogrammé son rendez-vous pour le " + nouvelleDate + ".",
                    PrioriteNotification.NORMALE,
                    "RENDEZVOUS",
                    val(e.nouveauRendezVousId()),
                    uuidStr(e.eventId()),
                    cle,
                    false
            ));
        }
        enregistrerSiNouveau(cle, "RendezVousReprogramme", cibles);
    }

    @Transactional
    public void traiterRendezVousReprogrammationRefusee(RendezVousReprogrammationRefuseeEvent e, String messageId) {
        if (e == null) {
            return;
        }
        String cle = cleDepuisUuid("RENDEZVOUS_REPROG_REFUSEE", e.eventId(), e.rendezVousId(), messageId, e.patientId());
        List<CreerNotificationCommand> cibles = new java.util.ArrayList<>();
        if (!blank(e.professionnelId())) {
            cibles.add(new CreerNotificationCommand(
                    e.professionnelId(),
                    roleDepuisTypeProfessionnel(e.typeProfessionnel()),
                    CategorieNotification.DISPONIBILITE,
                    "RendezVousReprogrammationRefusee",
                    "rendezvous-service",
                    "Reprogrammation déclinée par le patient",
                    "Le patient " + nonBlankOr(e.patientId(), "-")
                            + " a décliné les créneaux alternatifs pour le rendez-vous #" + val(e.rendezVousId())
                            + " (prévu initialement le " + formaterDate(e.dateDebutInitiale()) + ").",
                    PrioriteNotification.HAUTE,
                    "RENDEZVOUS",
                    val(e.rendezVousId()),
                    uuidStr(e.eventId()),
                    cle,
                    true
            ));
        }
        if (!blank(e.patientId())) {
            cibles.add(new CreerNotificationCommand(
                    e.patientId(),
                    "PATIENT",
                    CategorieNotification.DISPONIBILITE,
                    "RendezVousReprogrammationRefusee",
                    "rendezvous-service",
                    "Refus de reprogrammation enregistré",
                    "Votre refus des créneaux alternatifs pour le rendez-vous #" + val(e.rendezVousId())
                            + " a été transmis à votre praticien.",
                    PrioriteNotification.NORMALE,
                    "RENDEZVOUS",
                    val(e.rendezVousId()),
                    uuidStr(e.eventId()),
                    cle,
                    false
            ));
        }
        enregistrerSiNouveau(cle, "RendezVousReprogrammationRefusee", cibles);
    }

    private void enregistrerSiNouveau(String cle, String typeEvenement, List<CreerNotificationCommand> commandes) {
        if (commandes == null || commandes.isEmpty()) {
            log.debug("Aucune cible à notifier pour {} ({})", typeEvenement, cle);
            return;
        }
        if (!idempotenceService.tenterAcquisitionDansTransaction(cle, typeEvenement)) {
            log.info("Événement {} déjà consommé (clé={}), doublon ignoré.", typeEvenement, cle);
            return;
        }
        for (CreerNotificationCommand cmd : commandes) {
            // Les envois destinés à un infirmier sans compte MediVault restent WHATSAPP uniquement.
            if ("INFIRMIER".equalsIgnoreCase(cmd.destinataireRole())) {
                notificationService.creerEtDiffuser(cmd);
                continue;
            }
            // Par défaut, les 3 canaux (WEB, EMAIL, WHATSAPP) sont activés pour les événements métier ;
            // la politique par événement et les préférences utilisateur décident ensuite des canaux effectifs.
            CreerNotificationCommand multiCanal = new CreerNotificationCommand(
                    cmd.destinataireId(),
                    cmd.destinataireRole(),
                    cmd.categorie(),
                    cmd.typeEvenement(),
                    cmd.serviceSource(),
                    cmd.titre(),
                    cmd.message(),
                    cmd.priorite(),
                    cmd.referenceType(),
                    cmd.referenceId(),
                    cmd.eventId(),
                    cmd.cleIdempotenceEvenement(),
                    true,
                    true,
                    cmd.inclureWeb(),
                    cmd.emailOverride(),
                    cmd.telephoneOverride(),
                    cmd.piecesJointes()
            );
            notificationService.creerEtDiffuser(multiCanal);
        }
    }

    private String cleDepuisUuid(String prefix, UUID eventId, Object idMetier, String messageId, String suffix) {
        if (eventId != null) {
            return prefix + ":" + eventId;
        }
        return cleAvecFallback(prefix, idMetier, messageId, suffix);
    }

    private String cleDepuisMessageOuFallback(String prefix, String messageId, Object idMetier, String fallbackSuffix) {
        if (!blank(messageId)) {
            return prefix + ":MSG:" + messageId.trim();
        }
        return cleAvecFallback(prefix, idMetier, null, fallbackSuffix);
    }

    private String cleAvecFallback(String prefix, Object idMetier, String messageId, String fallbackSuffix) {
        if (idMetier != null) {
            return prefix + ":" + idMetier;
        }
        if (!blank(messageId)) {
            return prefix + ":MSG:" + messageId;
        }
        return prefix + ":" + fallbackSuffix;
    }

    private String roleDepuisTypeProfessionnel(String typeProfessionnel) {
        if ("LABORANTIN".equalsIgnoreCase(typeProfessionnel)) {
            return "LABORANTIN";
        }
        if ("PHARMACIEN".equalsIgnoreCase(typeProfessionnel)) {
            return "PHARMACIEN";
        }
        return "MEDECIN";
    }

    private String formaterDate(LocalDateTime date) {
        return date != null ? date.format(FORMAT_DATE_HEURE) : "-";
    }

    private boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private String nonBlankOr(String s, String defaut) {
        return blank(s) ? defaut : s;
    }

    private String val(Object o) {
        return o != null ? String.valueOf(o) : "-";
    }

    private String uuidStr(UUID id) {
        return id != null ? id.toString() : null;
    }
}
