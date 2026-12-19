package Gestion.Clinique.Samake.Retour;

import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal;
import Gestion.Clinique.Samake.config.Acces;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Côté Keneyaso : tous les retours des structures, à traiter et à qui répondre. */
@Acces(Acces.Perimetre.PLATEFORME)
@RestController
@RequestMapping("/api/plateforme/retours")
@RequiredArgsConstructor
public class PlateformeRetourController {
    private final RetourService service;

    @GetMapping
    public RetourService.Synthese tous(@AuthenticationPrincipal Utilisateur principal,
                                       @RequestParam(required = false) RetourStructure.Statut statut) {
        verifier(principal);
        return service.tous(statut);
    }

    @PutMapping("/{id}")
    public RetourService.Vue repondre(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id,
                                      @RequestBody RetourService.Reponse demande) {
        verifier(principal);
        return service.repondre(id, demande, principal.getEmail());
    }

    private static void verifier(Utilisateur principal) {
        if (!(principal instanceof PlatformPrincipal)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
}
