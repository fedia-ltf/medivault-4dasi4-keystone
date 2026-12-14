package tn.esprit.medivault.soindomicile.notifications;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tn.esprit.medivault.soindomicile.entities.Visite;
import tn.esprit.medivault.soindomicile.pdf.FicheSoin;
import tn.esprit.medivault.soindomicile.services.FicheSoinService;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WhatsAppNotifierTest {

    @Mock private OpenWaClient openWa;
    @Mock private FicheSoinService fiches;

    private final Visite visite = Visite.builder().id(12L).patientId("patient-ahmed").infirmierNom("Sonia Ben Ali")
            .infirmierTelephone("22 333 444").date(LocalDateTime.of(2026, 12, 17, 10, 0)).build();

    private FicheSoin fiche() {
        return new FicheSoin(12L, visite.getDate(), "ACCEPTEE", "Injection", "Insuline rapide", "10 UI", null,
                "ORD-2026-0003", false, "Ahmed Ben Ali", null, null, "8 rue Ibn Khaldoun, Ariana", null, null,
                "Sonia Ben Ali", "22 333 444", "Pharmacie Centrale", null, null, null, null, null, null);
    }

    @Test
    void openWaConfigure_envoieLeMessageEtLaFichePdf() {
        when(openWa.estConfigure()).thenReturn(true);
        when(fiches.fiche(visite)).thenReturn(fiche());
        when(fiches.pdf(any(FicheSoin.class))).thenReturn(new byte[]{1, 2, 3});
        when(openWa.envoyerTexte(eq("21622333444"), anyString())).thenReturn(true);
        when(openWa.envoyerDocument(eq("21622333444"), any(), eq("fiche-soin-VIS-2026-0012.pdf"), anyString())).thenReturn(true);

        boolean envoye = new WhatsAppNotifier("", openWa, fiches).envoyer(visite);

        assertThat(envoye).isTrue();
        verify(openWa).envoyerDocument(eq("21622333444"), eq(new byte[]{1, 2, 3}), eq("fiche-soin-VIS-2026-0012.pdf"), anyString());
    }

    @Test
    void rienDeConfigure_pasDEnvoiAutomatique() {
        when(openWa.estConfigure()).thenReturn(false);

        assertThat(new WhatsAppNotifier("", openWa, fiches).envoyer(visite)).isFalse();
        verify(openWa, never()).envoyerTexte(anyString(), anyString());
    }

    @Test
    void messageAvecLeNomDuPatientEtLaPharmacie() {
        when(openWa.estConfigure()).thenReturn(true);

        String message = new WhatsAppNotifier("", openWa, fiches).message(fiche());

        assertThat(message).contains("Ahmed Ben Ali", "Injection - Insuline rapide (10 UI)", "Pharmacie Centrale",
                "VIS-2026-0012", "fiche de soin PDF");
    }

    @Test
    void numeroTunisienSansIndicatif() {
        assertThat(WhatsAppNotifier.numeroInternational("22 333 444")).isEqualTo("21622333444");
        assertThat(WhatsAppNotifier.numeroInternational("+216 22 333 444")).isEqualTo("21622333444");
    }
}
