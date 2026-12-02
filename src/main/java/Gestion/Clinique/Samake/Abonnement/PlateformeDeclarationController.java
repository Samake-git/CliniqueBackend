package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.StructureRepository;
import Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal;
import Gestion.Clinique.Samake.config.Acces;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.stream.Collectors;

/** Côté Keneyaso : publier les moyens de paiement et vérifier les paiements déclarés par les structures. */
@Acces(Acces.Perimetre.PLATEFORME)
@RestController
@RequestMapping("/api/plateforme/abonnements")
@RequiredArgsConstructor
public class PlateformeDeclarationController {
    private final DeclarationPaiementService service;
    private final StructureRepository structures;

    @GetMapping("/moyens-paiement")
    public List<Vues.MoyenPaiement> moyens(@AuthenticationPrincipal Utilisateur principal) {
        verifier(principal);
        return service.tousLesMoyens();
    }

    @PostMapping("/moyens-paiement")
    @ResponseStatus(HttpStatus.CREATED)
    public Vues.MoyenPaiement creer(@AuthenticationPrincipal Utilisateur principal, @RequestBody Vues.MoyenPaiement demande) {
        verifier(principal);
        return service.enregistrerMoyen(null, demande);
    }

    @PutMapping("/moyens-paiement/{id}")
    public Vues.MoyenPaiement modifier(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id,
                                       @RequestBody Vues.MoyenPaiement demande) {
        verifier(principal);
        return service.enregistrerMoyen(id, demande);
    }

    @GetMapping("/declarations")
    public List<Vues.Declaration> declarations(@AuthenticationPrincipal Utilisateur principal,
                                               @RequestParam(required = false) DeclarationPaiement.Statut statut) {
        verifier(principal);
        return service.aVerifier(statut, ids -> structures.findAllById(ids).stream()
            .collect(Collectors.toMap(Structure::getId, Structure::getNom)));
    }

    @GetMapping("/declarations/{id}/justificatif")
    public ResponseEntity<byte[]> justificatif(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id) {
        verifier(principal);
        DeclarationPaiement d = service.declaration(id);
        return DeclarationPaiementController.fichier(d, service.contenu(d));
    }

    @PostMapping("/declarations/{id}/validation")
    public Vues.Declaration valider(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id) {
        verifier(principal);
        return service.valider(id, principal.getEmail());
    }

    @PostMapping("/declarations/{id}/refus")
    public Vues.Declaration refuser(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id,
                                    @RequestBody Refus demande) {
        verifier(principal);
        return service.refuser(id, demande == null ? null : demande.motif(), principal.getEmail());
    }

    private static void verifier(Utilisateur principal) {
        if (!(principal instanceof PlatformPrincipal)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    public record Refus(String motif) {}
}
