package tn.esprit.medivault.soindomicile.pdf;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class FicheSoinPdfTest {

    static FicheSoin fiche() {
        return new FicheSoin(12L, LocalDateTime.of(2026, 12, 17, 10, 0), "ACCEPTEE", "Injection", "Insuline rapide",
                "10 UI", "Avant le repas", "ORD-2026-0003", true, "Ahmed Ben Ali", "+216 20 111 222",
                "ahmed.benali@medivault.tn", "8 rue Ibn Khaldoun, Ariana", 36.8665, 10.1647, "Sonia Ben Ali",
                "+216 22 333 444", "Pharmacie Centrale", "30 avenue de la Liberté, Tunis", "+216 71 700 800",
                "pharmacie.centrale@medivault.tn", "Karim Trabelsi", "chaque semaine", "tension>14/9;glycemie>1.8");
    }

    @Test
    void genereLaFicheDeSoin() {
        byte[] pdf = new FicheSoinPdf().generer(fiche());

        assertThat(pdf.length).isGreaterThan(1000);
        assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
    }

    @Test
    void ficheMinimale_sansSuiviNiOrdonnance() {
        FicheSoin minimale = new FicheSoin(3L, null, "DEMANDEE", "Glycémie", null, null, null, null, false,
                "patient-ahmed", null, null, null, null, null, null, null, "ph-ennasr", null, null, null, null, null, null);

        assertThat(new FicheSoinPdf().generer(minimale)).isNotEmpty();
    }

    @Test
    void referenceEtSeuils() {
        assertThat(fiche().reference()).isEqualTo("VIS-2026-0012");
        assertThat(fiche().lienCarte()).isEqualTo("https://www.google.com/maps?q=36.8665,10.1647");
        assertThat(FicheSoinPdf.seuils("tension>14/9;glycemie>1.8")).isEqualTo("tension > 14/9 · glycémie > 1,8 g/L");
    }
}
