package tn.esprit.medivault.notification.template;

/**
 * Normalisation et masquage des numéros de téléphone (compatible Tunisie 8 chiffres et international).
 */
public final class PhoneNumberUtils {

    private PhoneNumberUtils() {
    }

    /**
     * Retourne uniquement les chiffres avec indicatif international (ex. "21622145870"), ou null si invalide.
     */
    public static String normaliserChiffres(String telephone) {
        if (telephone == null || telephone.isBlank()) {
            return null;
        }
        String chiffres = telephone.replaceAll("[^0-9]", "");
        if (chiffres.isBlank()) {
            return null;
        }
        if (chiffres.startsWith("00")) {
            chiffres = chiffres.substring(2);
        }
        if (chiffres.length() == 8) {
            chiffres = "216" + chiffres;
        }
        return chiffres.length() >= 9 && chiffres.length() <= 15 ? chiffres : null;
    }

    public static String normaliserPlus(String telephone) {
        String digits = normaliserChiffres(telephone);
        return digits == null ? null : "+" + digits;
    }

    /**
     * Masque partiellement un numéro pour les journaux applicatifs (ex. "+216****5870").
     */
    public static String masquer(String telephone) {
        String digits = normaliserChiffres(telephone);
        if (digits == null) {
            return "-";
        }
        if (digits.length() <= 4) {
            return "****";
        }
        return "+" + digits.substring(0, Math.min(3, digits.length() - 4))
                + "****" + digits.substring(digits.length() - 4);
    }
}
