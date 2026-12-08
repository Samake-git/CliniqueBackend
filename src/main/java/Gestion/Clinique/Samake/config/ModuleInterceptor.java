package Gestion.Clinique.Samake.config;

import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal;
import Gestion.Clinique.Samake.Service.StructureAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Contrôle d'abonnement : chaque route déclare explicitement le module payant qu'elle consomme
 * ({@link ModuleRequis}) ou son périmètre hors module ({@link Acces}). Une route non déclarée est refusée.
 */
@Component
@RequiredArgsConstructor
public class ModuleInterceptor implements HandlerInterceptor {
    private static final Logger LOG = LoggerFactory.getLogger(ModuleInterceptor.class);
    private final StructureAccess access;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod methode)) return true;
        if (estRouteDuFramework(methode)) return true;
        var regle = RegleAcces.de(methode);
        if (regle.isEmpty()) {
            LOG.error("Route sans module déclaré, accès refusé : {}#{}", methode.getBeanType().getSimpleName(), methode.getMethod().getName());
            response.sendError(403, "Route non déclarée");
            return false;
        }
        Acces.Perimetre perimetre = regle.get().perimetre();
        if (perimetre == Acces.Perimetre.PUBLIC || perimetre == Acces.Perimetre.PLATEFORME) return true;
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) return true;
        if (authentication.getPrincipal() instanceof PlatformPrincipal) {
            response.sendError(403);
            return false;
        }
        if (perimetre == Acces.Perimetre.STRUCTURE) return true;
        Structure structure = access.current();
        boolean autorise = perimetre == Acces.Perimetre.ABONNEMENT_ACTIF
            ? structure.moduleActif(null)
            : regle.get().modules().stream().allMatch(structure::moduleActif);
        if (!autorise) {
            response.sendError(403, "Module indisponible pour cette structure");
            return false;
        }
        return true;
    }

    /** Routes fournies par Spring (page /error) : elles ne consomment aucun module. */
    public static boolean estRouteDuFramework(HandlerMethod methode) {
        return methode.getBeanType().getName().startsWith("org.springframework.");
    }
}
