package tn.esprit.medivault.ordonnance.services;

import org.junit.jupiter.api.Test;
import tn.esprit.medivault.ordonnance.dto.LigneOrdonnanceResponseDTO;
import tn.esprit.medivault.ordonnance.dto.OrdonnanceResponseDTO;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OrdonnancePdfServiceTest {

    static OrdonnanceResponseDTO ordonnance() {
        LigneOrdonnanceResponseDTO ligne = new LigneOrdonnanceResponseDTO(1L, 7L, "Amoxicilline 1 g",
                "1 comprimé matin et soir", 7, 14, 0);
        return new OrdonnanceResponseDTO(5L, "ORD-2026-0005", "patient-ahmed", "medecin-karim",
                "2026-12-06", "2027-03-06", "VALIDEE", false, List.of(ligne));
    }

    @Test
    void genereUnPdf() {
        byte[] pdf = new OrdonnancePdfService().generer(ordonnance(), "Ahmed Ben Ali", "Karim Trabelsi");

        assertThat(pdf.length).isGreaterThan(1000);
        assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
    }

    @Test
    void ordonnanceSansMedicament_pdfQuandMeme() {
        OrdonnanceResponseDTO o = ordonnance();
        o.setLignes(List.of());

        assertThat(new OrdonnancePdfService().generer(o, "Ahmed Ben Ali", "Karim Trabelsi")).isNotEmpty();
    }
}
