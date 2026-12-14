package tn.esprit.medivault.ordonnance.exceptions;

/** La consultation de l'ordonnance n'a pas de rendez-vous associé, ou ce rendez-vous concerne un autre patient ou médecin. */
public class RendezVousInvalideException extends RuntimeException {
    public RendezVousInvalideException(String message) {
        super(message);
    }
}
