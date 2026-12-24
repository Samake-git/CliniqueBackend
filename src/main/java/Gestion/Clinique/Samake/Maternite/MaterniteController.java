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
    private final BilanLaboratoireMaternite bilanLabo;

    public MaterniteController(MaterniteService maternite, BilanLaboratoireMaternite bilanLabo) {
        this.maternite = maternite;
        this.bilanLabo = bilanLabo;
    }

    /** Consultation de la visite du jour où rattacher un bilan de laboratoire prescrit depuis la grossesse. */
    @PostMapping("/grossesses/{id}/laboratoire")
    public BilanLaboratoireMaternite.Liaison laboratoire(@PathVariable Long id) { return bilanLabo.consultationDuJour(id); }

    /** Les analyses demandées pour cette patiente et leur avancement. */
    @GetMapping("/grossesses/{id}/laboratoire")
    public List<Gestion.Clinique.Samake.Service.LaboratoireService.Vue> demandesLaboratoire(@PathVariable Long id, @AuthenticationPrincipal Utilisateur moi) {
        return bilanLabo.demandes(id, moi);
    }

    @GetMapping("/tableau")
    public Tableau tableau() { return maternite.tableau(); }

    @GetMapping("/referentiels")
    public Referentiels referentiels() { return maternite.referentiels(); }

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

    // CPN
    @PostMapping("/grossesses/{id}/consultations")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier consultation(@PathVariable Long id, @RequestBody FicheCpn fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return maternite.consultationPrenatale(id, fiche, auteur);
    }

    @PutMapping("/consultations/{id}")
    public Dossier modifierConsultation(@PathVariable Long id, @RequestBody FicheCpn fiche) { return maternite.modifierConsultation(id, fiche); }

    @PostMapping("/consultations/{id}/annuler")
    public Dossier annuler(@PathVariable Long id, @RequestBody Motif demande) {
        return maternite.annulerConsultation(id, demande.motif());
    }

    // Bilan prénatal
    @PostMapping("/grossesses/{id}/examens")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier examen(@PathVariable Long id, @RequestBody FicheExamen fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return maternite.ajouterExamen(id, fiche, auteur);
    }

    @PutMapping("/examens/{id}")
    public Dossier modifierExamen(@PathVariable Long id, @RequestBody FicheExamen fiche) { return maternite.modifierExamen(id, fiche); }

    @DeleteMapping("/examens/{id}")
    public Dossier supprimerExamen(@PathVariable Long id) { return maternite.supprimerExamen(id); }

    // PTME
    @PutMapping("/grossesses/{id}/ptme")
    public Dossier ptme(@PathVariable Long id, @RequestBody FichePtme fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return maternite.ptme(id, fiche, auteur);
    }

    // Salle de naissance : admission et partographe GGTA
    @PutMapping("/grossesses/{id}/admission")
    public Dossier admettre(@PathVariable Long id, @RequestBody FicheAdmission fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return maternite.admettre(id, fiche, auteur);
    }

    @PostMapping("/grossesses/{id}/partographe")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier suivreTravail(@PathVariable Long id, @RequestBody FicheSuiviTravail fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return maternite.suivreTravail(id, fiche, auteur);
    }

    @PutMapping("/partographe/{id}")
    public Dossier modifierSuiviTravail(@PathVariable Long id, @RequestBody FicheSuiviTravail fiche) {
        return maternite.modifierSuiviTravail(id, fiche);
    }

    @DeleteMapping("/partographe/{id}")
    public Dossier supprimerSuiviTravail(@PathVariable Long id) { return maternite.supprimerSuiviTravail(id); }

    // Accouchement et nouveau-nés
    @PostMapping("/grossesses/{id}/accouchement")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier accoucher(@PathVariable Long id, @RequestBody FicheAccouchement fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return maternite.accoucher(id, fiche, auteur);
    }

    @PutMapping("/accouchements/{id}")
    public Dossier modifierAccouchement(@PathVariable Long id, @RequestBody FicheAccouchement fiche) {
        return maternite.modifierAccouchement(id, fiche);
    }

    @PutMapping("/nouveau-nes/{id}")
    public Dossier modifierEnfant(@PathVariable Long id, @RequestBody FicheNouveauNe fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return maternite.modifierEnfant(id, fiche, auteur);
    }

    // Suites de couches (6 heures)
    @PostMapping("/grossesses/{id}/surveillances")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier surveiller(@PathVariable Long id, @RequestBody FicheSurveillance fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return maternite.surveiller(id, fiche, auteur);
    }

    @PutMapping("/surveillances/{id}")
    public Dossier modifierSurveillance(@PathVariable Long id, @RequestBody FicheSurveillance fiche) {
        return maternite.modifierSurveillance(id, fiche);
    }

    @DeleteMapping("/surveillances/{id}")
    public Dossier supprimerSurveillance(@PathVariable Long id) { return maternite.supprimerSurveillance(id); }

    // CPoN
    @PostMapping("/grossesses/{id}/suites")
    @ResponseStatus(HttpStatus.CREATED)
    public Dossier suites(@PathVariable Long id, @RequestBody FicheCpon fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return maternite.consultationPostnatale(id, fiche, auteur);
    }

    @PutMapping("/suites/{id}")
    public Dossier modifierCpon(@PathVariable Long id, @RequestBody FicheCpon fiche) { return maternite.modifierCpon(id, fiche); }

    // Planification familiale
    @GetMapping("/patients/{id}/pf")
    public List<VuePf> planification(@PathVariable Long id) { return maternite.planificationDe(id); }

    @PostMapping("/patients/{id}/pf")
    @ResponseStatus(HttpStatus.CREATED)
    public List<VuePf> consultationPf(@PathVariable Long id, @RequestBody FichePf fiche, @AuthenticationPrincipal Utilisateur auteur) {
        return maternite.consultationPf(id, fiche, auteur);
    }

    @PutMapping("/pf/{id}")
    public List<VuePf> modifierPf(@PathVariable Long id, @RequestBody FichePf fiche) { return maternite.modifierPf(id, fiche); }

    @PostMapping("/pf/{id}/annuler")
    public List<VuePf> annulerPf(@PathVariable Long id, @RequestBody Motif demande) { return maternite.annulerPf(id, demande.motif()); }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) { return exception.getBody(); }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ProblemDetail illisible() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies.");
    }
}
