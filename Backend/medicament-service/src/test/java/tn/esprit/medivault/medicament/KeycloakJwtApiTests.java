package tn.esprit.medivault.medicament;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tn.esprit.medivault.medicament.config.SecurityConfig;
import tn.esprit.medivault.medicament.entities.Categorie;
import tn.esprit.medivault.medicament.entities.MedicamentSensible;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Keycloak activé : le service vérifie lui-même le jeton JWT, et le rôle vient du jeton
@TestPropertySource(properties = {"medivault.security.enabled=true",
        "spring.datasource.url=jdbc:h2:mem:medicament_jwt_test;DB_CLOSE_DELAY=-1"})   // base à part : autre contexte Spring
class KeycloakJwtApiTests extends ApiTestBase {

    private static RequestPostProcessor jeton(String role) {
        return jwt().jwt(j -> j.claim("realm_access", Map.of("roles", List.of(role))))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Test
    void sansJetonLaLectureEstRefusee() throws Exception {
        mvc.perform(get("/api/medicaments-sensibles")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/attributions")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/ventes")).andExpect(status().isUnauthorized());
        // même avec un faux en-tête de rôle : sans jeton, rien
        mvc.perform(get("/api/medicaments-sensibles").header("X-User-Role", "ADMIN")).andExpect(status().isUnauthorized());
    }

    @Test
    void avecUnJetonValideLaLectureMarche() throws Exception {
        mvc.perform(get("/api/medicaments-sensibles").with(jeton("PATIENT"))).andExpect(status().isOk());
        mvc.perform(get("/api/attributions").with(jeton("PHARMACIEN"))).andExpect(status().isOk());
    }

    @Test
    void leRoleVientDuJetonPasDeLEnTete() throws Exception {
        // un pharmacien qui ajoute « X-User-Role: ADMIN » reste un pharmacien
        mvc.perform(post("/api/medicaments-sensibles").with(jeton("PHARMACIEN")).header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"nomCommercial":"Xanax 0,5 mg","dci":"Alprazolam","categorie":"PSYCHOTROPE",
                                 "description":"Anxiolytique","precautions":"Pas d'alcool"}"""))
                .andExpect(status().isForbidden());
        assertEquals(0, medicaments.count());
        mvc.perform(post("/api/medicaments-sensibles").with(jeton("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"nomCommercial":"Xanax 0,5 mg","dci":"Alprazolam","categorie":"PSYCHOTROPE",
                                 "description":"Anxiolytique","precautions":"Pas d'alcool"}"""))
                .andExpect(status().isCreated());
    }

    @Test
    void venteAvecJetonPharmacienEtAppelInterneSansJeton() throws Exception {
        MedicamentSensible m = medicament("Subutex 8 mg", Categorie.STUPEFIANT);
        quota("pharmacie-centrale", m, 50);
        // un admin (jeton) ne vend pas, même avec un faux rôle PHARMACIEN dans l'en-tête
        mvc.perform(post("/api/ventes").with(jeton("ADMIN")).header("X-User-Role", "PHARMACIEN").header("X-User-Id", "pharmacie-centrale")
                        .contentType(MediaType.APPLICATION_JSON).content(json("pharmacie-centrale", "ORD-2026-0101", m.getId(), 1)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/ventes").with(jeton("PHARMACIEN")).header("X-User-Id", "pharmacie-centrale")
                        .contentType(MediaType.APPLICATION_JSON).content(json("pharmacie-centrale", "ORD-2026-0101", m.getId(), 1)))
                .andExpect(status().isCreated());
        // soin-domicile-service (Feign, sans jeton) peut toujours déclarer la vente d'une injection
        mvc.perform(post("/api/ventes")
                        .contentType(MediaType.APPLICATION_JSON).content(json("pharmacie-centrale", "ORD-2026-0102", m.getId(), 1)))
                .andExpect(status().isCreated());
        assertEquals(2, ventes.count());
    }

    @Test
    void santeEtDocumentationRestentOuvertes() throws Exception {
        // pas de jeton demandé (pendant les tests la santé peut être DOWN : RabbitMQ absent)
        mvc.perform(get("/actuator/health")).andExpect(r -> assertNotEquals(401, r.getResponse().getStatus()));
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    void lesRolesSontLusDansRealmAccess() {
        Jwt j = Jwt.withTokenValue("x").header("alg", "RS256")
                .claim("realm_access", Map.of("roles", List.of("PHARMACIEN", "offline_access", "uma_authorization"))).build();
        List<String> roles = SecurityConfig.rolesDuJeton().convert(j).getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
        assertEquals(List.of("ROLE_PHARMACIEN"), roles);
    }
}
