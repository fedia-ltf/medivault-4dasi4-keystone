package tn.esprit.medivault.ordonnance.services;

import com.lowagie.text.pdf.PdfReader;
import org.junit.jupiter.api.Test;
import tn.esprit.medivault.ordonnance.dto.LigneOrdonnanceResponseDTO;
import tn.esprit.medivault.ordonnance.dto.OrdonnanceResponseDTO;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OrdonnancePdfServiceTest {

    private final OrdonnancePdfService service = new OrdonnancePdfService();

    static OrdonnanceResponseDTO ordonnance() {
        LigneOrdonnanceResponseDTO ligne = new LigneOrdonnanceResponseDTO(1L, 7L, "Amoxicilline 1 g",
                "1 comprimé matin et soir", 7, 14, 0);
        return new OrdonnanceResponseDTO(5L, "ORD-2026-0005", "patient-ahmed", "medecin-karim",
                "2026-12-06", "2027-03-06", "VALIDEE", false, List.of(ligne));
    }

    @Test
    void genereUnPdfAuDesignMediVault() throws IOException {
        byte[] pdf = service.generer(ordonnance(), "Ahmed Ben Ali", "ahmed.benali@medivault.tn", "Karim Trabelsi");

        assertThat(pdf.length).isGreaterThan(1000);
        assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        assertThat(new PdfReader(pdf).getNumberOfPages()).isEqualTo(1);
    }

    @Test
    void sansEmail_pdfQuandMeme() {
        assertThat(service.generer(ordonnance(), "Ahmed Ben Ali", "Karim Trabelsi")).isNotEmpty();
    }

    @Test
    void ordonnanceSansMedicament_pdfQuandMeme() {
        OrdonnanceResponseDTO o = ordonnance();
        o.setLignes(List.of());

        assertThat(service.generer(o, "Ahmed Ben Ali", "Karim Trabelsi")).isNotEmpty();
    }

    @Test
    void beaucoupDeMedicaments_continueSurUnePageSuivante() throws IOException {
        List<LigneOrdonnanceResponseDTO> lignes = new ArrayList<>();
        for (long i = 1; i <= 9; i++) {
            lignes.add(new LigneOrdonnanceResponseDTO(i, i, "Médicament " + i,
                    "1 comprimé matin, midi et soir pendant le repas, à avaler avec un grand verre d'eau sans croquer", 1, 2, 0));
        }
        OrdonnanceResponseDTO o = ordonnance();
        o.setLignes(lignes);

        assertThat(new PdfReader(service.generer(o, "Ahmed Ben Ali", null, "Karim Trabelsi")).getNumberOfPages())
                .isGreaterThan(1);
    }
}
