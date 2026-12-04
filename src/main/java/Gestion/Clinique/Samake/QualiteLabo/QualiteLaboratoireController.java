package Gestion.Clinique.Samake.QualiteLabo;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.QualiteLabo.QualiteLaboratoire.*;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Appareils du laboratoire, contrôle interne de qualité (Westgard, Levey-Jennings) et maintenance. */
@ModuleRequis(ModuleStructure.LABORATOIRE)
@RestController
@RequestMapping("/api/laboratoire/qualite")
public class QualiteLaboratoireController {
    private final QualiteLaboratoire qualite;

    public QualiteLaboratoireController(QualiteLaboratoire qualite) { this.qualite = qualite; }

    @GetMapping("/appareils")
    public List<AppareilVue> appareils() { return qualite.appareils(); }

    @PostMapping("/appareils")
    @ResponseStatus(HttpStatus.CREATED)
    public AppareilVue creer(@RequestBody AppareilSaisie saisie) { return qualite.creerAppareil(saisie); }

    @PutMapping("/appareils/{id}")
    public AppareilVue modifier(@PathVariable long id, @RequestBody AppareilSaisie saisie) { return qualite.modifierAppareil(id, saisie); }

    @GetMapping("/appareils/{id}/interventions")
    public List<InterventionVue> interventions(@PathVariable long id) { return qualite.interventions(id); }

    @PostMapping("/appareils/{id}/interventions")
    @ResponseStatus(HttpStatus.CREATED)
    public AppareilVue intervenir(@PathVariable long id, @RequestBody InterventionSaisie saisie,
                                  @AuthenticationPrincipal Utilisateur auteur) {
        return qualite.intervenir(id, saisie, auteur.getId());
    }

    @GetMapping("/disponibles")
    public List<AppareilDisponible> disponibles(@RequestParam int typeId) { return qualite.disponibles(typeId); }

    @GetMapping("/controles")
    public List<MaterielVue> controles() { return qualite.controles(); }

    @PostMapping("/controles")
    @ResponseStatus(HttpStatus.CREATED)
    public MaterielVue creerControle(@RequestBody MaterielSaisie saisie) { return qualite.creerControle(saisie); }

    @PutMapping("/controles/{id}")
    public MaterielVue modifierControle(@PathVariable long id, @RequestBody MaterielSaisie saisie) {
        return qualite.modifierControle(id, saisie);
    }

    @GetMapping("/controles/{id}/mesures")
    public Serie serie(@PathVariable long id, @RequestParam(required = false) Integer jours) { return qualite.serie(id, jours); }

    @PostMapping("/controles/{id}/mesures")
    @ResponseStatus(HttpStatus.CREATED)
    public MesureVue mesurer(@PathVariable long id, @RequestBody MesureSaisie saisie, @AuthenticationPrincipal Utilisateur auteur) {
        return qualite.mesurer(id, saisie, auteur.getId());
    }

    @PutMapping("/mesures/{id}/action")
    public MesureVue action(@PathVariable long id, @RequestBody Action action, @AuthenticationPrincipal Utilisateur auteur) {
        return qualite.actionCorrective(id, action == null ? null : action.action(), auteur.getId());
    }

    public record Action(String action) {}
}
