package tn.esprit.medivault.notification.template;

import java.util.Locale;
import java.util.Set;

/**
 * Filtre de confidentialité appliqué aux canaux externes (e-mail non chiffré et WhatsApp).
 * Empêche la diffusion brute de mesures cliniques ou de détails médicaux sensibles.
 */
public final class MedicalPrivacySanitizer {

    private static final Set<String> EVENEMENTS_SENSIBLES = Set.of(
            "AlerteMesure",
            "ResultatDisponible",
            "OrdonnanceCreee",
            "OrdonnanceAnnulee",
            "SoinRealise"
    );

    private MedicalPrivacySanitizer() {
    }

    public static String assainirPourCanalExterne(String typeEvenement, String messageOriginal, String referenceId) {
        String msg = messageOriginal == null ? "" : messageOriginal.trim();
        if (contientDonneesCliniquesBrutes(msg) || "AlerteMesure".equals(typeEvenement)) {
            if ("AlerteMesure".equals(typeEvenement)) {
                return "Une alerte clinique prioritaire a été enregistrée"
                        + (referenceId != null && !referenceId.isBlank() ? " (réf. #" + referenceId + ")" : "")
                        + ". Veuillez vous connecter à votre espace sécurisé MediVault pour consulter les constantes détaillées.";
            }
            if ("SoinRealise".equals(typeEvenement)) {
                return "Votre soin à domicile a été réalisé"
                        + (referenceId != null && !referenceId.isBlank() ? " (visite #" + referenceId + ")" : "")
                        + ". Consultez le compte-rendu complet dans votre espace sécurisé MediVault.";
            }
        }
        if (EVENEMENTS_SENSIBLES.contains(typeEvenement)) {
            // Remplacer tout éventuel détail entre parenthèses contenant des unités ou valeurs de mesure
            String nettoye = msg.replaceAll("\\((?=[^)]*(?:tension|glyc[ée]mie|seuil|posologie|mg|ui|mmol))[^)]*\\)", "")
                    .replaceAll("\\s{2,}", " ")
                    .trim();
            return nettoye.isEmpty() ? msg : nettoye;
        }
        return msg;
    }

    public static boolean contientDonneesCliniquesBrutes(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        return lower.contains("tension=")
                || lower.contains("glycémie=")
                || lower.contains("glycemie=")
                || lower.contains("seuil=")
                || lower.contains("posologie")
                || lower.contains("erreur de posologie");
    }
}
