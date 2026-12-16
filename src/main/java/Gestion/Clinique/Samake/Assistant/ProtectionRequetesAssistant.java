package Gestion.Clinique.Samake.Assistant;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

/**
 * Garde-fous HTTP des routes {@code /api/assistant/*} : corps plafonné à 16 Ko (même sans Content-Length),
 * en-têtes de sécurité stricts et aucune mise en cache. Le CORS et l'authentification restent ceux de l'application.
 */
@Configuration
public class ProtectionRequetesAssistant {
    static final int CORPS_MAX = 16 * 1024;

    @Bean
    FilterRegistrationBean<Filter> filtreAssistant() {
        FilterRegistrationBean<Filter> bean = new FilterRegistrationBean<>((ServletRequest req, ServletResponse rep, FilterChain chaine) -> {
            HttpServletRequest requete = (HttpServletRequest) req;
            HttpServletResponse reponse = (HttpServletResponse) rep;
            reponse.setHeader("Cache-Control", "no-store");
            reponse.setHeader("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'");
            reponse.setHeader("Referrer-Policy", "no-referrer");
            reponse.setHeader("X-Content-Type-Options", "nosniff");
            if (requete.getContentLengthLong() > CORPS_MAX) {
                reponse.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
                reponse.setContentType("application/json;charset=UTF-8");
                reponse.getWriter().write("{\"erreur\":\"Requête trop volumineuse.\"}");
                return;
            }
            chaine.doFilter(new CorpsPlafonne(requete), rep);
        });
        bean.addUrlPatterns("/api/assistant/*");
        bean.setName("protectionAssistant");
        return bean;
    }

    /** Lit le corps en coupant au-delà de {@link #CORPS_MAX} octets : la lecture JSON échoue alors proprement (400). */
    static final class CorpsPlafonne extends HttpServletRequestWrapper {
        CorpsPlafonne(HttpServletRequest requete) { super(requete); }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            ServletInputStream source = super.getInputStream();
            return new ServletInputStream() {
                private int lus;

                @Override public int read() throws IOException {
                    int octet = source.read();
                    if (octet >= 0 && ++lus > CORPS_MAX) throw new IOException("Corps de requête trop volumineux");
                    return octet;
                }
                @Override public int read(byte[] b, int off, int len) throws IOException {
                    int n = source.read(b, off, len);
                    if (n > 0 && (lus += n) > CORPS_MAX) throw new IOException("Corps de requête trop volumineux");
                    return n;
                }
                @Override public boolean isFinished() { return source.isFinished(); }
                @Override public boolean isReady() { return source.isReady(); }
                @Override public void setReadListener(ReadListener l) { source.setReadListener(l); }
            };
        }
    }
}
