package Gestion.Clinique.Samake.HorsLigne;

import Gestion.Clinique.Samake.Model.Utilisateur;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

/**
 * Travail pendant les coupures : le navigateur garde les saisies faites hors connexion et les envoie au retour, chacune
 * avec une clé unique ({@code Idempotency-Key}) et l'heure réelle de la saisie ({@code X-Saisi-Le}). Si la même clé
 * revient (réseau coupé pendant la réponse, double envoi), on renvoie la réponse déjà donnée sans rien refaire.
 */
@Configuration
public class IdempotenceConfig {
    private static final Pattern CLE = Pattern.compile("[A-Za-z0-9-]{16,64}");
    private static final int CORPS_MAX = 512 * 1024;
    private final RequeteIdempotenteRepository requetes;

    public IdempotenceConfig(RequeteIdempotenteRepository requetes) { this.requetes = requetes; }

    @Bean
    FilterRegistrationBean<Filter> filtreIdempotence() {
        FilterRegistrationBean<Filter> bean = new FilterRegistrationBean<>((ServletRequest req, ServletResponse rep, FilterChain chaine) -> {
            HttpServletRequest requete = (HttpServletRequest) req;
            HttpServletResponse reponse = (HttpServletResponse) rep;
            String cle = requete.getHeader("Idempotency-Key");
            Instant saisiLe = heure(requete.getHeader("X-Saisi-Le"));
            if (!"POST".equals(requete.getMethod()) || cle == null) {
                executer(chaine, req, rep, saisiLe);
                return;
            }
            Long utilisateur = utilisateur();
            if (!CLE.matcher(cle).matches() || utilisateur == null) {
                executer(chaine, req, rep, saisiLe);
                return;
            }
            String chemin = requete.getRequestURI();
            var deja = requetes.findByCleAndUtilisateurId(cle, utilisateur);
            if (deja.isPresent()) {
                RequeteIdempotente r = deja.get();
                if (!r.getChemin().equals(chemin)) {
                    reponse.setStatus(422);
                    reponse.setContentType("application/problem+json;charset=UTF-8");
                    reponse.getWriter().write("{\"detail\":\"Cette clé a déjà servi pour une autre saisie.\"}");
                    return;
                }
                reponse.setStatus(r.getStatut());
                reponse.setHeader("Idempotent-Replay", "true");
                if (r.getTypeContenu() != null) reponse.setContentType(r.getTypeContenu());
                if (r.getCorps() != null) reponse.getOutputStream().write(r.getCorps().getBytes(StandardCharsets.UTF_8));
                return;
            }
            ContentCachingResponseWrapper copie = new ContentCachingResponseWrapper(reponse);
            try {
                executer(chaine, req, copie, saisiLe);
            } finally {
                int statut = copie.getStatus();
                // On garde les réponses définitives (succès ou refus métier) ; pas les erreurs passagères du serveur.
                if (statut < 500 && statut != 401 && statut != 403 && statut != 429) {
                    byte[] corps = copie.getContentAsByteArray();
                    try {
                        // Les clés servent à absorber les renvois au retour de la connexion : 7 jours suffisent.
                        if (java.util.concurrent.ThreadLocalRandom.current().nextInt(200) == 0) requetes.purger(Instant.now().minus(Duration.ofDays(7)));
                        requetes.save(new RequeteIdempotente(cle, utilisateur, chemin, statut, copie.getContentType(),
                            corps.length > CORPS_MAX ? null : new String(corps, StandardCharsets.UTF_8)));
                    } catch (DataIntegrityViolationException concurrente) {
                        // la même clé est arrivée deux fois en même temps : la première réponse est déjà gardée
                    }
                }
                copie.copyBodyToResponse();
            }
        });
        bean.addUrlPatterns("/api/*");
        bean.setName("idempotence");
        bean.setOrder(Ordered.LOWEST_PRECEDENCE - 10);
        return bean;
    }

    private static void executer(FilterChain chaine, ServletRequest req, ServletResponse rep, Instant saisiLe) throws java.io.IOException, jakarta.servlet.ServletException {
        if (saisiLe != null) SaisieHorsLigne.poser(saisiLe);
        try {
            chaine.doFilter(req, rep);
        } finally {
            SaisieHorsLigne.effacer();
        }
    }

    private static Instant heure(String v) {
        if (v == null || v.isBlank()) return null;
        try { return Instant.parse(v.strip()); } catch (DateTimeParseException e) { return null; }
    }

    private static Long utilisateur() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getPrincipal() instanceof Utilisateur u ? u.getId() : null;
    }

}
