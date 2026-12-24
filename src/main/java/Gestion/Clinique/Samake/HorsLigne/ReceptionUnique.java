package Gestion.Clinique.Samake.HorsLigne;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.webmvc.autoconfigure.WebMvcRegistrations;
import org.springframework.core.io.InputStreamSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.ServletInvocableHandlerMethod;
import tools.jackson.databind.ObjectMapper;

/**
 * Courant coupé au serveur en plein travail : une saisie et la preuve qu'elle a été reçue s'enregistrent dans la même transaction,
 * toutes les deux ou aucune. Notée après coup, la preuve pouvait manquer, et la saisie renvoyée par le poste se faisait deux fois.
 */
@Component
class ReceptionUnique implements WebMvcRegistrations {
    /** Saisie avec clé en cours de traitement ; {@code notee} quand sa réponse est déjà gardée avec elle. */
    static final class Reception {
        final String cle;
        final Long utilisateur;
        final String chemin;
        boolean notee;

        Reception(String cle, Long utilisateur, String chemin) {
            this.cle = cle;
            this.utilisateur = utilisateur;
            this.chemin = chemin;
        }
    }

    static final ThreadLocal<Reception> EN_COURS = new ThreadLocal<>();
    private final ObjectProvider<RequeteIdempotenteRepository> requetes;
    private final ObjectProvider<PlatformTransactionManager> transactions;
    private final ObjectProvider<ObjectMapper> json;

    ReceptionUnique(ObjectProvider<RequeteIdempotenteRepository> requetes, ObjectProvider<PlatformTransactionManager> transactions, ObjectProvider<ObjectMapper> json) {
        this.requetes = requetes;
        this.transactions = transactions;
        this.json = json;
    }

    @Override
    public RequestMappingHandlerAdapter getRequestMappingHandlerAdapter() {
        return new RequestMappingHandlerAdapter() {
            @Override
            protected ServletInvocableHandlerMethod createInvocableHandlerMethod(HandlerMethod methode) {
                return new ServletInvocableHandlerMethod(methode) {
                    @Override
                    protected Object doInvoke(Object... valeurs) throws Exception {
                        Reception reception = EN_COURS.get();
                        if (reception == null) return super.doInvoke(valeurs);
                        PlatformTransactionManager transaction = transactions.getObject();
                        TransactionStatus etat = transaction.getTransaction(new DefaultTransactionDefinition());
                        Object retour;
                        try {
                            retour = super.doInvoke(valeurs);
                            if (!noter(reception, retour, getResponseStatus())) etat.setRollbackOnly();
                        } catch (Throwable e) {
                            try {
                                transaction.rollback(etat);
                            } catch (RuntimeException annulation) {
                                e.addSuppressed(annulation);
                            }
                            throw e;
                        }
                        transaction.commit(etat);
                        return retour;
                    }
                };
            }
        };
    }

    /** Faux pour un refus : rien n'est gardé, « Réessayer » doit repasser pour de vrai une fois la cause corrigée. */
    private boolean noter(Reception r, Object retour, HttpStatusCode annonce) {
        HttpStatusCode statut = retour instanceof ResponseEntity<?> e ? e.getStatusCode() : annonce == null ? HttpStatus.OK : annonce;
        if (!statut.is2xxSuccessful()) return false;
        Object corps = retour instanceof ResponseEntity<?> e ? e.getBody() : retour;
        // Texte ou fichier : le filtre garde la réponse telle qu'elle est partie.
        if (corps instanceof CharSequence || corps instanceof byte[] || corps instanceof InputStreamSource) return true;
        RequeteIdempotenteRepository table = requetes.getObject();
        table.flush();
        try {
            table.saveAndFlush(new RequeteIdempotente(r.cle, r.utilisateur, r.chemin, statut.value(), corps == null ? null : "application/json",
                corps == null ? null : json.getObject().writeValueAsString(corps)));
        } catch (DataIntegrityViolationException dejaRecue) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Cette saisie est déjà en cours d’enregistrement.");
        }
        r.notee = true;
        return true;
    }
}
