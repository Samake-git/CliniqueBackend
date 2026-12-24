package Gestion.Clinique.Samake.HorsLigne;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLRecoverableException;
import java.sql.SQLTransientConnectionException;

/**
 * Base de données arrêtée ou en train de redémarrer : réponse 504, que les écrans traitent comme un serveur arrêté. La saisie est
 * gardée sur le poste puis renvoyée, et les dernières données restent lisibles, au lieu d'une « erreur 500 » et d'un travail à refaire.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class BaseArretee extends OncePerRequestFilter {
    private static final Logger LOG = LoggerFactory.getLogger(BaseArretee.class);

    @Override
    protected void doFilterInternal(HttpServletRequest requete, HttpServletResponse reponse, FilterChain suite) throws ServletException, IOException {
        try {
            suite.doFilter(requete, reponse);
        } catch (ServletException | RuntimeException e) {
            if (reponse.isCommitted() || !enCause(e)) throw e;
            LOG.warn("Base de données injoignable pendant {} {}", requete.getMethod(), requete.getRequestURI());
            reponse.resetBuffer();
            reponse.setStatus(HttpServletResponse.SC_GATEWAY_TIMEOUT);
            reponse.setContentType("application/problem+json;charset=UTF-8");
            reponse.getWriter().write("{\"status\":504,\"detail\":\"Le serveur redémarre. Réessayez dans une minute.\"}");
        }
    }

    /** Connexion perdue, refusée ou introuvable (08…), base qui s'arrête ou démarre (57P0…). */
    public static boolean enCause(Throwable e) {
        for (int i = 0; e != null && i < 15; e = e.getCause(), i++) {
            if (e instanceof SQLTransientConnectionException || e instanceof SQLNonTransientConnectionException || e instanceof SQLRecoverableException) return true;
            if (!(e instanceof SQLException s)) continue;
            String code = s.getSQLState();
            // La connexion rompue est aussitôt retirée ; annuler la transaction dit alors seulement « Connection is closed ».
            if (code == null ? "Connection is closed".equals(s.getMessage()) : code.startsWith("08") || code.startsWith("57P0")) return true;
        }
        return false;
    }
}
