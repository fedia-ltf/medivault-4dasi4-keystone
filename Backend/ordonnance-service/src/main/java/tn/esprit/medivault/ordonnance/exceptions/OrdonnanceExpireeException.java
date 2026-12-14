package tn.esprit.medivault.ordonnance.exceptions;

/** L'expiration est automatique (date dépassée) : une ordonnance expirée ne change plus d'état. */
public class OrdonnanceExpireeException extends RuntimeException {
    public OrdonnanceExpireeException(String message) {
        super(message);
    }
}
