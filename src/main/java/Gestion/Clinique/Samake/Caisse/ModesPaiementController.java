package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.config.Acces;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Moyens de paiement de la structure : lus par la caisse, gérés par la direction. */
@Acces(Acces.Perimetre.STRUCTURE)
@RestController
public class ModesPaiementController {
    private final ModesPaiementService service;

    public ModesPaiementController(ModesPaiementService service) { this.service = service; }

    @GetMapping("/api/caisse/modes")
    public List<ModesPaiementService.Vue> pourLaCaisse() { return service.pourLaCaisse(); }

    @GetMapping("/api/admin/modes-paiement")
    public List<ModesPaiementService.Vue> tous() { return service.tous(); }

    @PostMapping("/api/admin/modes-paiement")
    public ModesPaiementService.Vue creer(@RequestBody ModesPaiementService.Saisie saisie, @AuthenticationPrincipal Utilisateur moi) {
        return service.enregistrer(null, saisie, moi);
    }

    @PutMapping("/api/admin/modes-paiement/{id}")
    public ModesPaiementService.Vue modifier(@PathVariable Long id, @RequestBody ModesPaiementService.Saisie saisie,
                                             @AuthenticationPrincipal Utilisateur moi) {
        return service.enregistrer(id, saisie, moi);
    }

    @PutMapping("/api/admin/modes-paiement/ordre")
    public List<ModesPaiementService.Vue> ordonner(@RequestBody List<Long> ids) { return service.ordonner(ids); }
}
