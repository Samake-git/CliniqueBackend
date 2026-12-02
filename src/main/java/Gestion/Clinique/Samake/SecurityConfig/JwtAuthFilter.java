package Gestion.Clinique.Samake.SecurityConfig;

import Gestion.Clinique.Samake.Service.UtilisateurService;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.AllArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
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
        }
            filterChain.doFilter(request, response);
        } finally {
            StructureContext.clear();
        }
    }

    private void authenticate(String jwtToken, HttpServletRequest request) {
        try {
            String userEmail = jwtUtile.extractUsername(jwtToken);
            if (userEmail == null) {
                return;
            }

            UserDetails userDetails = userEmail.startsWith("plateforme:") ? plateforme.resolve(userEmail)
                : utilisateurService.loadUserByUsername(userEmail);
            if (userDetails == null) return;
            if (!userDetails.isEnabled() || !jwtUtile.isTokenValid(jwtToken, userDetails)) {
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
