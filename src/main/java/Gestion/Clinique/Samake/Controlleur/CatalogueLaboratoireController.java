package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.TypeAnalyse;
import Gestion.Clinique.Samake.Service.LaboratoireService;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Catalogue de référence des examens et compte rendu groupé par demande (consultation). */
@ModuleRequis(ModuleStructure.LABORATOIRE)
@RestController
@RequestMapping("/api/laboratoire")
public class CatalogueLaboratoireController {
    private final LaboratoireService labo;

    public CatalogueLaboratoireController(LaboratoireService labo) { this.labo = labo; }

    @GetMapping("/catalogue")
    public LaboratoireService.CatalogueVue catalogue() { return labo.catalogue(); }

    @PostMapping("/catalogue/importer")
    @ResponseStatus(HttpStatus.CREATED)
    public List<TypeAnalyse> importer(@RequestBody Import demande) {
        return labo.importerCatalogue(demande == null ? null : demande.examens());
    }

    @PutMapping("/types/{id}/catalogue")
    public TypeAnalyse appliquer(@PathVariable int id, @RequestBody Liaison demande) {
        return labo.appliquerCatalogue(id, demande == null ? null : demande.code());
    }

    @GetMapping("/comptes-rendus")
    public List<LaboratoireService.CompteRenduAImprimer> aImprimer(
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate jour,
            @org.springframework.security.core.annotation.AuthenticationPrincipal Gestion.Clinique.Samake.Model.Utilisateur moi) {
        return labo.comptesRendusDuJour(jour).stream().filter(c -> labo.consultationVisible(c.consultationId(), moi)).toList();
    }

    @PostMapping("/comptes-rendus/impressions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void impression(@RequestBody Impression demande,
                           @org.springframework.security.core.annotation.AuthenticationPrincipal Gestion.Clinique.Samake.Model.Utilisateur auteur) {
        // Le médecin imprime le compte rendu de ses propres consultations ; l'impression en série reste au laboratoire.
        if (LaboratoireService.prescripteurSeul(auteur) != null && (demande == null || demande.consultationIds() == null
                || demande.consultationIds().size() != 1 || !labo.consultationVisible(demande.consultationIds().get(0), auteur)))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN, "Impression en série réservée au laboratoire.");
        labo.tracerImpression(demande == null ? null : demande.consultationIds(), auteur.getId());
    }

    @GetMapping("/comptes-rendus/{consultationId}")
    public LaboratoireService.CompteRendu compteRendu(@PathVariable int consultationId,
            @org.springframework.security.core.annotation.AuthenticationPrincipal Gestion.Clinique.Samake.Model.Utilisateur moi) {
        if (!labo.consultationVisible(consultationId, moi))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN, "Ces analyses ont été demandées par un autre médecin.");
        return labo.compteRendu(consultationId, LaboratoireService.prescripteurSeul(moi) != null);
    }

    public record Import(List<LaboratoireService.ChoixCatalogue> examens) {}
    public record Liaison(String code) {}
    public record Impression(List<Integer> consultationIds) {}
}
