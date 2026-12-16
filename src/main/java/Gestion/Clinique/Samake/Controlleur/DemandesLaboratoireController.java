package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.config.ModuleRequis;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Analyse.Etape;
import Gestion.Clinique.Samake.Model.MesureLaboratoire;
import Gestion.Clinique.Samake.Model.RapportLaboratoire;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.LaboratoireService;
import Gestion.Clinique.Samake.Service.ResultatsLaboratoirePatient;
import Gestion.Clinique.Samake.Service.LaboratoireService.Vue;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.time.Instant;

@ModuleRequis(ModuleStructure.LABORATOIRE)
@RestController
@RequestMapping("/api/laboratoire/demandes")
public class DemandesLaboratoireController {
    private final LaboratoireService labo;
    private final ResultatsLaboratoirePatient resultatsPatient;

    public DemandesLaboratoireController(LaboratoireService labo, ResultatsLaboratoirePatient resultatsPatient) {
        this.labo = labo;
        this.resultatsPatient = resultatsPatient;
    }

    @GetMapping
    public ResponseEntity<List<Vue>> liste(@RequestParam(required = false) Integer consultation, @RequestParam(required = false) Etape etape,
                           @RequestParam(defaultValue = "false") boolean urgentes, @RequestParam(required = false) String file,
                           @RequestParam(defaultValue = "0") int page, @AuthenticationPrincipal Utilisateur lecteur) {
        var resultat = labo.lister(consultation, etape, urgentes, file, page, lecteur);
        return ResponseEntity.ok().header("X-Has-Next-Page", Boolean.toString(resultat.hasNext()))
                .body(resultat.getContent().stream().map(v -> labo.pourLecteur(v, lecteur)).toList());
    }

    @GetMapping("/{id}")
    public Vue consulter(@PathVariable int id, @AuthenticationPrincipal Utilisateur lecteur) {
        labo.verifierLecture(id, lecteur);
        return labo.pourLecteur(labo.consulter(id), lecteur);
    }

    @GetMapping("/{id}/contexte")
    public LaboratoireService.ContexteSaisie contexte(@PathVariable int id, @AuthenticationPrincipal Utilisateur lecteur) {
        labo.verifierLecture(id, lecteur);
        return labo.contexte(id);
    }

    @GetMapping("/{id}/rapports/{revision}")
    public RapportPublie rapport(@PathVariable int id, @PathVariable int revision, @AuthenticationPrincipal Utilisateur lecteur) {
        labo.verifierLecture(id, lecteur);
        if (!labo.resultatAccessible(id, lecteur))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Le résultat sera visible quand le laboratoire l'aura validé et que le patient l'aura payé.");
        return new RapportPublie(labo.rapport(id, revision), labo.consulter(id).versionRapport(), resultatsPatient.regle(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Vue demander(@RequestBody Demande demande, @AuthenticationPrincipal Utilisateur auteur) {
        return labo.demander(demande.consultationId(), demande.typeId(), auteur);
    }

    @PostMapping("/{id}/prelever")
    public Vue prelever(@PathVariable int id, @RequestBody(required = false) Prelevement demande,
                        @AuthenticationPrincipal Utilisateur auteur) {
        return labo.prelever(id, demande == null ? null : demande.code(), demande == null ? null : demande.nature(), auteur.getId());
    }

    @PostMapping("/{id}/reception")
    public Vue reception(@PathVariable int id, @RequestBody Reception demande, @AuthenticationPrincipal Utilisateur auteur) {
        return labo.reception(id, demande.accepte(), demande.motif(), auteur.getId());
    }

    @PostMapping("/{id}/saisir")
    public Vue saisir(@PathVariable int id, @RequestBody Saisie demande, @AuthenticationPrincipal Utilisateur auteur) {
        return labo.saisir(id, demande.texte(), demande.mesures(), demande.appareilId(), auteur.getId());
    }

    @PostMapping("/{id}/classer")
    public List<MesureLaboratoire> classer(@PathVariable int id, @RequestBody Classification demande) {
        return labo.classer(id, demande.mesures(), demande.revision());
    }

    @PostMapping("/{id}/valider")
    public Vue valider(@PathVariable int id, @RequestBody(required = false) Validation demande,
                       @AuthenticationPrincipal Utilisateur auteur) {
        return labo.valider(id, demande == null ? null : demande.saisiLe(),
                demande == null ? null : demande.communication(), demande == null ? null : demande.conclusion(), auteur);
    }

    @PostMapping("/{id}/retour")
    public Vue retour(@PathVariable int id, @RequestBody Retour demande, @AuthenticationPrincipal Utilisateur auteur) {
        return labo.retourSaisie(id, demande.motif(), demande.saisiLe(), auteur);
    }

    @PostMapping("/{id}/rectifier")
    public Vue rectifier(@PathVariable int id, @RequestBody Rectification demande, @AuthenticationPrincipal Utilisateur auteur) {
        return labo.rectifier(id, demande.revision(), demande.mesures(), demande.texte(), demande.motif(),
                demande.communication(), demande.conclusion(), auteur);
    }

    @PostMapping("/{id}/annuler")
    public Vue annuler(@PathVariable int id, @RequestBody Saisie demande, @AuthenticationPrincipal Utilisateur auteur) {
        return labo.annuler(id, demande.texte(), auteur.getId());
    }

    public record Demande(int consultationId, int typeId) {}
    public record Saisie(String texte, List<MesureLaboratoire> mesures, Long appareilId) {}
    public record Classification(List<MesureLaboratoire> mesures, Integer revision) {}
    public record Prelevement(String code, String nature) {}
    public record Reception(boolean accepte, String motif) {}
    public record Retour(String motif, Instant saisiLe) {}
    public record Validation(Instant saisiLe, String communication, String conclusion) {}
    public record Rectification(int revision, String motif, List<MesureLaboratoire> mesures, String texte, String communication,
                                String conclusion) {}
    /** regle : l’analyse est réglée à la caisse, le patient peut donc retrouver ce compte rendu dans son application. */
    public record RapportPublie(RapportLaboratoire rapport, Integer versionActive, boolean regle) {}
}
