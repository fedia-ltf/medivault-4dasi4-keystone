package tn.esprit.medivault.notification.template;

import org.springframework.stereotype.Component;

/**
 * Rendu des templates WhatsApp MediVault (concis, structurés, conformes confidentialité).
 */
@Component
public class WhatsAppTemplateRenderer {

    public String rendre(NotificationTemplateData data) {
        String nom = nonVide(data.destinataireNom(), "");
        String entete = switch (safe(data.typeEvenement())) {
            case "RendezVousConfirme" -> "*MediVault · Rendez-vous confirmé*";
            case "RendezVousAnnule" -> "*MediVault · Rendez-vous annulé*";
            case "RendezVousAReprogrammer" -> "*MediVault · Reprogrammation requise*";
            case "RendezVousReprogramme" -> "*MediVault · Rendez-vous reprogrammé*";
            case "RendezVousReprogrammationRefusee" -> "*MediVault · Reprogrammation refusée*";
            case "WaitlistSlotProposed" -> "*MediVault · Créneau libre disponible*";
            case "WaitlistSlotExpired" -> "*MediVault · Proposition expirée*";
            case "OrdonnanceCreee" -> "*MediVault · Nouvelle ordonnance*";
            case "OrdonnanceAnnulee" -> "*MediVault · Ordonnance annulée*";
            case "ResultatDisponible" -> "*MediVault · Résultat disponible*";
            case "AnalyseAffectee" -> "*MediVault · Analyse affectée*";
            case "PlanSuiviCree" -> "*MediVault · Suivi à domicile prescrit*";
            case "VisiteDemandee" -> "*MediVault · Demande de soin à domicile*";
            case "InfirmierAffecte" -> "*MediVault · Soin à domicile confirmé*";
            case "SoinRealise" -> "*MediVault · Soin à domicile réalisé*";
            case "AlerteMesure" -> "*MediVault · Alerte prioritaire*";
            case "SanctionPharmacie" -> "*MediVault · Alerte réglementaire*";
            case "QuotaBientotEpuise" -> "*MediVault · Alerte quota*";
            case "QuotaRedistribue" -> "*MediVault · Quota mis à jour*";
            case "UtilisateurCree" -> "*Bienvenue sur MediVault*";
            default -> "*MediVault · " + nonVide(data.titre(), "Notification") + "*";
        };

        String corpsSecurise = MedicalPrivacySanitizer.assainirPourCanalExterne(
                data.typeEvenement(), data.message(), data.referenceId());

        StringBuilder sb = new StringBuilder(entete).append('\n');
        if (!nom.isBlank()) {
            sb.append("Bonjour ").append(nom).append(",\n");
        }
        sb.append(corpsSecurise);
        if (data.referenceId() != null && !data.referenceId().isBlank() && !"-".equals(data.referenceId())) {
            sb.append("\nRéf. : ").append(nonVide(data.referenceType(), "DOSSIER")).append(" #").append(data.referenceId());
        }
        sb.append("\nConnectez-vous à MediVault pour consulter le détail complet.");
        return sb.toString();
    }

    /**
     * Template confidentiel WhatsApp pour la réinitialisation de mot de passe (jamais historisé).
     */
    public String rendreReinitialisationMotDePasse(String prenom, String lienReset, long dureeMinutes) {
        String nom = nonVide(prenom, "");
        return "MediVault : bonjour" + (nom.isEmpty() ? "" : " " + nom)
                + ", pour choisir un nouveau mot de passe ouvrez ce lien ("
                + dureeMinutes + " minutes, usage unique) : " + lienReset
                + "\nSi vous n'êtes pas à l'origine de cette demande, ignorez ce message.";
    }

    private String safe(String s) {
        return s == null ? "" : s;
    }

    private String nonVide(String s, String defaut) {
        return s == null || s.isBlank() ? defaut : s.trim();
    }
}
