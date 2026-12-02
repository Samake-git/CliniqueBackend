package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.config.ModuleRequis;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.PharmacieService;
import Gestion.Clinique.Samake.Service.PharmacieService.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@ModuleRequis(ModuleStructure.PHARMACIE)
@RestController
@RequestMapping("/api/pharmacie")
public class PharmacieController {
    private final PharmacieService pharmacie;

    public PharmacieController(PharmacieService pharmacie) { this.pharmacie = pharmacie; }

    @GetMapping("/lots")
    public ResponseEntity<List<Stock>> stock(@RequestParam(defaultValue = "") String recherche, @RequestParam(defaultValue = "0") int page,
                             @RequestParam(defaultValue = "false") boolean disponible) {
        var resultat = pharmacie.stock(recherche, page, disponible);
        return ResponseEntity.ok().header("X-Has-Next-Page", Boolean.toString(resultat.hasNext())).body(resultat.getContent());
    }

    @PostMapping("/lots")
    @ResponseStatus(HttpStatus.CREATED)
    public Stock recevoir(@RequestBody Reception demande, @AuthenticationPrincipal Utilisateur auteur) {
        return pharmacie.recevoir(demande, auteur.getId());
    }

    @GetMapping("/ordonnances/{id}")
    public Ordonnance ordonnance(@PathVariable int id) { return pharmacie.consulter(id); }

    @PostMapping("/ordonnances/{id}/delivrances")
    public Ordonnance delivrer(@PathVariable int id, @RequestBody Remise demande, @AuthenticationPrincipal Utilisateur auteur) {
        return pharmacie.delivrer(id, demande, auteur.getId());
    }

    @PostMapping("/ordonnances/{id}/delivrances/{mouvement}/annuler")
    public Ordonnance annuler(@PathVariable int id, @PathVariable Long mouvement, @RequestBody Correction demande,
                               @AuthenticationPrincipal Utilisateur auteur) {
        return pharmacie.annuler(id, mouvement, demande, auteur.getId());
    }
}
