package tn.esprit.medivault.notification.template;

import org.springframework.stereotype.Component;

/**
 * Rendu des templates e-mail MediVault (sujet, HTML et texte brut).
 * Applique systématiquement le filtre de confidentialité sur les données médicales sensibles.
 */
@Component
public class EmailTemplateRenderer {

    public record RenderedEmail(String sujet, String html, String texte) {
    }

    public RenderedEmail rendre(NotificationTemplateData data) {
        String nom = nonVide(data.destinataireNom(), "Utilisateur");
        String sujet = switch (safe(data.typeEvenement())) {
            case "RendezVousConfirme" -> "MediVault — Rendez-vous confirmé";
            case "RendezVousAnnule" -> "MediVault — Rendez-vous annulé";
            case "RendezVousAReprogrammer" -> "MediVault — Action requise : rendez-vous à reprogrammer";
            case "RendezVousReprogramme" -> "MediVault — Rendez-vous reprogrammé";
            case "RendezVousReprogrammationRefusee" -> "MediVault — Reprogrammation refusée";
            case "WaitlistSlotProposed" -> "MediVault — Un créneau libre vous est proposé";
            case "WaitlistSlotExpired" -> "MediVault — Proposition de créneau expirée";
            case "OrdonnanceCreee" -> "MediVault — Votre nouvelle ordonnance est disponible";
            case "OrdonnanceAnnulee" -> "MediVault — Ordonnance annulée";
            case "ResultatDisponible" -> "MediVault — Résultat d'analyse disponible";
            case "AnalyseAffectee" -> "MediVault — Nouvelle analyse affectée";
            case "PlanSuiviCree" -> "MediVault — Suivi à domicile prescrit";
            case "VisiteDemandee" -> "MediVault — Nouvelle demande de soin à domicile";
            case "InfirmierAffecte" -> "MediVault — Soin à domicile confirmé";
            case "SoinRealise" -> "MediVault — Compte-rendu de soin disponible";
            case "AlerteMesure" -> "MediVault — Alerte prioritaire : suivi requis";
            case "SanctionPharmacie" -> "MediVault — Notification réglementaire officine";
            case "QuotaBientotEpuise" -> "MediVault — Alerte quota médicament";
            case "QuotaRedistribue" -> "MediVault — Mise à jour de votre quota";
            case "UtilisateurCree" -> "Bienvenue sur MediVault";
            default -> "MediVault — " + nonVide(data.titre(), "Notification");
        };

        String corpsSecurise = MedicalPrivacySanitizer.assainirPourCanalExterne(
                data.typeEvenement(), data.message(), data.referenceId());
        String intro = phraseIntro(data.typeEvenement());
        String referenceHtml = data.referenceId() != null && !data.referenceId().isBlank() && !"-".equals(data.referenceId())
                ? "<p style=\"font-size:12px;color:#64748b;margin-top:16px\">Référence : "
                + echapper(nonVide(data.referenceType(), "DOSSIER")) + " #" + echapper(data.referenceId()) + "</p>"
                : "";

        String html = """
                <div style="font-family:'Segoe UI',Arial,sans-serif;max-width:560px;margin:0 auto;background:#ffffff;border:1px solid #e2e8f0;border-radius:12px;overflow:hidden;color:#0f172a">
                  <div style="background:#0a1a2a;color:#ffffff;padding:18px 24px">
                    <div style="font-size:18px;font-weight:700;letter-spacing:0.3px">MediVault</div>
                    <div style="font-size:12px;color:#93c5fd;margin-top:2px">%s</div>
                  </div>
                  <div style="padding:24px">
                    <p style="margin:0 0 12px">Bonjour <strong>%s</strong>,</p>
                    %s
                    <p style="margin:0 0 12px;line-height:1.55;color:#1e293b">%s</p>
                    %s
                    <p style="margin:20px 0 0;font-size:12px;color:#64748b;border-top:1px solid #e2e8f0;padding-top:12px">
                      Par mesure de confidentialité médicale, connectez-vous à votre espace sécurisé MediVault pour consulter tout détail sensible.
                    </p>
                  </div>
                </div>
                """.formatted(
                echapper(nonVide(data.titre(), "Notification")),
                echapper(nom),
                intro.isEmpty() ? "" : "<p style=\"margin:0 0 10px;color:#334155\">" + echapper(intro) + "</p>",
                echapper(corpsSecurise),
                referenceHtml
        );

        String texte = "Bonjour " + nom + ",\n\n"
                + (intro.isEmpty() ? "" : intro + "\n")
                + corpsSecurise + "\n\n"
                + "Connectez-vous à votre espace sécurisé MediVault pour consulter le détail complet.\n"
                + "— Équipe MediVault";

        return new RenderedEmail(sujet, html, texte);
    }

    /**
     * Template confidentiel pour la réinitialisation de mot de passe (jamais enregistré dans l'historique).
     */
    public RenderedEmail rendreReinitialisationMotDePasse(String prenom, String lienReset, long dureeMinutes) {
        String nom = nonVide(prenom, "Utilisateur");
        String sujet = "MediVault : réinitialisation de votre mot de passe";
        String lienEchappe = echapper(lienReset);
        String html = """
                <div style="font-family:'Segoe UI',Arial,sans-serif;max-width:480px;margin:0 auto;color:#0a1a2a;border:1px solid #e2e8f0;border-radius:12px;padding:24px">
                  <h2 style="margin-top:0">MediVault</h2>
                  <p>Bonjour %s,</p>
                  <p>Vous avez demandé à changer votre mot de passe. Ce lien est valable <strong>%d minutes</strong> et ne sert qu'une seule fois.</p>
                  <p style="margin:24px 0">
                    <a href="%s" style="display:inline-block;padding:12px 22px;background:#0a1a2a;color:#ffffff;border-radius:10px;text-decoration:none;font-weight:600">
                      Choisir un nouveau mot de passe
                    </a>
                  </p>
                  <p style="font-size:12px;color:#64748b">Si vous n'êtes pas à l'origine de cette demande, ignorez ce message : votre mot de passe reste inchangé.</p>
                </div>
                """.formatted(echapper(nom), dureeMinutes, lienEchappe);
        String texte = "Bonjour " + nom + ",\n\n"
                + "Pour choisir un nouveau mot de passe (lien valable " + dureeMinutes + " minutes, usage unique) :\n"
                + lienReset + "\n\n"
                + "Si vous n'êtes pas à l'origine de cette demande, ignorez ce message.";
        return new RenderedEmail(sujet, html, texte);
    }

    private String phraseIntro(String typeEvenement) {
        return switch (safe(typeEvenement)) {
            case "RendezVousConfirme" -> "Bonne nouvelle, votre créneau est réservé :";
            case "WaitlistSlotProposed" -> "Un créneau correspondant à vos préférences vient de se libérer :";
            case "ResultatDisponible" -> "Un nouveau résultat est accessible sur votre compte :";
            case "AlerteMesure" -> "Une vérification médicale rapide est recommandée :";
            case "SanctionPharmacie" -> "Message important concernant votre officine :";
            default -> "";
        };
    }

    private String safe(String s) {
        return s == null ? "" : s;
    }

    private String nonVide(String s, String defaut) {
        return s == null || s.isBlank() ? defaut : s.trim();
    }

    private String echapper(String texte) {
        if (texte == null) {
            return "";
        }
        return texte.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
