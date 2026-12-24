package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.config.ModuleRequis;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.LaboratoireService;
import Gestion.Clinique.Samake.Service.LaboratoireService.Alerte;
import Gestion.Clinique.Samake.Service.LaboratoireService.NouvelleTentative;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@ModuleRequis(ModuleStructure.LABORATOIRE)
@RestController
@RequestMapping("/api/laboratoire/suivis-critiques")
public class SuivisCritiquesController {
    private final LaboratoireService laboratoire;

    public SuivisCritiquesController(LaboratoireService laboratoire) {
        this.laboratoire = laboratoire;
    }

    @GetMapping
    public ResponseEntity<List<Alerte>> lister(@RequestParam(defaultValue = "false") boolean historique,
                                               @RequestParam(defaultValue = "0") int page,
                                               @AuthenticationPrincipal Utilisateur lecteur) {
        var resultat = laboratoire.alertes(historique, page, lecteur);
        return ResponseEntity.ok().header("X-Has-Next-Page", Boolean.toString(resultat.hasNext())).body(resultat.getContent());
    }

    @GetMapping("/total")
    public long total(@AuthenticationPrincipal Utilisateur lecteur) { return laboratoire.suivisEnAttente(lecteur); }

    @PostMapping("/{id}/contacts")
    public Alerte contact(@PathVariable long id, @RequestBody NouvelleTentative demande,
                          @AuthenticationPrincipal Utilisateur auteur) {
        return laboratoire.contact(id, demande, auteur.getId());
    }
}
