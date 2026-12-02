package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import Gestion.Clinique.Samake.config.Acces;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** Côté structure : moyens de paiement Keneyaso et déclaration d'un paiement avec son justificatif. */
@Acces(Acces.Perimetre.STRUCTURE)
@RestController
@RequestMapping("/api/abonnement")
@RequiredArgsConstructor
public class DeclarationPaiementController {
    private final DeclarationPaiementService service;

    @GetMapping("/moyens-paiement")
    public List<Vues.MoyenPaiement> moyens(@AuthenticationPrincipal Utilisateur principal) {
        structure(principal);
        return service.moyensActifs();
    }

    @PostMapping(value = "/factures/{id}/declarations", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Vues.Declaration declarer(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id,
                                     @RequestParam long moyenId, @RequestParam String reference,
                                     @RequestParam(required = false) String commentaire,
                                     @RequestParam(required = false) MultipartFile justificatif) {
        return service.declarer(structure(principal), id, moyenId, reference, commentaire, justificatif, principal.getEmail());
    }

    @GetMapping("/declarations")
    public List<Vues.Declaration> declarations(@AuthenticationPrincipal Utilisateur principal) {
        return service.declarationsDe(structure(principal));
    }

    @GetMapping("/declarations/{id}/justificatif")
    public ResponseEntity<byte[]> justificatif(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id) {
        DeclarationPaiement d = service.declarationDe(structure(principal), id);
        return fichier(d, service.contenu(d));
    }

    static ResponseEntity<byte[]> fichier(DeclarationPaiement d, byte[] contenu) {
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(d.getJustificatifType()))
            .header(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.inline().filename(d.getJustificatifNom(), StandardCharsets.UTF_8).build().toString())
            .header("X-Content-Type-Options", "nosniff")
            .header("Content-Security-Policy", "sandbox")
            .header(HttpHeaders.CACHE_CONTROL, "private, max-age=3600")
            .body(contenu);
    }

    private static long structure(Utilisateur principal) {
        if (principal == null || principal instanceof PlatformPrincipal) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return StructureContext.id();
    }
}
