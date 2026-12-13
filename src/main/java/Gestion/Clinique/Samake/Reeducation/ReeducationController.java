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
    private final ParcoursReeducationService parcours;

    public ReeducationController(ReeducationService reeducation, ParcoursReeducationService parcours) {
        this.reeducation = reeducation;
        this.parcours = parcours;
    }

    // ---- Prescriptions du médecin, file d'accueil du centre

    @GetMapping("/prescriptions")
    public ParcoursReeducationService.FilePrescriptions prescriptions() { return parcours.file(); }

    @GetMapping("/prescriptions/{id}")
    public ParcoursReeducationService.VuePrescription prescription(@PathVariable Long id) { return parcours.prescription(id); }

    @GetMapping("/patients/{id}/prescriptions")
    public List<ParcoursReeducationService.VuePrescription> prescriptionsDuPatient(@PathVariable Long id) { return parcours.duPatient(id); }

    @PostMapping("/prescriptions")
    @ResponseStatus(HttpStatus.CREATED)
    public ParcoursReeducationService.VuePrescription prescrire(@RequestBody ParcoursReeducationService.FichePrescription fiche,
                                                                @AuthenticationPrincipal Utilisateur auteur) {
        return parcours.prescrire(fiche, auteur);
    }

    @PostMapping("/prescriptions/{id}/accueillir")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier accueillir(@PathVariable Long id, @RequestBody(required = false) FicheProgramme fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return parcours.accueillir(id, fiche, auteur);
    }

    @PostMapping("/prescriptions/{id}/refuser")
    public ParcoursReeducationService.VuePrescription refuser(@PathVariable Long id, @RequestBody(required = false) Motif demande,
                                                              @AuthenticationPrincipal Utilisateur auteur) {
        return parcours.refuser(id, demande, false, auteur);
    }

    @PostMapping("/prescriptions/{id}/annuler")
    public ParcoursReeducationService.VuePrescription annulerPrescription(@PathVariable Long id, @RequestBody(required = false) Motif demande,
                                                                          @AuthenticationPrincipal Utilisateur auteur) {
        return parcours.refuser(id, demande, true, auteur);
    }

    // ---- Objectifs, bilans, sortie, pilotage

    @PostMapping("/programmes/{id}/objectifs")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier objectif(@PathVariable Long id, @RequestBody ParcoursReeducationService.FicheObjectif fiche,
                            @AuthenticationPrincipal Utilisateur auteur) {
        return parcours.ajouterObjectif(id, fiche, auteur);
    }

    @PutMapping("/objectifs/{id}")
    public Dossier modifierObjectif(@PathVariable Long id, @RequestBody ParcoursReeducationService.FicheObjectif fiche) {
        return parcours.modifierObjectif(id, fiche);
    }

    @PostMapping("/objectifs/{id}/evaluer")
    public Dossier evaluerObjectif(@PathVariable Long id, @RequestBody ParcoursReeducationService.FicheEvaluation fiche) {
        return parcours.evaluerObjectif(id, fiche);
    }

    @PutMapping("/bilans/{id}")
    public Dossier modifierBilan(@PathVariable Long id, @RequestBody FicheBilan fiche) { return reeducation.modifierBilan(id, fiche); }

    @PostMapping("/programmes/{id}/sortie")
    public Dossier sortie(@PathVariable Long id, @RequestBody ParcoursReeducationService.FicheSortie fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return parcours.sortir(id, fiche, auteur);
    }

    @GetMapping("/pilotage")
    public ParcoursReeducationService.Pilotage pilotage(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
                                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au) {
        return parcours.pilotage(du, au);
    }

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

    @GetMapping("/programmes/a-regler")
    public List<Resume> aRegler() { return reeducation.aRegler(); }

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
