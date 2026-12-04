package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Maternite.MaterniteService.*;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@ModuleRequis(ModuleStructure.MATERNITE)
@RestController
@RequestMapping("/api/maternite")
public class MaterniteController {
    private final MaterniteService maternite;

    public MaterniteController(MaterniteService maternite) { this.maternite = maternite; }

    @GetMapping("/tableau")
    public Tableau tableau() { return maternite.tableau(); }

    @GetMapping("/grossesses/{id}")
    public Dossier dossier(@PathVariable Long id) { return maternite.dossier(id); }

    @GetMapping("/patients/{id}/grossesses")
    public List<Resume> dePatiente(@PathVariable Long id) { return maternite.dePatiente(id); }

    @PostMapping("/grossesses")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier ouvrir(@RequestBody FicheGrossesse fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return maternite.ouvrir(fiche, auteur);
    }

    @PutMapping("/grossesses/{id}")
    public Dossier modifier(@PathVariable Long id, @RequestBody FicheGrossesse fiche) { return maternite.modifier(id, fiche); }

    @PostMapping("/grossesses/{id}/interruption")
    public Dossier interrompre(@PathVariable Long id, @RequestBody Interruption demande) { return maternite.interrompre(id, demande); }

    @PostMapping("/grossesses/{id}/consultations")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier consultation(@PathVariable Long id, @RequestBody FicheCpn fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return maternite.consultationPrenatale(id, fiche, auteur);
    }

    @PostMapping("/consultations/{id}/annuler")
    public Dossier annuler(@PathVariable Long id, @RequestBody Motif demande) {
        return maternite.annulerConsultation(id, demande.motif());
    }

    @PostMapping("/grossesses/{id}/accouchement")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier accoucher(@PathVariable Long id, @RequestBody FicheAccouchement fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return maternite.accoucher(id, fiche, auteur);
    }

    @PostMapping("/grossesses/{id}/suites")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier suites(@PathVariable Long id, @RequestBody FicheCpon fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return maternite.consultationPostnatale(id, fiche, auteur);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) { return exception.getBody(); }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ProblemDetail illisible() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies.");
    }
}
