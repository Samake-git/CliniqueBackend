package Gestion.Clinique.Samake.SecurityConfig;

import Gestion.Clinique.Samake.Service.UtilisateurService;
import Gestion.Clinique.Samake.Model.Utilisateur;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.AllArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@AllArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtUtile jwtUtile;
    private final UtilisateurService utilisateurService;
    private final PlatformIdentity plateforme;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        StructureContext.clear();
        try {
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.regionMatches(true, 0, "Bearer ", 0, 7)
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            authenticate(authHeader.substring(7), request);
        }
        var current = SecurityContextHolder.getContext().getAuthentication();
        if (current != null && current.isAuthenticated()
                && current.getPrincipal() instanceof Gestion.Clinique.Samake.Model.Utilisateur user
                && user.getTenantId() != null && user.getTenantId() > 0) {
            StructureContext.set(user.getTenantId());
            if (user.doitChangerMotDePasse() && !autoriseAvantChangement(request)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType("application/problem+json;charset=UTF-8");
                response.getWriter().write("{\"status\":403,\"code\":\"MOT_DE_PASSE_PROVISOIRE\",\"detail\":"
                        + "\"Changez d’abord votre mot de passe provisoire.\"}");
                return;
            }
        }
            filterChain.doFilter(request, response);
        } finally {
            StructureContext.clear();
        }
    }

    /** Ce qu'un compte au mot de passe provisoire peut appeler : changer son mot de passe et lire l'établissement. */
    private static boolean autoriseAvantChangement(HttpServletRequest request) {
        String chemin = request.getRequestURI();
        return java.util.Set.of("/api/patient/session", "/api/auth/mot-de-passe",
                "/api/auth/permissions", "/api/auth/logout", "/api/auth/login", "/api/structure/logo").contains(chemin);
    }

    private void authenticate(String jwtToken, HttpServletRequest request) {
        try {
            var jeton = jwtUtile.lire(jwtToken);
            String userEmail = jeton.getSubject();
            if (userEmail == null) {
                return;
            }

            var details = userEmail.startsWith("plateforme:") ? plateforme.resolve(userEmail)
                : utilisateurService.loadUserByUsername(userEmail);
            if (!(details instanceof Utilisateur userDetails) || !userDetails.isEnabled() || !jwtUtile.isTokenValid(jeton, userDetails)) {
                return;
            }

            SecurityContext context = SecurityContextHolder.createEmptyContext();
            UsernamePasswordAuthenticationToken token = UsernamePasswordAuthenticationToken.authenticated(
                    userDetails, null, userDetails.getAuthorities());
            token.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            context.setAuthentication(token);
            SecurityContextHolder.setContext(context);
        } catch (JwtException | IllegalArgumentException | UsernameNotFoundException ignored) {
            // An invalid token leaves the request anonymous.
        }
    }
}
