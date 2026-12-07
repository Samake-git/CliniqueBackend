package Gestion.Clinique.Samake.Soins;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Soins.SoinsService.*;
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

@ModuleRequis(ModuleStructure.SOINS)
@RestController
@RequestMapping("/api/soins")
public class SoinsController {
    private final SoinsService soins;

    public SoinsController(SoinsService soins) { this.soins = soins; }

    @GetMapping("/tableau")
    public List<LigneTableau> tableau(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate jour) {
        return soins.tableau(jour);
    }

    @GetMapping("/sejours/{id}")
    public Fiche fiche(@PathVariable Long id, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate jour) {
        return soins.fiche(id, jour);
    }

    @GetMapping("/sejours/{id}/temperature")
    public SoinsService.FeuilleTemperature temperature(@PathVariable Long id) { return soins.feuilleTemperature(id); }

    @GetMapping("/medicaments")
    public List<MedicamentDisponible> medicaments(@RequestParam(defaultValue = "") String recherche) { return soins.medicaments(recherche); }

    @PostMapping("/sejours/{id}/lignes")
    @ResponseStatus(HttpStatus.CREATED)
    public Fiche prescrire(@PathVariable Long id, @RequestBody FicheLigne fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return soins.prescrire(id, fiche, auteur);
    }

    @PostMapping("/lignes/{id}/arret")
    public Fiche arreter(@PathVariable Long id, @RequestBody Motif demande, @AuthenticationPrincipal Utilisateur auteur) {
        return soins.arreter(id, demande.motif(), auteur);
    }

    @PostMapping("/lignes/{id}/administrations")
    public Fiche administrer(@PathVariable Long id, @RequestBody NouvelleAdministration demande, @AuthenticationPrincipal Utilisateur auteur) {
        return soins.administrer(id, demande, auteur);
    }

    @PostMapping("/administrations/{id}/annuler")
    public Fiche annuler(@PathVariable Long id, @RequestBody Motif demande, @AuthenticationPrincipal Utilisateur auteur) {
        return soins.annuler(id, demande.motif(), auteur);
    }

    @PostMapping("/sejours/{id}/constantes")
    @ResponseStatus(HttpStatus.CREATED)
    public Fiche constantes(@PathVariable Long id, @RequestBody FicheConstantes fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return soins.releverConstantes(id, fiche, auteur);
    }

    @PostMapping("/sejours/{id}/transmissions")
    @ResponseStatus(HttpStatus.CREATED)
    public Fiche transmettre(@PathVariable Long id, @RequestBody FicheTransmission fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return soins.transmettre(id, fiche, auteur);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) { return exception.getBody(); }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ProblemDetail illisible() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies.");
    }
}
