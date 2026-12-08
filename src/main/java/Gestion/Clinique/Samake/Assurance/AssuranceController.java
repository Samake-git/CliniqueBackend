package Gestion.Clinique.Samake.Assurance;

import Gestion.Clinique.Samake.Assurance.AssuranceService.*;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.FacturationService;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@ModuleRequis(ModuleStructure.ASSURANCES)
@RestController
@RequestMapping("/api/assurances")
public class AssuranceController {
    private final AssuranceService assurances;

    public AssuranceController(AssuranceService assurances) { this.assurances = assurances; }

    @GetMapping("/organismes")
    public List<VueOrganisme> organismes() { return assurances.organismes(); }

    @PostMapping("/organismes")
    @ResponseStatus(HttpStatus.CREATED)
    public List<VueOrganisme> creerOrganisme(@RequestBody FicheOrganisme fiche) { return assurances.enregistrerOrganisme(null, fiche); }

    @PutMapping("/organismes/{id}")
    public List<VueOrganisme> modifierOrganisme(@PathVariable Long id, @RequestBody FicheOrganisme fiche) {
        return assurances.enregistrerOrganisme(id, fiche);
    }

    @PostMapping("/conventions")
    @ResponseStatus(HttpStatus.CREATED)
    public List<VueOrganisme> creerConvention(@RequestBody FicheConvention fiche) { return assurances.enregistrerConvention(null, fiche); }

    @PutMapping("/conventions/{id}")
    public List<VueOrganisme> modifierConvention(@PathVariable Long id, @RequestBody FicheConvention fiche) {
        return assurances.enregistrerConvention(id, fiche);
    }

    @GetMapping("/patients/{patientId}/couvertures")
    public List<VueCouverture> couvertures(@PathVariable Long patientId) { return assurances.couvertures(patientId); }

    @PostMapping("/patients/{patientId}/couvertures")
    @ResponseStatus(HttpStatus.CREATED)
    public List<VueCouverture> ajouterCouverture(@PathVariable Long patientId, @RequestBody FicheCouverture fiche,
                                                 @AuthenticationPrincipal Utilisateur auteur) {
        return assurances.ajouterCouverture(patientId, fiche, auteur.getId());
    }

    @PostMapping("/couvertures/{id}/resilier")
    public List<VueCouverture> resilier(@PathVariable Long id) { return assurances.resilierCouverture(id); }

    @GetMapping("/prises-en-charge/{source}/{id}")
    public ResponseEntity<TiersPayant.Vue> priseEnCharge(@PathVariable PriseEnCharge.Source source, @PathVariable Long id) {
        return assurances.priseEnCharge(source, id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/prises-en-charge/{source}/{id}")
    @ResponseStatus(HttpStatus.CREATED)
    public TiersPayant.Vue appliquer(@PathVariable PriseEnCharge.Source source, @PathVariable Long id, @RequestBody Application demande,
                                     @AuthenticationPrincipal Utilisateur auteur) {
        return assurances.appliquer(source, id, demande, auteur.getId());
    }

    @DeleteMapping("/prises-en-charge/{source}/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retirer(@PathVariable PriseEnCharge.Source source, @PathVariable Long id) { assurances.retirer(source, id); }

    @GetMapping("/creances")
    public List<Creance> creances() { return assurances.creances(); }

    @GetMapping("/organismes/{id}/a-facturer")
    public List<LigneBordereau> aFacturer(@PathVariable Long id) { return assurances.aFacturer(id); }

    @GetMapping("/bordereaux")
    public List<ResumeBordereau> bordereaux() { return assurances.bordereaux(); }

    @GetMapping("/bordereaux/{id}")
    public DetailBordereau bordereau(@PathVariable Long id) { return assurances.bordereau(id); }

    @PostMapping("/bordereaux")
    @ResponseStatus(HttpStatus.CREATED)
    public DetailBordereau creerBordereau(@RequestBody NouveauBordereau demande, @AuthenticationPrincipal Utilisateur auteur) {
        return assurances.creerBordereau(demande, auteur.getId());
    }

    @PostMapping("/bordereaux/{id}/lignes/{ligne}/retirer")
    public ResponseEntity<DetailBordereau> retirerLigne(@PathVariable Long id, @PathVariable Long ligne) {
        DetailBordereau detail = assurances.retirerLigne(id, ligne);
        return detail == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(detail);
    }

    @PostMapping("/bordereaux/{id}/abandonner")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void abandonner(@PathVariable Long id) { assurances.abandonner(id); }

    @PostMapping("/bordereaux/{id}/envoyer")
    public DetailBordereau envoyer(@PathVariable Long id) { return assurances.envoyer(id); }

    @PostMapping("/bordereaux/{id}/lignes/{ligne}/rejet")
    public DetailBordereau rejeter(@PathVariable Long id, @PathVariable Long ligne, @RequestBody Rejet demande) {
        return assurances.rejeter(id, ligne, demande);
    }

    @PostMapping("/bordereaux/{id}/paiements")
    public DetailBordereau encaisser(@PathVariable Long id, @RequestBody FacturationService.Encaissement demande,
                                     @AuthenticationPrincipal Utilisateur caissier) {
        return assurances.encaisser(id, demande, caissier.getId());
    }

    @PostMapping("/bordereaux/{id}/paiements/{paiement}/annuler")
    public DetailBordereau annulerPaiement(@PathVariable Long id, @PathVariable Long paiement,
                                           @RequestBody FacturationService.Annulation demande, @AuthenticationPrincipal Utilisateur caissier) {
        return assurances.annulerRecouvrement(id, paiement, demande, caissier.getId());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) { return exception.getBody(); }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ProblemDetail illisible() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies.");
    }
}
