package tn.esprit.medivault.medicament.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tn.esprit.medivault.medicament.entities.Categorie;
import tn.esprit.medivault.medicament.entities.MedicamentSensible;

import java.time.LocalDateTime;

// DTO = objet qui voyage entre le client (Angular) et le service : on n'expose jamais directement les entités.
// Un "record" Java est une classe de données immuable (Java 17).
public final class MedicamentSensibleDtos {

    private MedicamentSensibleDtos() {
    }

    // Ce que l'administrateur envoie pour créer ou modifier un médicament sensible
    public record Requete(
            // les mêmes règles sont affichées en direct dans le formulaire Angular (coche verte quand c'est bon)
            @NotBlank(message = "Le nom commercial est obligatoire")
            @Size(min = 2, max = 120, message = "Le nom commercial fait de 2 à 120 caractères")
            @Pattern(regexp = ".*\\p{L}.*", message = "Le nom commercial doit contenir des lettres") String nomCommercial,
            @NotBlank(message = "La DCI est obligatoire")
            @Size(min = 3, max = 120, message = "La DCI fait de 3 à 120 caractères")
            @Pattern(regexp = "^\\s*\\p{L}+([ '\\-]\\p{L}+)*\\s*$", message = "La DCI ne contient que des lettres") String dci,
            @NotNull(message = "La catégorie est obligatoire") Categorie categorie,
            @NotBlank(message = "La description est obligatoire")
            @Size(min = 10, max = 1000, message = "La description fait de 10 à 1000 caractères") String description,
            @NotBlank(message = "Les précautions sont obligatoires")
            @Size(min = 5, max = 1000, message = "Les précautions font de 5 à 1000 caractères") String precautions) {
    }

    // Ce que le service renvoie
    public record Reponse(Long id, String nomCommercial, String dci, Categorie categorie,
                          String description, String precautions,
                          boolean retire, LocalDateTime dateRetrait, String motifRetrait) {

        public static Reponse de(MedicamentSensible m) {
            return new Reponse(m.getId(), m.getNomCommercial(), m.getDci(), m.getCategorie(),
                    m.getDescription(), m.getPrecautions(), m.isRetire(), m.getDateRetrait(), m.getMotifRetrait());
        }
    }

    // Retrait du marché : le motif est obligatoire (il est transmis à soin-domicile et affiché dans l'historique)
    public record Retrait(
            @NotBlank(message = "Le motif du retrait est obligatoire")
            @Size(min = 5, max = 300, message = "Le motif fait de 5 à 300 caractères") String motif) {
    }
}