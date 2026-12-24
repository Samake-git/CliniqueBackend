package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Caisse.CaisseCentraleService.*;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.FacturationService.Annulation;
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

/** Caisse centrale : la file des impayés de tous les services, l'encaissement en un reçu, le journal du jour. */
@ModuleRequis(ModuleStructure.ACCUEIL)
@RestController
@RequestMapping("/api/caisse")
public class CaisseCentraleController {
    private final CaisseCentraleService caisse;
    private final PrestationsCaisse prestations;

    public CaisseCentraleController(CaisseCentraleService caisse, PrestationsCaisse prestations) {
        this.caisse = caisse;
        this.prestations = prestations;
    }

    @GetMapping("/file")
    public File file(@RequestParam(defaultValue = "") String recherche, @RequestParam(defaultValue = "RECENT") CaisseCentraleService.Ordre ordre,
                     @RequestParam(defaultValue = "") String service, @RequestParam(defaultValue = "100") int taille) {
        return caisse.file(recherche, ordre, service, taille);
    }

    @GetMapping("/patients/{id}")
    public Situation patient(@PathVariable Long id) { return caisse.situation(id); }

    /** Pour les services (médecin, labo, pharmacie, kiné…) : ce que le patient doit encore, sans pouvoir encaisser. */
    @GetMapping("/patients/{id}/situation")
    public Situation situation(@PathVariable Long id) { return caisse.situation(id); }

    /** Tous les reçus d'un patient, pour les revoir ou les imprimer en une fois. */
    @GetMapping("/patients/{id}/recus")
    public RecusPatient recusDuPatient(@PathVariable Long id) { return caisse.recusDuPatient(id); }

    @GetMapping("/recus/patients")
    public List<VuePatient> payeurs(@RequestParam(defaultValue = "") String recherche) { return caisse.payeurs(recherche); }

    @PostMapping("/patients/{id}/encaissements")
    public VueRecu encaisser(@PathVariable Long id, @RequestBody DemandeEncaissement demande, @AuthenticationPrincipal Utilisateur caissier) {
        return caisse.encaisser(id, demande, caissier);
    }

    @GetMapping("/recus")
    public Journal journal(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate jour) {
        return caisse.journal(jour);
    }

    @GetMapping("/recus/{id}")
    public VueRecu recu(@PathVariable Long id) { return caisse.recu(id); }

    @PostMapping("/recus/{id}/annuler")
    public VueRecu annuler(@PathVariable Long id, @RequestBody Annulation demande, @AuthenticationPrincipal Utilisateur caissier) {
        return caisse.annuler(id, demande, caissier.getId(), caissier.getRoleType() != null && "ADMIN".equals(caissier.getRoleType().getNom()));
    }

    @GetMapping("/tarifs")
    public List<PrestationsCaisse.VueTarif> tarifs() { return prestations.tarifs(); }

    @PutMapping("/tarifs")
    public List<PrestationsCaisse.VueTarif> fixerTarifs(@RequestBody List<PrestationsCaisse.VueTarif> tarifs,
                                                        @AuthenticationPrincipal Utilisateur auteur) {
        return prestations.fixerTarifs(tarifs, auteur.getId());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) { return exception.getBody(); }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class, ArithmeticException.class})
    public ProblemDetail illisible(Exception exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies.");
    }
}
