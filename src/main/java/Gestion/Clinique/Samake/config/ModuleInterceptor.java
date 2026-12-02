package Gestion.Clinique.Samake.config;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Service.StructureAccess;
import jakarta.servlet.http.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.security.core.context.SecurityContextHolder;

@Component
@RequiredArgsConstructor
public class ModuleInterceptor implements HandlerInterceptor {
    private final StructureAccess access;
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        Object mapping = request.getAttribute(org.springframework.web.servlet.HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String path = (mapping == null ? request.getServletPath() : mapping.toString()).toLowerCase(java.util.Locale.ROOT);
        if (path.startsWith("/api/auth/") || path.startsWith("/api/plateforme/")) return true;
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) return true;
        if (authentication.getPrincipal() instanceof Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal) {
            response.sendError(403);
            return false;
        }
        if (!path.startsWith("/api/") || path.equals("/api/structure") || path.startsWith("/api/structure/")) return true;
        ModuleStructure module = null;
        if (path.contains("analyse") || path.contains("laboratoire") || path.contains("laborantin") || path.contains("resultat")) module = ModuleStructure.LABORATOIRE;
        else if (path.contains("pharmacie")) module = ModuleStructure.PHARMACIE;
        else if (path.contains("rendezvous") || path.contains("emploisdutemps")) module = ModuleStructure.RENDEZ_VOUS;
        else if (path.contains("motifconsultation") || path.contains("ticket") || path.contains("caisse") || path.contains("payement") || path.contains("triage")) module = ModuleStructure.ACCUEIL;
        else if (path.contains("consultation") || path.contains("prescription")) module = ModuleStructure.CONSULTATIONS;
        var structure = access.current();
        boolean finance = path.contains("/caisse/") || path.contains("/payer/") || path.contains("/payement/");
        if (!structure.moduleActif(module) || finance && !structure.moduleActif(ModuleStructure.ACCUEIL)) {
            response.sendError(403, "Module indisponible pour cette structure");
            return false;
        }
        return true;
    }
}
