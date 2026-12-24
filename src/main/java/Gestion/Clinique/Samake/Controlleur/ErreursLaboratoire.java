package Gestion.Clinique.Samake.Controlleur;

import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@org.springframework.core.annotation.Order(0)
@RestControllerAdvice(assignableTypes = {DemandesLaboratoireController.class, ReferencesLaboratoireController.class,
        SuivisCritiquesController.class, ResultatsPatientController.class, OrdonnanceController.class})
public class ErreursLaboratoire {
    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) {
        return exception.getBody();
    }
}
