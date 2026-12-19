package Gestion.Clinique.Samake.Rapport;

import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.config.Acces;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;

/** Rapport mensuel d'activités (RMA) pour le district : consultation, validation, transmission, exports CSV et DHIS2. */
@Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
@RestController
@RequestMapping("/api/rapports")
public class RapportController {
    private final RapportService service;

    public RapportController(RapportService service) { this.service = service; }

    @GetMapping("/mensuel")
    public RapportService.Rapport rapport(@RequestParam(required = false) String mois) { return service.rapport(mois == null || mois.isBlank() ? null : mois(mois)); }

    @GetMapping("/mensuel/historique")
    public List<RapportService.Resume> historique() { return service.historique(); }

    public record Note(String commentaire) {}

    @PostMapping("/mensuel/{mois}/valider")
    public RapportService.Rapport valider(@PathVariable String mois, @RequestBody(required = false) Note n, @AuthenticationPrincipal Utilisateur moi) {
        return service.valider(mois(mois), n == null ? null : n.commentaire(), moi);
    }

    @PostMapping("/mensuel/{mois}/transmis")
    public RapportService.Rapport transmis(@PathVariable String mois, @AuthenticationPrincipal Utilisateur moi) { return service.transmis(mois(mois), moi); }

    @PostMapping("/mensuel/{mois}/rouvrir")
    public RapportService.Rapport rouvrir(@PathVariable String mois, @RequestBody Note n) { return service.rouvrir(mois(mois), n == null ? null : n.commentaire()); }

    @GetMapping("/mensuel/{mois}/csv")
    public ResponseEntity<byte[]> csv(@PathVariable String mois) {
        YearMonth m = mois(mois);
        return ResponseEntity.ok().contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("RMA-" + m + ".csv").build().toString())
            .body(service.csv(m).getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/mensuel/{mois}/dhis2")
    public RapportService.DataValueSet dhis2(@PathVariable String mois) { return service.dhis2(mois(mois)); }

    @GetMapping("/parametres")
    public RapportService.Parametres parametres() { return service.parametres(); }

    @PutMapping("/parametres")
    public RapportService.Parametres enregistrer(@RequestBody RapportService.Parametres p) { return service.enregistrer(p); }

    private static YearMonth mois(String m) {
        try { return YearMonth.parse(m); } catch (DateTimeParseException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mois invalide (format AAAA-MM)."); }
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) { return exception.getBody(); }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail illisible(Exception exception) { return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies."); }
}
