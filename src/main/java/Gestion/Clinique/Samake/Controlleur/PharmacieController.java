package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.config.ModuleRequis;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.FacturationService;
import Gestion.Clinique.Samake.Service.PharmacieService;
import Gestion.Clinique.Samake.Service.PharmacieService.*;
import org.springframework.data.domain.Slice;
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
        return page(pharmacie.stock(recherche, page, disponible));
    }

    private static <T> ResponseEntity<List<T>> page(Slice<T> resultat) {
        return ResponseEntity.ok().header("X-Has-Next-Page", Boolean.toString(resultat.hasNext())).body(resultat.getContent());
    }

    @PostMapping("/lots")
    @ResponseStatus(HttpStatus.CREATED)
    public Stock recevoir(@RequestBody Reception demande, @AuthenticationPrincipal Utilisateur auteur) {
        return pharmacie.recevoir(demande, auteur.getId());
    }

    @PostMapping("/lots/{id}/sortie")
    public Stock sortir(@PathVariable Long id, @RequestBody SortieStock demande, @AuthenticationPrincipal Utilisateur auteur) {
        return pharmacie.sortir(id, demande, auteur);
    }

    @PostMapping("/lots/{id}/inventaire")
    public Stock inventorier(@PathVariable Long id, @RequestBody Comptage demande, @AuthenticationPrincipal Utilisateur auteur) {
        return pharmacie.inventorier(id, demande, auteur);
    }

    /** Sorties hors vente et inventaires, du plus récent au plus ancien. */
    @GetMapping("/mouvements")
    public ResponseEntity<List<VueMouvement>> mouvements(@RequestParam(defaultValue = "") String recherche, @RequestParam(defaultValue = "0") int page) {
        return page(pharmacie.mouvementsStock(recherche, page));
    }

    @GetMapping("/medicaments")
    public ResponseEntity<List<VueMedicament>> medicaments(@RequestParam(defaultValue = "") String recherche,
                                                           @RequestParam(defaultValue = "0") int page,
                                                           @RequestParam(defaultValue = "false") boolean inactifs) {
        return page(pharmacie.medicaments(recherche, page, inactifs));
    }

    @PostMapping("/medicaments")
    @ResponseStatus(HttpStatus.CREATED)
    public VueMedicament creerMedicament(@RequestBody FicheMedicament fiche) { return pharmacie.creerMedicament(fiche); }

    @PutMapping("/medicaments/{id}")
    public VueMedicament modifierMedicament(@PathVariable Long id, @RequestBody FicheMedicament fiche) {
        return pharmacie.modifierMedicament(id, fiche);
    }

    @GetMapping("/alertes")
    public Alertes alertes() { return pharmacie.alertes(); }

    @GetMapping("/alertes/stock-bas")
    public ResponseEntity<List<VueMedicament>> stockBas(@RequestParam(defaultValue = "0") int page) {
        return page(pharmacie.stockBas(page));
    }

    @GetMapping("/alertes/peremptions")
    public ResponseEntity<List<Stock>> peremptions(@RequestParam(defaultValue = "0") int page) {
        return page(pharmacie.peremptionsProches(page));
    }

    @GetMapping("/alertes/perimes")
    public ResponseEntity<List<Stock>> perimes(@RequestParam(defaultValue = "0") int page) {
        return page(pharmacie.perimes(page));
    }

    /** File d’attente : ordonnances des 7 derniers jours encore jamais servies. */
    @GetMapping("/ordonnances/a-servir")
    public List<PharmacieService.AServir> aServir() { return pharmacie.aServir(); }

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

    @PostMapping("/ordonnances/{id}/paiements")
    public Ordonnance encaisser(@PathVariable int id, @RequestBody FacturationService.Encaissement demande,
                                @AuthenticationPrincipal Utilisateur caissier) {
        return pharmacie.encaisser(id, demande, caissier.getId());
    }

    @PostMapping("/ordonnances/{id}/paiements/{reglement}/annuler")
    public Ordonnance annulerReglement(@PathVariable int id, @PathVariable Long reglement,
                                       @RequestBody FacturationService.Annulation demande,
                                       @AuthenticationPrincipal Utilisateur caissier) {
        return pharmacie.annulerReglement(id, reglement, demande, caissier.getId());
    }
}
