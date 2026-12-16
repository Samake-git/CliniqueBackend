package Gestion.Clinique.Samake.Retour;

import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal;
import Gestion.Clinique.Samake.config.Acces;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/** Le personnel d'une structure signale un problème ou propose une amélioration, et suit la réponse de Keneyaso. */
@Acces(Acces.Perimetre.STRUCTURE)
@RestController
@RequestMapping("/api/retours")
@RequiredArgsConstructor
public class RetourController {
    private final RetourService service;

    @GetMapping
    public List<RetourService.Vue> mesRetours(@AuthenticationPrincipal Utilisateur u) { return service.mesRetours(personnel(u)); }

    @GetMapping("/modules")
    public Map<String, Object> modules() { return Map.of("modules", RetourService.MODULES); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RetourService.Vue deposer(@AuthenticationPrincipal Utilisateur u, @RequestBody RetourService.Demande d) {
        return service.deposer(d, personnel(u));
    }

    @PostMapping("/{id}/lu")
    public RetourService.Vue lu(@AuthenticationPrincipal Utilisateur u, @PathVariable long id) { return service.lu(id, personnel(u)); }

    private static Utilisateur personnel(Utilisateur u) {
        if (u == null || u instanceof PlatformPrincipal) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Réservé au personnel d'une structure.");
        return u;
    }
}
