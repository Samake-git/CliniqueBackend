package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.ClinicAuditEngine.Diagnostic;
import Gestion.Clinique.Samake.Assistant.ClinicAuditEngine.Guide;
import Gestion.Clinique.Samake.Assistant.ClinicAuditEngine.Question;
import Gestion.Clinique.Samake.Assistant.Dialogue.Demande;
import Gestion.Clinique.Samake.Assistant.Dialogue.Reponse;
import Gestion.Clinique.Samake.config.Acces;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * API de l'assistant. Toutes les routes exigent un compte du personnel authentifié et un abonnement actif ;
 * audit, guide et statistiques sont réservés à la direction (contrôlé ici ET dans {@code Security}).
 * Les erreurs renvoient un message court, sans pile d'appels ni détail technique.
 */
@RestController
@RequestMapping("/api/assistant")
@Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
@RequiredArgsConstructor
public class AssistantController {
    private static final Logger LOG = LoggerFactory.getLogger(AssistantController.class);

    private final AssistantService assistant;

    @PostMapping("/message")
    public Reponse message(@RequestBody(required = false) Demande demande) {
        return assistant.traiter(demande);
    }

    /** « Mauvaise réponse » : compté dans les statistiques de la direction, sans le texte de la conversation. */
    @PostMapping("/avis")
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
    public void avis(@RequestBody(required = false) AssistantService.Avis avis) { assistant.avis(avis); }

    /** Déconnexion : la conversation en cours est oubliée tout de suite. */
    @PostMapping("/oublier")
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
    public void oublier() { assistant.oublier(); }

    @GetMapping("/audit/questions")
    public List<Question> questions() { return assistant.questionsAudit(); }

    public record DemandeAudit(Map<String, String> reponses) {}

    @PostMapping("/audit")
    public Diagnostic audit(@RequestBody(required = false) DemandeAudit demande) {
        return assistant.audit(demande == null ? Map.of() : demande.reponses());
    }

    @GetMapping("/guide")
    public Guide guide() { return assistant.guide(); }

    @GetMapping("/statistiques")
    public Map<String, Object> statistiques(@RequestParam(defaultValue = "30") int jours) { return assistant.statistiques(jours); }

    @ExceptionHandler(EntityExtractor.EntreeInvalide.class)
    ResponseEntity<Map<String, String>> entreeInvalide(EntityExtractor.EntreeInvalide e) {
        return erreur(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, HttpMediaTypeNotSupportedException.class, IllegalArgumentException.class})
    ResponseEntity<Map<String, String>> malForme(Exception e) {
        return erreur(HttpStatus.BAD_REQUEST, "Requête mal formée.");
    }

    @ExceptionHandler(AssistantService.TropDeRequetes.class)
    ResponseEntity<Map<String, String>> tropDeRequetes(AssistantService.TropDeRequetes e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "60").body(Map.of("erreur", e.getMessage()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Map<String, String>> refuse(AccessDeniedException e) {
        return erreur(HttpStatus.FORBIDDEN, e.getMessage());
    }

    @ExceptionHandler(AssistantService.EchecAssistant.class)
    ResponseEntity<Map<String, String>> echec(AssistantService.EchecAssistant e) {
        return erreur(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> inattendue(Exception e) {
        LOG.warn("assistant : erreur inattendue {}", e.getClass().getSimpleName());
        return erreur(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur interne. Rien n'a été enregistré.");
    }

    private static ResponseEntity<Map<String, String>> erreur(HttpStatus statut, String message) {
        return ResponseEntity.status(statut).body(Map.of("erreur", message));
    }
}
