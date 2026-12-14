package tn.esprit.medivault.medicament.exceptions;

// 403 : l'action est réservée à un autre rôle (ex. le simulateur de crise, réservé à l'administrateur)
public class AccesRefuseException extends RuntimeException {
    public AccesRefuseException(String message) {
        super(message);
    }
}
