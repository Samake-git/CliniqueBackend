package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.config.Acces;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.StructureRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.ZoneId;
import java.util.Currency;
import java.util.Objects;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.ResponseEntity;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import Gestion.Clinique.Samake.Service.FilesStorageService;

@Acces(Acces.Perimetre.STRUCTURE)
@RestController
@RequestMapping("/api/structure")
@RequiredArgsConstructor
public class StructureController {
    private final StructureRepository structures;
    private final UtilisateurRepository utilisateurs;
    private final FilesStorageService fichiers;

    @PostMapping("/{document:logo|cachet}")
    @Transactional
    public Structure importer(@AuthenticationPrincipal Utilisateur principal, @PathVariable String document,
                              @RequestParam("fichier") MultipartFile fichier) {
        Structure structure = structureDuCompte(principal);
        if (fichier.isEmpty() || fichier.getSize() > 2_000_000 ||
            !"image/png".equals(fichier.getContentType())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image PNG de 2 Mo maximum requise.");
        }
        try (var contenu = fichier.getInputStream()) {
            if (!java.util.Arrays.equals(contenu.readNBytes(8),
                    new byte[]{(byte)137, 80, 78, 71, 13, 10, 26, 10})) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fichier PNG invalide.");
            }
        } catch (java.io.IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image illisible.");
        }
        String nom = fichiers.save(fichier);
        if ("logo".equals(document)) structure.setLogo(nom);
        else structure.setCachet(nom);
        return structures.saveAndFlush(structure);
    }

    @GetMapping("/{document:logo|cachet}")
    public ResponseEntity<Resource> image(@AuthenticationPrincipal Utilisateur principal, @PathVariable String document) {
        Structure structure = structureDuCompte(principal);
        String nom = "logo".equals(document) ? structure.getLogo() : structure.getCachet();
        if (nom == null) return ResponseEntity.notFound().build();
        Resource fichier = fichiers.load(nom);
        if (fichier == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
            .contentType(MediaType.parseMediaType("image/png")).body(fichier);
    }

    @GetMapping
    @Transactional(readOnly = true)
    public Structure consulter(@AuthenticationPrincipal Utilisateur principal) {
        return structureDuCompte(principal);
    }

    @PutMapping
    @Transactional
    public Structure modifier(@AuthenticationPrincipal Utilisateur principal, @RequestBody Parametres demande) {
        Structure structure = structureDuCompte(principal);
        if (!Objects.equals(structure.getVersion(), demande.version())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Les paramètres ont changé. Actualisez la page.");
        }
        if (demande.nom() == null || demande.nom().isBlank() || demande.nom().length() > 180) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nom officiel requis, 180 caractères maximum.");
        }
        verifierLongueur(demande.adresse(), 255);
        verifierLongueur(demande.telephone(), 255);
        verifierLongueur(demande.email(), 255);
        verifierLongueur(demande.agrement(), 255);
        verifierLongueur(demande.piedDePage(), 1000);
        verifierLongueur(demande.nif(), 60);
        verifierLongueur(demande.rccm(), 80);
        verifierLongueur(demande.compteBancaire(), 255);
        verifierLongueur(demande.responsable(), 160);
        try {
            Currency.getInstance(demande.devise());
            ZoneId.of(demande.fuseauHoraire());
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Devise ou fuseau horaire invalide.");
        }
        structure.setNom(demande.nom().trim());
        structure.setTypeStructure(demande.typeStructure());
        structure.setAdresse(demande.adresse());
        structure.setTelephone(demande.telephone());
        structure.setEmail(demande.email());
        structure.setAgrement(demande.agrement());
        structure.setDevise(demande.devise());
        structure.setFuseauHoraire(demande.fuseauHoraire());
        structure.setPiedDePage(demande.piedDePage());
        structure.setNif(demande.nif());
        structure.setRccm(demande.rccm());
        structure.setCompteBancaire(demande.compteBancaire());
        structure.setResponsable(demande.responsable());
        return structures.saveAndFlush(structure);
    }

    private Structure structureDuCompte(Utilisateur principal) {
        if (principal instanceof Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        Utilisateur compte = utilisateurs.findById(principal.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        return structures.findById(compte.getTenantId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Structure introuvable."));
    }

    private void verifierLongueur(String valeur, int maximum) {
        if (valeur != null && valeur.length() > maximum) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Un champ dépasse la longueur autorisée.");
        }
    }

    public record Parametres(Long version, String nom, String typeStructure, String adresse, String telephone, String email,
                             String agrement, String devise, String fuseauHoraire, String piedDePage,
                             String nif, String rccm, String compteBancaire, String responsable) {}
}
