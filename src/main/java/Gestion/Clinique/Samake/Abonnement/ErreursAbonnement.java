package Gestion.Clinique.Samake.Abonnement;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

/** Renvoie aux écrans d'abonnement des messages d'erreur lisibles ({@code detail}). */
@org.springframework.core.annotation.Order(0)
@RestControllerAdvice(assignableTypes = {AbonnementController.class, PlateformeAbonnementController.class,
    NotificationPaiementController.class})
public class ErreursAbonnement {
    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) {
        return exception.getBody();
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ProblemDetail concurrence() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "L’abonnement vient d’être modifié. Actualisez la page.");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail parametre() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Paramètre invalide.");
    }
}
