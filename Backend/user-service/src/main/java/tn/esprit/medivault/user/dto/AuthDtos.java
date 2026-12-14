package tn.esprit.medivault.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// Les objets échangés par les routes de connexion (/api/auth/**).
public final class AuthDtos {

    private AuthDtos() {
    }

    // Les règles de saisie : les mêmes sont affichées en direct dans le front (chaque critère devient vert)
    // et dans la politique de mot de passe du realm Keycloak.
    // Mot de passe : 8 à 72 caractères, une majuscule, une minuscule, un chiffre et un caractère spécial
    public static final String MOT_DE_PASSE = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9]).{8,72}$";
    public static final String MESSAGE_MOT_DE_PASSE =
            "le mot de passe doit contenir une majuscule, une minuscule, un chiffre et un caractère spécial";
    // E-mail : nom@domaine.extension (ex. ahmed@gmail.com, contact@medivault.tn)
    public static final String EMAIL = "^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$";
    public static final String MESSAGE_EMAIL = "email invalide : format nom@domaine.com";
    // Nom et prénom : lettres seulement (accents compris), espace, tiret ou apostrophe entre deux mots
    public static final String LETTRES = "^\\p{L}+([ '\\-]\\p{L}+)*$";
    public static final String MESSAGE_LETTRES = "lettres seulement (pas de chiffres ni de symboles)";

    public record LoginRequest(
            @NotBlank(message = "l'email est obligatoire") @Email(message = "email invalide") String email,
            @NotBlank(message = "le mot de passe est obligatoire") String motDePasse) {
    }

    /** Ce que le front reçoit après la connexion : les jetons Keycloak et le profil (avec son rôle). */
    public record SessionResponse(String accessToken, String refreshToken, long expiresIn, long refreshExpiresIn,
                                  String tokenType, UtilisateurResponse utilisateur) {
    }

    public record RefreshRequest(@NotBlank(message = "le refreshToken est obligatoire") String refreshToken) {
    }

    /** Inscription libre : seulement un patient (les professionnels sont créés par l'administrateur). */
    public record InscriptionRequest(
            @NotBlank(message = "le nom est obligatoire") @Size(min = 2, max = 60, message = "le nom fait de 2 à 60 caractères")
            @Pattern(regexp = LETTRES, message = MESSAGE_LETTRES) String nom,
            @NotBlank(message = "le prénom est obligatoire") @Size(min = 2, max = 60, message = "le prénom fait de 2 à 60 caractères")
            @Pattern(regexp = LETTRES, message = MESSAGE_LETTRES) String prenom,
            @NotBlank(message = "l'email est obligatoire") @Email(message = MESSAGE_EMAIL)
            @Pattern(regexp = EMAIL, message = MESSAGE_EMAIL) String email,
            @Pattern(regexp = "^\\+?[0-9 ]{8,15}$", message = "téléphone invalide") String telephone,
            @NotBlank(message = "le mot de passe est obligatoire")
            @Size(min = 8, max = 72, message = "8 à 72 caractères")
            @Pattern(regexp = MOT_DE_PASSE, message = MESSAGE_MOT_DE_PASSE) String motDePasse,
            @Size(max = 200) String adresse,
            @Size(max = 80) String ville) {

        /** Sans adresse (anciens clients de l'API). */
        public InscriptionRequest(String nom, String prenom, String email, String telephone, String motDePasse) {
            this(nom, prenom, email, telephone, motDePasse, null, null);
        }
    }

    /** « canal » est facultatif : EMAIL (par défaut) ou WHATSAPP (le lien est envoyé au téléphone du compte). */
    public record MotDePasseOublieRequest(
            @NotBlank(message = "l'email est obligatoire") @Email(message = MESSAGE_EMAIL)
            @Pattern(regexp = EMAIL, message = MESSAGE_EMAIL) String email,
            @Pattern(regexp = "^(?i)(EMAIL|WHATSAPP)$", message = "canal invalide : EMAIL ou WHATSAPP") String canal) {
    }

    /** Le lien reçu par e-mail (« token » dans l'adresse) et le nouveau mot de passe choisi. */
    public record ReinitialiserMotDePasseRequest(
            @NotBlank(message = "le lien est obligatoire") String token,
            @NotBlank(message = "le nouveau mot de passe est obligatoire")
            @Size(min = 8, max = 72, message = "8 à 72 caractères")
            @Pattern(regexp = MOT_DE_PASSE, message = MESSAGE_MOT_DE_PASSE) String nouveauMotDePasse) {
    }

    public record ChangerMotDePasseRequest(
            @NotBlank(message = "le mot de passe actuel est obligatoire") String ancienMotDePasse,
            @NotBlank(message = "le nouveau mot de passe est obligatoire")
            @Size(min = 8, max = 72, message = "8 à 72 caractères")
            @Pattern(regexp = MOT_DE_PASSE, message = MESSAGE_MOT_DE_PASSE) String nouveauMotDePasse) {
    }

    public record MessageResponse(String message) {
    }
}
