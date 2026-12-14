package tn.esprit.medivault.ordonnance.messaging;

import tn.esprit.medivault.ordonnance.dto.OrdonnanceResponseDTO;

/** Événement interne (Spring) : une ordonnance validée vient d'être créée, son PDF part au patient après le commit. */
public record OrdonnanceCreeeMail(OrdonnanceResponseDTO ordonnance) {
}
