package Gestion.Clinique.Samake.Hospitalisation;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/** Renvoie aux écrans d’hospitalisation des messages d'erreur lisibles ({@code detail}). */
@org.springframework.core.annotation.Order(0)
@RestControllerAdvice(assignableTypes = HospitalisationController.class)
public class ErreursHospitalisation {
    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) {
        return exception.getBody();
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail illisible() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies.");
    }
}
