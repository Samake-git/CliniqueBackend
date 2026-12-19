package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Maternite.DossiersFemmeEnfantService.DossierEnfant;
import Gestion.Clinique.Samake.Maternite.DossiersFemmeEnfantService.DossierFemme;
import Gestion.Clinique.Samake.Maternite.FicheObstetricaleService.*;
import Gestion.Clinique.Samake.Maternite.MaterniteService.FiltreListe;
import Gestion.Clinique.Samake.Maternite.MaterniteService.PageGrossesses;
import Gestion.Clinique.Samake.Maternite.MaterniteService.VueListe;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

/** Dossier obstétrical (fiche papier complète), liste paginée, dossiers de la femme et de l'enfant. */
@ModuleRequis(ModuleStructure.MATERNITE)
@RestController
@RequestMapping("/api/maternite")
public class DossierObstetricalController {
    private final FicheObstetricaleService fiches;
    private final DossiersFemmeEnfantService dossiers;
    private final MaterniteService maternite;

    public DossierObstetricalController(FicheObstetricaleService fiches, DossiersFemmeEnfantService dossiers, MaterniteService maternite) {
        this.fiches = fiches;
        this.dossiers = dossiers;
        this.maternite = maternite;
    }

    @GetMapping("/grossesses")
    public PageGrossesses liste(@RequestParam(defaultValue = "EN_COURS") VueListe vue, @RequestParam(defaultValue = "TOUTES") FiltreListe filtre,
                                @RequestParam(required = false) String recherche, @RequestParam(defaultValue = "0") int page,
                                @RequestParam(defaultValue = "25") int taille) {
        return maternite.liste(vue, filtre, recherche, page, taille);
    }

    @GetMapping("/grossesses/{id}/fiche")
    public VueFiche fiche(@PathVariable Long id) { return fiches.lire(id); }

    @PutMapping("/grossesses/{id}/fiche")
    public VueFiche enregistrer(@PathVariable Long id, @RequestParam(required = false) Etape etape, @RequestBody FicheObstetricale saisie,
                                @AuthenticationPrincipal Utilisateur auteur) {
        return fiches.enregistrer(id, saisie, etape, auteur);
    }

    @GetMapping("/patients/{id}/antecedents")
    public Antecedents antecedents(@PathVariable Long id) { return fiches.antecedents(id); }

    @PostMapping("/patients/{id}/antecedents")
    public Antecedents ajouter(@PathVariable Long id, @RequestBody FicheAntecedent saisie, @AuthenticationPrincipal Utilisateur auteur) {
        return fiches.ajouterAntecedent(id, saisie, auteur);
    }

    @PutMapping("/antecedents/{id}")
    public Antecedents modifier(@PathVariable Long id, @RequestBody FicheAntecedent saisie) { return fiches.modifierAntecedent(id, saisie); }

    @DeleteMapping("/antecedents/{id}")
    public Antecedents supprimer(@PathVariable Long id) { return fiches.supprimerAntecedent(id); }

    @PutMapping("/nouveau-nes/{id}/examen")
    public void examen(@PathVariable Long id, @RequestBody ExamenNaissance examen) { fiches.examenNaissance(id, examen); }

    @GetMapping("/femmes/{id}")
    public DossierFemme femme(@PathVariable Long id) { return dossiers.femme(id); }

    @GetMapping("/enfants/{id}")
    public DossierEnfant enfant(@PathVariable Long id) { return dossiers.enfant(id); }

    @GetMapping("/patients/{id}/naissance")
    public DossierEnfant naissance(@PathVariable Long id) { return dossiers.enfantDuPatient(id); }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) { return exception.getBody(); }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ProblemDetail conflit() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Un collègue vient de modifier ce dossier : rechargez la page puis recommencez.");
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ProblemDetail illisible() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies.");
    }
}
