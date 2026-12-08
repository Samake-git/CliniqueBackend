package Gestion.Clinique.Samake.Reeducation;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Reeducation.ReeducationService.*;
import Gestion.Clinique.Samake.Service.FacturationService;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

@ModuleRequis(ModuleStructure.REEDUCATION)
@RestController
@RequestMapping("/api/reeducation")
public class ReeducationController {
    private final ReeducationService reeducation;

    public ReeducationController(ReeducationService reeducation) { this.reeducation = reeducation; }

    @GetMapping("/tableau")
    public Tableau tableau() { return reeducation.tableau(); }

    @GetMapping("/references")
    public References references() { return reeducation.references(); }

    @GetMapping("/therapeutes")
    public List<Therapeute> therapeutes() { return reeducation.therapeutes(); }

    @GetMapping("/planning")
    public List<SeanceDuJour> planning(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate jour,
                                       @RequestParam(required = false) Long therapeute) {
        return reeducation.planningDu(jour, therapeute);
    }

    @GetMapping("/programmes")
    public ListeProgrammes programmes(@RequestParam(required = false) ProgrammeReeducation.Statut statut,
                                      @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page) {
        return reeducation.rechercher(statut, q, page);
    }

    @GetMapping("/programmes/{id}")
    public Dossier dossier(@PathVariable Long id) { return reeducation.dossier(id); }

    @GetMapping("/patients/{id}/programmes")
    public List<Resume> duPatient(@PathVariable Long id) { return reeducation.duPatient(id); }

    @PostMapping("/programmes")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier ouvrir(@RequestBody FicheProgramme fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return reeducation.ouvrir(fiche, auteur);
    }

    @PutMapping("/programmes/{id}")
    public Dossier modifier(@PathVariable Long id, @RequestBody FicheProgramme fiche) { return reeducation.modifier(id, fiche); }

    @PostMapping("/programmes/{id}/statut")
    public Dossier statut(@PathVariable Long id, @RequestBody ChangementStatut demande, @AuthenticationPrincipal Utilisateur auteur) {
        return reeducation.changerStatut(id, demande, auteur);
    }

    @PostMapping("/programmes/{id}/bilans")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier bilan(@PathVariable Long id, @RequestBody FicheBilan fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return reeducation.bilan(id, fiche, auteur);
    }

    @PostMapping("/programmes/{id}/seances")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier planifier(@PathVariable Long id, @RequestBody FicheSeance fiche) { return reeducation.planifier(id, fiche); }

    @PostMapping("/programmes/{id}/seances/serie")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier serie(@PathVariable Long id, @RequestBody Planification demande) { return reeducation.planifierSerie(id, demande); }

    @PostMapping("/seances/{id}/realiser")
    public Dossier realiser(@PathVariable Long id, @RequestBody Realisation fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return reeducation.realiser(id, fiche, auteur);
    }

    @PostMapping("/seances/{id}/absence")
    public Dossier absence(@PathVariable Long id, @RequestBody(required = false) Motif demande) { return reeducation.absence(id, demande); }

    @PostMapping("/seances/{id}/annuler")
    public Dossier annuler(@PathVariable Long id, @RequestBody(required = false) Motif demande, @AuthenticationPrincipal Utilisateur auteur) {
        return reeducation.annuler(id, demande, auteur);
    }

    @PostMapping("/seances/{id}/deplacer")
    public Dossier deplacer(@PathVariable Long id, @RequestBody FicheSeance fiche) { return reeducation.deplacer(id, fiche); }

    @PostMapping("/programmes/{id}/paiements")
    public Dossier encaisser(@PathVariable Long id, @RequestBody FacturationService.Encaissement demande,
                             @AuthenticationPrincipal Utilisateur caissier) {
        return reeducation.encaisser(id, demande, caissier.getId());
    }

    @PostMapping("/programmes/{id}/paiements/{reglement}/annuler")
    public Dossier annulerReglement(@PathVariable Long id, @PathVariable Long reglement, @RequestBody FacturationService.Annulation demande,
                                    @AuthenticationPrincipal Utilisateur caissier) {
        return reeducation.annulerReglement(id, reglement, demande, caissier.getId());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) { return exception.getBody(); }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ProblemDetail illisible() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies.");
    }
}
