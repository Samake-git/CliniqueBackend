package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.config.Acces;
import org.springframework.web.bind.annotation.*;

/**
 * Fusion de deux fiches d'un même patient. L'aperçu demande le droit de lecture des patients ; la fusion,
 * qui supprime la fiche en double, demande le droit de suppression (DELETE sur /api/medecin/patients/**).
 */
@Acces(Acces.Perimetre.ABONNEMENT_ACTIF)
@RestController
@RequestMapping("/api/medecin/patients")
public class FusionPatientsController {
    private final FusionPatientsService fusion;

    public FusionPatientsController(FusionPatientsService fusion) { this.fusion = fusion; }

    @GetMapping("/{doublonId}/fusion-vers/{garderId}")
    public FusionPatientsService.Apercu apercu(@PathVariable Long doublonId, @PathVariable Long garderId) {
        return fusion.apercu(garderId, doublonId);
    }

    @DeleteMapping("/{doublonId}/fusion-vers/{garderId}")
    public FusionPatientsService.Resultat fusionner(@PathVariable Long doublonId, @PathVariable Long garderId,
                                                    @RequestParam(value = "motif", required = false) String motif) {
        return fusion.fusionner(garderId, doublonId, motif);
    }
}
