package Gestion.Clinique.Samake.Controlleur;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/**
 * Message lisible ({@code detail}) pour tous les écrans. Sans lui, seuls quelques modules expliquaient leurs refus ;
 * ailleurs l'utilisateur lisait « Réessayez » alors que le serveur savait dire pourquoi. Les modules qui ont leur
 * propre traduction passent avant celle-ci.
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class ErreursLisibles {
    private static final org.slf4j.Logger PANNES = org.slf4j.LoggerFactory.getLogger(ErreursLisibles.class);

    /** Panne imprévue : le détail technique va dans le journal du serveur, l'écran reçoit une phrase simple. */
    static org.springframework.http.ResponseEntity<String> panne(String quoi, Exception e) {
        if (e instanceof RuntimeException arret && Gestion.Clinique.Samake.HorsLigne.BaseArretee.enCause(e)) throw arret;
        PANNES.error(quoi, e);
        return org.springframework.http.ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(quoi + " Réessayez ; si cela continue, prévenez la personne qui s’occupe du logiciel.");
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) {
        return exception.getBody();
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail illisible() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies.");
    }

    /** Fiche encore utilisée ailleurs, ou enregistrée deux fois : la base refuse, l'écran doit le dire simplement. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail dejaUtilise() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Cet élément est déjà utilisé ailleurs ou existe déjà : l’opération n’a pas été faite.");
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ProblemDetail fichierTropLourd() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE, "Ce fichier est trop lourd. Choisissez-en un plus petit.");
    }

    @ExceptionHandler({org.springframework.web.multipart.support.MissingServletRequestPartException.class, org.springframework.web.multipart.MultipartException.class})
    public ProblemDetail fichierManquant() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Choisissez un fichier.");
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ProblemDetail manquant(MissingServletRequestParameterException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Information manquante : " + exception.getParameterName() + ".");
    }
}
