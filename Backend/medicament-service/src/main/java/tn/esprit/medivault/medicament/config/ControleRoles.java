package tn.esprit.medivault.medicament.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tn.esprit.medivault.medicament.exceptions.AccesRefuseException;

/**
 * Qui a le droit de modifier le catalogue et les quotas : l'administrateur seulement.
 *
 * La Gateway lit le jeton Keycloak et transmet le rôle dans l'en-tête X-User-Role
 * (elle efface toujours celui envoyé par le client : il ne peut pas être falsifié).
 * - en-tête présent (appel venu de la Gateway) : POST / PUT / DELETE réservés à ADMIN, sinon 403 ;
 * - en-tête absent : appel interne d'un autre microservice (Feign via Eureka), il passe.
 * La lecture (GET) reste ouverte à tous les rôles connectés.
 * Le contrôle des ventes (sa propre pharmacie) est fait dans VenteController.
 */
@Configuration
public class ControleRoles implements WebMvcConfigurer, HandlerInterceptor {

    static final String ROLE = "X-User-Role";

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/medicaments-sensibles/**", "/api/attributions/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest requete, HttpServletResponse reponse, Object handler) {
        String methode = requete.getMethod();
        boolean ecriture = "POST".equals(methode) || "PUT".equals(methode) || "DELETE".equals(methode) || "PATCH".equals(methode);
        String role = Identite.role(requete.getHeader(ROLE));   // jeton Keycloak d'abord, sinon en-tête de la Gateway
        if (ecriture && role != null && !"ADMIN".equalsIgnoreCase(role.trim())) {
            throw new AccesRefuseException("Action réservée à l'administrateur : le catalogue et les quotas ne peuvent être modifiés que par lui.");
        }
        return true;
    }
}
