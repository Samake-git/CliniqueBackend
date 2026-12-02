package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.config.ModuleRequis;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.TriageService;
import Gestion.Clinique.Samake.Service.TriageService.Demande;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@ModuleRequis(ModuleStructure.ACCUEIL)
@RestController
@RequestMapping("/api/triage/tickets/{ticketId}")
public class TriageController {
    private final TriageService triages;

    public TriageController(TriageService triages) {
        this.triages = triages;
    }

    @GetMapping
    public TriageService.Fiche consulter(@PathVariable Long ticketId) {
        return triages.consulter(ticketId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TriageService.Revision enregistrer(@PathVariable Long ticketId, @RequestBody Demande demande,
                                            @AuthenticationPrincipal Utilisateur auteur) {
        return triages.enregistrer(ticketId, demande, auteur.getId(), false);
    }

    @PutMapping
    public TriageService.Revision corriger(@PathVariable Long ticketId, @RequestBody Demande demande,
                                        @AuthenticationPrincipal Utilisateur auteur) {
        return triages.enregistrer(ticketId, demande, auteur.getId(), true);
    }

}
