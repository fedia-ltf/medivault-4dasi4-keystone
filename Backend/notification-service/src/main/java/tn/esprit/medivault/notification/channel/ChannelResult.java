package tn.esprit.medivault.notification.channel;

/**
 * Résultat d'une tentative d'envoi sur un canal externe (EMAIL, WHATSAPP) ou interne (WEB).
 *
 * @param succes     vrai uniquement si le fournisseur ou le flux a confirmé la prise en charge
 * @param retentable vrai en cas d'erreur transitoire (réseau, 5xx, timeout) justifiant un retry
 * @param fournisseur nom du fournisseur utilisé (SSE, BREVO, RESEND, SMTP, OPENWA, CALLMEBOT, NONE)
 * @param cible      adresse ou identifiant effectivement utilisé (email, téléphone normalisé, userId)
 * @param erreur     message synthétique sans secret ni donnée médicale sensible
 */
public record ChannelResult(
        boolean succes,
        boolean retentable,
        String fournisseur,
        String cible,
        String erreur
) {
    public static ChannelResult ok(String fournisseur, String cible) {
        return new ChannelResult(true, false, fournisseur, cible, null);
    }

    public static ChannelResult nonConfigure(String erreur) {
        return new ChannelResult(false, false, "NONE", null, erreur);
    }

    public static ChannelResult echec(String fournisseur, String cible, String erreur, boolean retentable) {
        return new ChannelResult(false, retentable, fournisseur, cible, tronquer(erreur, 480));
    }

    private static String tronquer(String s, int max) {
        if (s == null || s.isBlank()) {
            return "Erreur inconnue";
        }
        String propre = s.replaceAll("\\s+", " ").trim();
        return propre.length() <= max ? propre : propre.substring(0, max - 3) + "...";
    }
}
