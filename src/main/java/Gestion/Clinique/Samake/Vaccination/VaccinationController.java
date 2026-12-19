package Gestion.Clinique.Samake.Vaccination;

import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.config.Acces;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;

/** Vaccination (PEV) : calendrier, carnet de l'enfant, doses, enfants à relancer et chiffres du mois. */
@Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
@RestController
@RequestMapping("/api/vaccination")
public class VaccinationController {
    private final VaccinationService service;

    public VaccinationController(VaccinationService service) { this.service = service; }

    @GetMapping("/calendrier")
    public List<VaccinPlanifie> calendrier() { return service.calendrier(); }

    @PutMapping("/calendrier/{id}")
    public VaccinPlanifie regler(@PathVariable Long id, @RequestBody VaccinationService.ReglageVaccin reglage) { return service.regler(id, reglage); }

    @GetMapping("/patients/{id}/carnet")
    public VaccinationService.Carnet carnet(@PathVariable Long id) { return service.carnet(id); }

    @PostMapping("/patients/{id}/doses")
    public VaccinationService.Carnet enregistrer(@PathVariable Long id, @RequestBody VaccinationService.SaisieDose saisie,
                                                 @AuthenticationPrincipal Utilisateur moi) {
        return service.enregistrer(id, saisie, moi);
    }

    public record Annulation(String motif) {}

    @PostMapping("/doses/{id}/annuler")
    public VaccinationService.Carnet annuler(@PathVariable Long id, @RequestBody Annulation a) { return service.annuler(id, a == null ? null : a.motif()); }

    @PostMapping("/patients/{id}/relances")
    public VaccinationService.Carnet relancer(@PathVariable Long id, @RequestBody VaccinationService.SaisieRelance saisie,
                                              @AuthenticationPrincipal Utilisateur moi) {
        return service.relancer(id, saisie, moi);
    }

    @GetMapping("/suivi")
    public VaccinationService.Suivi suivi(@RequestParam(defaultValue = "RETARD") VaccinationService.Filtre filtre,
                                          @RequestParam(defaultValue = "") String recherche) {
        return service.suivi(filtre, recherche);
    }

    @GetMapping("/tableau")
    public VaccinationService.TableauMois tableau(@RequestParam(required = false) String mois) {
        try {
            return service.tableau(mois == null || mois.isBlank() ? null : YearMonth.parse(mois));
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mois invalide (format AAAA-MM).");
        }
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) { return exception.getBody(); }

    @ExceptionHandler({HttpMessageNotReadableException.class, IllegalArgumentException.class})
    public ProblemDetail illisible(Exception exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies.");
    }
}
